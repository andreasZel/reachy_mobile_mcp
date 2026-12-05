package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlin.time.Duration

internal class RobotConnection(private val socket: WebSocketSession, private val log: (String) -> Unit) : RobotLink, IdleFrameSource {
    private val session = RobotSession()
    private val mutex = Mutex()
    private var pendingFrames: CompletableDeferred<List<ByteArray>>? = null

    override suspend fun send(message: PhoneMessage) {
        mutex.withLock { sendLocked(message) }
    }

    override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> {
        val deferred = CompletableDeferred<List<ByteArray>>()
        mutex.withLock { requestLocked(deferred, count) }
        return awaitFrames(deferred, timeout)
    }

    override suspend fun captureWhileIdle(count: Int, timeout: Duration): List<ByteArray> {
        val deferred = CompletableDeferred<List<ByteArray>>()
        mutex.withLock {
            check(session.state == SessionState.Idle) { "Robot is busy (${session.state})" }
            requestLocked(deferred, count)
        }
        try {
            return awaitFrames(deferred, timeout)
        } finally {
            withContext(NonCancellable) { runCatching { mutex.withLock { sendLocked(PhoneMessage.Idle) } }.onFailure { log("Idle after capture failed: $it") } }
        }
    }

    private suspend fun requestLocked(deferred: CompletableDeferred<List<ByteArray>>, count: Int) {
        pendingFrames = deferred
        sendLocked(PhoneMessage.CaptureFrames(count))
    }

    private suspend fun awaitFrames(deferred: CompletableDeferred<List<ByteArray>>, timeout: Duration): List<ByteArray> {
        try {
            return withTimeout(timeout) { deferred.await() }
        } finally {
            mutex.withLock { if (pendingFrames === deferred) pendingFrames = null }
        }
    }

    suspend fun run(handler: RobotHandler) = coroutineScope {
        val events = Channel<SessionEvent>(Channel.UNLIMITED)
        val worker = launch { for (event in events) dispatch(handler, event) }
        try {
            for (frame in socket.incoming) {
                val event = mutex.withLock { receiveLocked(frame) }
                when (event) {
                    SessionEvent.None, is SessionEvent.Frames -> Unit
                    is SessionEvent.Ignored -> log("Ignored: ${event.reason}")
                    else -> events.send(event)
                }
            }
        } finally {
            events.close()
            worker.cancel()
            pendingFrames?.cancel()
        }
    }

    private fun receiveLocked(frame: Frame): SessionEvent {
        val event = when (frame) {
            is Frame.Text -> try {
                session.onReceived(Protocol.decode(frame.readText()))
            } catch (e: SerializationException) {
                SessionEvent.Ignored("Bad message: ${e.message}")
            } catch (e: IllegalArgumentException) {
                SessionEvent.Ignored("Bad message: ${e.message}")
            }
            is Frame.Binary -> session.onBinary(frame.data)
            else -> SessionEvent.None
        }
        if (event is SessionEvent.Frames) {
            log("Received ${event.jpegs.size} frames")
            pendingFrames?.complete(event.jpegs) ?: log("Frames arrived with no pending request")
            pendingFrames = null
        }
        return event
    }

    private suspend fun sendLocked(message: PhoneMessage) {
        session.onSent(message)
        socket.send(Frame.Text(Protocol.encode(message)))
    }

    private suspend fun dispatch(handler: RobotHandler, event: SessionEvent) {
        try {
            when (event) {
                is SessionEvent.CommandAudio -> handler.onCommand(this, event.pcm)
                is SessionEvent.StreamAudio -> handler.onStreamAudio(this, event.pcm)
                SessionEvent.StopRequested -> handler.onStopRequested(this)
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Handler failed: $e")
            send(PhoneMessage.Error(e.message ?: e::class.simpleName ?: "Unknown error"))
        }
    }
}
