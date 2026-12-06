package io.github.andreaszel.reachymobile.stt

import io.github.andreaszel.reachymobile.router.TextNormalizer
import java.util.Locale

class LongSpikeReport(val config: LongSpikeConfig, val audio: String, val totalMs: Long, val wallMs: Long, val stopped: Boolean, val sessions: List<SpikeSession>, val reference: String?) {
    val transcript: List<TimedText> = sessions.flatMap { it.results }.sortedBy { it.streamMs }
    val uncovered: List<AudioSpan> = AudioSpan.uncovered(sessions.map { AudioSpan(it.startMs, it.coveredEndMs) }, totalMs)
    val uncoveredMs: Long = uncovered.sumOf { it.lengthMs }
    val alignment: WordAlignment? = reference?.let { WordAlignment.align(TextNormalizer.tokens(it), transcript.flatMap { t -> TextNormalizer.tokens(t.text) }) }
    private val latencies = sessions.mapNotNull { it.readyLatencyMs }

    fun summary(): String = buildString {
        append("${sessions.size} sessions, ${clock(totalMs)} audio in ${clock(wallMs)}")
        append(", uncovered ${uncoveredMs} ms in ${uncovered.size} spans")
        if (latencies.isNotEmpty()) append(", restart latency median ${latencies.sorted()[latencies.size / 2]} ms / max ${latencies.max()} ms")
        alignment?.let { append(String.format(Locale.ROOT, ", WER %.3f (%d sub, %d del, %d ins of %d words), longest miss %d words", it.wer, it.substitutions, it.deletions, it.insertions, it.referenceWords, it.missedRuns.firstOrNull()?.size ?: 0)) }
        if (stopped) append(" (stopped early)")
    }

    fun toMarkdown(): String = buildString {
        appendLine("# Long transcription spike")
        appendLine()
        appendLine("- Mode: ${config.mode.label}, ${config.language}, on-device ${config.onDevice}, overlap ${config.overlapMs} ms, catch-up ${config.catchUp.label}, word timing ${config.wordTiming}")
        appendLine("- Audio: $audio")
        appendLine("- Summary: ${summary()}")
        appendLine()
        appendLine("## Sessions")
        appendLine()
        appendLine("| # | start | end of speech | end | covered to | ready after ms | results | error |")
        appendLine("|---|---|---|---|---|---|---|---|")
        sessions.forEach { s -> appendLine("| ${s.index} | ${clock(s.startMs)} | ${s.endOfSpeechMs?.let(::clock) ?: "-"} | ${clock(s.endMs)} | ${clock(s.coveredEndMs)} | ${s.readyLatencyMs ?: "-"} | ${s.results.size} | ${s.error ?: ""} |") }
        appendLine()
        appendLine("## Uncovered audio")
        appendLine()
        if (uncovered.isEmpty()) appendLine("None")
        uncovered.forEach { appendLine("- ${clock(it.startMs)} - ${clock(it.endMs)} (${it.lengthMs} ms)") }
        alignment?.let { a ->
            appendLine()
            appendLine("## Against reference")
            appendLine()
            appendLine(String.format(Locale.ROOT, "WER %.3f: %d hits, %d substitutions, %d deletions, %d insertions, %d reference words", a.wer, a.hits, a.substitutions, a.deletions, a.insertions, a.referenceWords))
            appendLine()
            appendLine("Longest runs of missed reference words:")
            a.missedRuns.take(MISSED_RUNS).forEach { appendLine("- ${it.size}: ${it.joinToString(" ")}") }
        }
        appendLine()
        appendLine("## Transcript")
        appendLine()
        transcript.forEach { appendLine("- [${clock(it.streamMs)}${if (it.wordTimed) "" else "~"}] ${it.text}") }
    }

    companion object {
        private const val MISSED_RUNS = 10

        fun clock(ms: Long): String = String.format(Locale.ROOT, "%02d:%04.1f", ms / 60_000, ms % 60_000 / 1000.0)
    }
}
