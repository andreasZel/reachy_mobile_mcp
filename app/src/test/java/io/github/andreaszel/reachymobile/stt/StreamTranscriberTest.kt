package io.github.andreaszel.reachymobile.stt

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class StreamTranscriberTest {
    private val heard = mutableListOf<NoteSegment>()

    @Test
    fun segmentedSessionHearsTheWholeStreamOnce() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(3 * SECOND)
            hear("first", wordMs = 1_500)
            readTo(Long.MAX_VALUE)
            hear("second")
            SessionOutcome(SessionEnd.SegmentedEnd, audio.position)
        })
        val summary = StreamTranscriber(recognizer).run(closedStream(10), "el-GR", heard::add)
        assertEquals(listOf(0L), recognizer.starts)
        assertEquals(listOf(NoteSegment(1_500, "first", true), NoteSegment(3_000, "second", false)), heard)
        assertEquals(StreamSummary(10_000, 1, 2, 0, false, emptyList()), summary)
    }

    @Test
    fun ignoredSegmentedModeFallsBackToRestartsWithOverlap() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(4 * SECOND)
            hear("Buy milk and")
            SessionOutcome(SessionEnd.Results, audio.position, 3 * SECOND)
        }, {
            readTo(7 * SECOND)
            hear("milk and eggs")
            SessionOutcome(SessionEnd.Results, audio.position, 6 * SECOND)
        })
        val summary = StreamTranscriber(recognizer).run(closedStream(10), "en-US", heard::add)
        assertEquals(listOf(0L, 2 * SECOND, 5 * SECOND), recognizer.starts)
        assertEquals(listOf(true, false, false), recognizer.modes)
        assertEquals(listOf(NoteSegment(0, "Buy milk and", false), NoteSegment(2_000, "eggs", false)), heard)
        assertEquals(StreamSummary(10_000, 3, 2, 0, true, emptyList()), summary)
    }

    @Test
    fun failedSessionResumesBeforeItsLastSegment() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(5 * SECOND)
            hear("one")
            SessionOutcome(SessionEnd.Failed("CLIENT (5)"), audio.position)
        })
        val summary = StreamTranscriber(recognizer, StreamConfig(mode = StreamMode.RESTART, retryDelay = 1.milliseconds)).run(closedStream(10), "en-US", heard::add)
        assertEquals(listOf(0L, 4 * SECOND), recognizer.starts)
        assertEquals(1, summary.errors)
    }

    @Test
    fun audioAFailedSessionSkippedIsReportedAsUncovered() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(4 * SECOND)
            SessionOutcome(SessionEnd.Failed("SERVER (4)"), audio.position, 3 * SECOND)
        })
        val summary = StreamTranscriber(recognizer, StreamConfig(mode = StreamMode.RESTART, retryDelay = 1.milliseconds)).run(closedStream(10), "en-US", heard::add)
        assertEquals(listOf(0L, 2 * SECOND), recognizer.starts)
        assertEquals(StreamSummary(10_000, 2, 0, 1, false, listOf(AudioSpan(0, 2_000))), summary)
        assertEquals(2_000L, summary.uncoveredMs)
    }

    @Test
    fun tooManyErrorsInARowStop() = run {
        val failed: suspend ScriptedStreamRecognizer.Session.() -> SessionOutcome = { SessionOutcome(SessionEnd.Failed("SERVER (4)"), audio.position) }
        val recognizer = ScriptedStreamRecognizer(failed, failed, failed)
        try {
            StreamTranscriber(recognizer, StreamConfig(maxErrorsInRow = 2, retryDelay = 1.milliseconds)).run(PcmStream(), "en-US", heard::add)
            fail("Expected SttException")
        } catch (e: SttException) {
            assertEquals("3 recognizer errors in a row at 00:00, last: SERVER (4)", e.message)
        }
        assertEquals(listOf(0L, 0L, 0L), recognizer.starts)
    }

    @Test
    fun repeatedWordsAtTheSeamAreDropped() {
        assertEquals("a b", StreamTranscriber.dropRepeated(null, "  a  b "))
        assertEquals("και αυγά", StreamTranscriber.dropRepeated("Αγόρασε γάλα", "γαλα και αυγά"))
        assertEquals("new words", StreamTranscriber.dropRepeated("old text", "new words"))
        assertEquals("", StreamTranscriber.dropRepeated("same words", "Same, words"))
    }

    @Test
    fun clockShowsHoursOnlyWhenNeeded() {
        assertEquals("01:05", StreamTranscriber.clock(65_900))
        assertEquals("1:02:05", StreamTranscriber.clock(3_725_000))
    }

    private fun closedStream(seconds: Int) = PcmStream().apply {
        append(ByteArray(seconds * SECOND.toInt()))
        close()
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    companion object {
        private const val SECOND = 32_000L
    }
}
