package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.server.protocol.RobotMessage
import java.io.ByteArrayOutputStream

// Protocol state for one robot connection; decides what binary frames mean
class RobotSession(private val maxCommandBytes: Int = MAX_COMMAND_SECONDS * Protocol.BYTES_PER_SECOND) {
    var state: SessionState = SessionState.Idle
        private set

    private val commandAudio = ByteArrayOutputStream()
    private val frames = mutableListOf<ByteArray>()

    fun onReceived(message: RobotMessage): SessionEvent {
        val current = state
        return when (message) {
            RobotMessage.CommandStart -> {
                if (current != SessionState.Idle) return ignored(message, current)
                commandAudio.reset()
                state = SessionState.Command
                SessionEvent.None
            }
            RobotMessage.CommandEnd -> {
                if (current != SessionState.Command) return ignored(message, current)
                state = SessionState.Busy
                SessionEvent.CommandAudio(commandAudio.toByteArray().also { commandAudio.reset() })
            }
            RobotMessage.FramesDone -> {
                if (current !is SessionState.Frames) return ignored(message, current)
                state = SessionState.Busy
                SessionEvent.Frames(frames.toList().also { frames.clear() })
            }
            RobotMessage.StopRequested -> {
                if (current != SessionState.Streaming) return ignored(message, current)
                SessionEvent.StopRequested
            }
        }
    }

    fun onBinary(bytes: ByteArray): SessionEvent = when (val current = state) {
        SessionState.Command -> {
            if (commandAudio.size() + bytes.size > maxCommandBytes) SessionEvent.Ignored("Command audio over $MAX_COMMAND_SECONDS s, dropping ${bytes.size} bytes")
            else SessionEvent.None.also { commandAudio.write(bytes) }
        }
        is SessionState.Frames -> SessionEvent.None.also { frames.add(bytes) }
        SessionState.Streaming -> SessionEvent.StreamAudio(bytes)
        else -> SessionEvent.Ignored("Binary message (${bytes.size} bytes) in state $current")
    }

    fun onSent(message: PhoneMessage) {
        state = when (message) {
            is PhoneMessage.CaptureFrames -> SessionState.Frames(message.count).also { frames.clear() }
            PhoneMessage.StartStream -> SessionState.Streaming
            PhoneMessage.StopStream -> SessionState.Busy
            is PhoneMessage.Error, PhoneMessage.Idle -> SessionState.Idle
        }
    }

    private fun ignored(message: RobotMessage, current: SessionState): SessionEvent = SessionEvent.Ignored("${message::class.simpleName} in state $current")

    companion object {
        const val MAX_COMMAND_SECONDS = 60
    }
}

sealed interface SessionState {
    data object Idle : SessionState
    data object Command : SessionState
    data object Busy : SessionState
    data class Frames(val requested: Int) : SessionState
    data object Streaming : SessionState
}

sealed interface SessionEvent {
    data object None : SessionEvent
    class CommandAudio(val pcm: ByteArray) : SessionEvent
    class Frames(val jpegs: List<ByteArray>) : SessionEvent
    class StreamAudio(val pcm: ByteArray) : SessionEvent
    data object StopRequested : SessionEvent
    data class Ignored(val reason: String) : SessionEvent
}
