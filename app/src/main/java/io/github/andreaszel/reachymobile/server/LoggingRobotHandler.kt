package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol

// Placeholder until command transcription (#7) and notes (#10)
class LoggingRobotHandler(private val log: (String) -> Unit) : RobotHandler {
    override suspend fun onCommand(robot: RobotLink, pcm: ByteArray) {
        log("Command audio: ${pcm.size} bytes, ${Protocol.durationMs(pcm)} ms")
        robot.send(PhoneMessage.Idle)
    }

    override suspend fun onStreamAudio(robot: RobotLink, pcm: ByteArray) {
    }

    override suspend fun onStopRequested(robot: RobotLink) {
        robot.send(PhoneMessage.StopStream)
        robot.send(PhoneMessage.Idle)
    }
}
