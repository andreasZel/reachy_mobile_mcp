package io.github.andreaszel.reachymobile.stt

import io.github.andreaszel.reachymobile.router.TextNormalizer
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// Keeps recognizer sessions on a live stream until it is closed and fully heard
class StreamTranscriber(private val recognizer: StreamRecognizer, private val config: StreamConfig = StreamConfig(), private val log: (String) -> Unit = {}) {
    suspend fun run(stream: PcmStream, language: String, onSegment: (NoteSegment) -> Unit): StreamSummary {
        var start = 0L
        var segmented = config.mode == StreamMode.SEGMENTED
        var errorsInRow = 0
        var sessions = 0
        var segments = 0
        var errors = 0
        var previousText: String? = null
        val covered = mutableListOf<AudioSpan>()
        val overlap = bytes(config.overlapMs)
        while (true) {
            stream.discardBefore(start)
            val sessionStart = start
            var lastAt: Long? = null
            var first = true
            sessions++
            val outcome = recognizer.session(PcmCursor(stream, sessionStart), language, segmented) { heard ->
                val atMs = heard.wordMs?.let { ms(sessionStart) + it } ?: ms(lastAt ?: sessionStart)
                lastAt = heard.atByte
                val text = if (first && sessions > 1) dropRepeated(previousText, heard.text) else heard.text.trim()
                first = false
                previousText = heard.text
                if (text.isNotEmpty()) {
                    segments++
                    onSegment(NoteSegment(atMs, text, heard.wordMs != null))
                }
            }
            val end = outcome.end
            val heardTo = when (end) {
                SessionEnd.SegmentedEnd -> outcome.endByte
                is SessionEnd.Failed -> lastAt ?: sessionStart
                else -> outcome.endOfSpeechByte ?: outcome.endByte
            }
            covered.add(AudioSpan(ms(sessionStart), ms(heardTo)))
            if (segmented && end == SessionEnd.Results) {
                log("Recognizer ignored segmented mode, restarting after each utterance")
                segmented = false
            }
            if (end is SessionEnd.Failed) {
                errors++
                errorsInRow++
                log("Recognizer session $sessions failed at ${clock(ms(outcome.endByte))}: ${end.reason}")
                if (errorsInRow > config.maxErrorsInRow) throw SttException("$errorsInRow recognizer errors in a row at ${clock(ms(outcome.endByte))}, last: ${end.reason}")
            } else errorsInRow = 0
            val next = when (end) {
                SessionEnd.SegmentedEnd -> outcome.endByte
                is SessionEnd.Failed -> (outcome.endOfSpeechByte ?: lastAt)?.let { maxOf(it - overlap, sessionStart) } ?: sessionStart
                else -> maxOf((outcome.endOfSpeechByte ?: outcome.endByte) - overlap, sessionStart + MIN_STEP_BYTES)
            }.let { it - it % 2 }.coerceAtMost(stream.end)
            val closed = stream.isClosed
            val done = if (end is SessionEnd.Failed) next >= stream.end else next >= stream.end - MIN_STEP_BYTES || (outcome.endOfSpeechByte ?: outcome.endByte) >= stream.end
            if (closed && done) return StreamSummary(ms(stream.end), sessions, segments, errors, config.mode == StreamMode.SEGMENTED && !segmented, AudioSpan.uncovered(covered, ms(stream.end)))
            if (end is SessionEnd.Failed) delay(config.retryDelay)
            start = next
        }
    }

    companion object {
        private const val MIN_STEP_BYTES = Protocol.BYTES_PER_SECOND / 10L
        private const val MAX_REPEATED_WORDS = 8

        fun ms(bytes: Long): Long = bytes * 1000 / Protocol.BYTES_PER_SECOND

        fun bytes(ms: Long): Long = ms * Protocol.BYTES_PER_SECOND / 1000

        fun clock(ms: Long): String = if (ms >= 3_600_000) String.format(Locale.ROOT, "%d:%02d:%02d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60) else String.format(Locale.ROOT, "%02d:%02d", ms / 60_000, ms / 1000 % 60)

        // Words at the start of next that repeat the end of previous (overlap audio)
        fun dropRepeated(previous: String?, next: String): String {
            val words = next.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (previous == null) return words.joinToString(" ")
            val tail = previous.trim().split(Regex("\\s+")).map(::norm)
            val head = words.map(::norm)
            val repeated = (minOf(MAX_REPEATED_WORDS, tail.size, head.size) downTo 1).firstOrNull { tail.takeLast(it) == head.take(it) } ?: 0
            return words.drop(repeated).joinToString(" ")
        }

        private fun norm(word: String): String = TextNormalizer.tokens(word).joinToString("")
    }
}

enum class StreamMode { SEGMENTED, RESTART }

// Defaults until #4's phone runs pick the mode and overlap
data class StreamConfig(val mode: StreamMode = StreamMode.SEGMENTED, val overlapMs: Long = 1_000, val maxErrorsInRow: Int = 5, val retryDelay: Duration = 250.milliseconds)

// streamMs from word timing when wordTimed, else the start of the audio it came from
data class NoteSegment(val streamMs: Long, val text: String, val wordTimed: Boolean)

// uncovered: stream audio no session heard (failed sessions count up to their last segment)
data class StreamSummary(val audioMs: Long, val sessions: Int, val segments: Int, val errors: Int, val segmentedFellBack: Boolean, val uncovered: List<AudioSpan>) {
    val uncoveredMs: Long get() = uncovered.sumOf { it.lengthMs }
}
