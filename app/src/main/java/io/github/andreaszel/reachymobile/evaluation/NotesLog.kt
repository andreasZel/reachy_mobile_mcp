package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.stt.StreamConfig
import io.github.andreaszel.reachymobile.stt.StreamSummary
import io.github.andreaszel.reachymobile.stt.StreamTranscriber
import java.io.File
import java.time.Instant

// One CSV row per notes session: coverage for docs/evaluation.md section 4
class NotesLog(file: File) {
    private val csv = CsvFile(file, HEADER)

    fun append(run: NotesRun) = csv.append(values(run))

    companion object {
        const val HEADER = "time,file,language,mode,overlap_ms,audio_ms,dropped_ms,sessions,segments,errors,segmented_fell_back,uncovered_ms,uncovered_spans,longest_gap_ms,gaps,error"
        private const val MAX_GAPS = 20

        fun row(run: NotesRun): String = CsvFile.row(values(run))

        private fun values(run: NotesRun): List<Any?> {
            val s = run.summary
            val gaps = s?.uncovered?.sortedByDescending { it.lengthMs }?.take(MAX_GAPS)?.sortedBy { it.startMs }?.joinToString(" ") { "${StreamTranscriber.clock(it.startMs)}+${it.lengthMs}" }
            return listOf(LatencyLog.TIME_FORMAT.format(Instant.ofEpochMilli(run.atMillis)), run.file, run.language, run.config.mode, run.config.overlapMs, s?.audioMs, run.droppedMs, s?.sessions, s?.segments, s?.errors, s?.segmentedFellBack, s?.uncoveredMs, s?.uncovered?.size, s?.uncovered?.maxOfOrNull { it.lengthMs } ?: s?.let { 0 }, gaps, run.error)
        }
    }
}

// summary is null when the transcription failed or timed out
data class NotesRun(val atMillis: Long, val file: String, val language: String, val config: StreamConfig, val droppedMs: Long, val summary: StreamSummary?, val error: String?)
