package io.github.andreaszel.reachymobile.command

import io.github.andreaszel.reachymobile.router.CommandExecutor
import io.github.andreaszel.reachymobile.server.RobotHandler
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.Transcription
import kotlin.time.TimeSource

// Command audio -> transcript -> router/MCP tool; notes streaming comes in #10
class CommandHandler(private val transcriber: CommandTranscriber, private val executor: CommandExecutor, private val onTranscribed: (CommandEntry) -> Unit = {}, private val log: (String) -> Unit = {}) : RobotHandler {
    override suspend fun onCommand(robot: RobotLink, pcm: ByteArray) {
        val started = TimeSource.Monotonic.markNow()
        val result = transcriber.transcribe(pcm)
        val entry = CommandEntry(System.currentTimeMillis(), Protocol.durationMs(pcm), started.elapsedNow().inWholeMilliseconds, result)
        log("Command ${entry.audioMs} ms audio, transcribed in ${entry.tookMs} ms: $result")
        onTranscribed(entry)
        when (result) {
            is Transcription.Failed -> robot.send(PhoneMessage.Error(result.reason))
            is Transcription.Text -> executor.run(robot, result.text)
        }
    }

    override suspend fun onStreamAudio(robot: RobotLink, pcm: ByteArray) {
    }

    override suspend fun onStopRequested(robot: RobotLink) {
        robot.send(PhoneMessage.StopStream)
        robot.send(PhoneMessage.Idle)
    }
}
