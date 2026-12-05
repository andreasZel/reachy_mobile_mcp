package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class RobotServerTest {
    private val port = ServerSocket(0).use { it.localPort }
    private val logs = LinkedBlockingQueue<String>()
    private val client = HttpClient(CIO) { install(WebSockets) }
    private var server: RobotServer? = null

    @After
    fun tearDown() {
        client.close()
        server?.stop()
    }

    @Test
    fun commandAudioGetsIdle() = runBlocking {
        start(LoggingRobotHandler { logs.add(it) })
        val robot = connect()
        robot.send(Frame.Text("""{"type":"command_start"}"""))
        repeat(10) { robot.send(Frame.Binary(true, ByteArray(3_200))) }
        robot.send(Frame.Text("""{"type":"command_end"}"""))
        assertEquals("""{"type":"idle"}""", robot.nextText())
        assertEquals("Command audio: 32000 bytes, 1000 ms", awaitLog { it.startsWith("Command audio") })
        robot.close()
    }

    @Test
    fun captureFramesReturnsJpegs() = runBlocking {
        val frames = CompletableDeferred<List<ByteArray>>()
        start(object : RobotHandler {
            override suspend fun onCommand(robot: RobotLink, pcm: ByteArray) {
                frames.complete(robot.captureFrames(2, 5.seconds))
                robot.send(PhoneMessage.Idle)
            }

            override suspend fun onStreamAudio(robot: RobotLink, pcm: ByteArray) {
            }

            override suspend fun onStopRequested(robot: RobotLink) {
            }
        })
        val robot = connect()
        robot.send(Frame.Text("""{"type":"command_start"}"""))
        robot.send(Frame.Text("""{"type":"command_end"}"""))
        assertEquals("""{"type":"capture_frames","count":2}""", robot.nextText())
        robot.send(Frame.Binary(true, ByteArray(100)))
        robot.send(Frame.Binary(true, ByteArray(200)))
        robot.send(Frame.Text("""{"type":"frames_done"}"""))
        assertEquals("""{"type":"idle"}""", robot.nextText())
        assertEquals(listOf(100, 200), withTimeout(5.seconds) { frames.await() }.map { it.size })
        robot.close()
    }

    @Test
    fun secondRobotIsRejected() = runBlocking {
        start(LoggingRobotHandler { logs.add(it) })
        val first = connect()
        awaitLog { it.startsWith("Robot connected") }
        val second = connect()
        assertEquals(CloseReason.Codes.TRY_AGAIN_LATER, withTimeout(5.seconds) { second.closeReason.await() }?.knownReason)
        first.send(Frame.Text("""{"type":"command_start"}"""))
        first.send(Frame.Text("""{"type":"command_end"}"""))
        assertEquals("""{"type":"idle"}""", first.nextText())
        first.close()
    }

    private suspend fun start(handler: RobotHandler) {
        server = RobotServer(port, handler, { logs.add(it) }).also { it.start() }
    }

    private suspend fun connect(): DefaultWebSocketSession = client.webSocketSession("ws://127.0.0.1:$port/")

    private suspend fun DefaultWebSocketSession.nextText(): String = (withTimeout(5.seconds) { incoming.receive() } as Frame.Text).readText()

    private fun awaitLog(predicate: (String) -> Boolean): String {
        while (true) {
            val line = logs.poll(5, TimeUnit.SECONDS) ?: error("Log line not found")
            if (predicate(line)) return line
        }
    }
}
