package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.router.Route
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// One CSV row per robot command, for docs/evaluation.md
class LatencyLog(private val file: File) {
    @Synchronized
    fun append(timing: CommandTiming) {
        file.parentFile?.mkdirs()
        if (!file.exists() || file.length() == 0L) file.writeText(HEADER + "\n", Charsets.UTF_8)
        file.appendText(row(timing) + "\n", Charsets.UTF_8)
    }

    companion object {
        const val HEADER = "time,audio_ms,language,transcript,route,mood,stt_ms,route_ms,mood_ms,tool_ms,total_ms,stt_error"
        private val TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME.withZone(ZoneId.systemDefault())

        fun row(t: CommandTiming): String = listOf(TIME_FORMAT.format(Instant.ofEpochMilli(t.atMillis)), t.audioMs, t.language, t.transcript, t.route, t.mood?.wireName, t.sttMs, t.routeMs, t.moodMs, t.toolMs, t.totalMs, t.sttError).joinToString(",") { quote(it?.toString().orEmpty()) }

        private fun quote(value: String): String = if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }
}

// Times in ms from command_end handling; null when the stage did not run
data class CommandTiming(val atMillis: Long, val audioMs: Long, val language: String?, val transcript: String?, val route: Route?, val mood: Mood?, val sttMs: Long, val routeMs: Long?, val moodMs: Long?, val toolMs: Long?, val totalMs: Long, val sttError: String?)
