package io.github.andreaszel.reachymobile.command

import io.github.andreaszel.reachymobile.evaluation.CommandTiming
import io.github.andreaszel.reachymobile.notes.NoteTaker
import io.github.andreaszel.reachymobile.router.CommandExecutor
import io.github.andreaszel.reachymobile.server.RobotHandler
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.Transcription
import kotlin.time.TimeSource

// Command audio -> transcript -> router/MCP tool; stream audio -> notes
class CommandHandler(private val transcriber: CommandTranscriber, private val executor: CommandExecutor, private val notes: NoteTaker, private val onTranscribed: (CommandEntry) -> Unit = {}, private val onTimed: (CommandTiming) -> Unit = {}, private val log: (String) -> Unit = {}) : RobotHandler {
    override suspend fun onCommand(robot: RobotLink, pcm: ByteArray) {
        notes.attach(robot)
        val started = TimeSource.Monotonic.markNow()
        val result = transcriber.transcribe(pcm)
        val entry = CommandEntry(System.currentTimeMillis(), Protocol.durationMs(pcm), started.elapsedNow().inWholeMilliseconds, result)
        log("Command ${entry.audioMs} ms audio, transcribed in ${entry.tookMs} ms: $result")
        onTranscribed(entry)
        val timing = when (result) {
            is Transcription.Failed -> {
                robot.send(PhoneMessage.Error(result.reason))
                CommandTiming(entry.atMillis, entry.audioMs, null, null, null, null, entry.tookMs, null, null, null, started.elapsedNow().inWholeMilliseconds, result.reason)
            }
            is Transcription.Text -> {
                val run = executor.run(robot, result.text, result.language)
                CommandTiming(entry.atMillis, entry.audioMs, result.language, result.text, run.route, run.mood, entry.tookMs, run.routeMs, run.moodMs, run.toolMs, started.elapsedNow().inWholeMilliseconds, null)
            }
        }
        log("Command took ${timing.totalMs} ms: stt ${timing.sttMs}, route ${timing.routeMs}, mood ${timing.moodMs}, tool ${timing.toolMs}")
        onTimed(timing)
    }

    override suspend fun onStreamAudio(robot: RobotLink, pcm: ByteArray) {
        notes.append(pcm)
    }

    override suspend fun onStopRequested(robot: RobotLink) {
        executor.stopNotes(robot)
    }
}
