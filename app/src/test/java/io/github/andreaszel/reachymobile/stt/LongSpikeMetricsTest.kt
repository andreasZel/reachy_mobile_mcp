package io.github.andreaszel.reachymobile.stt

import org.junit.Assert.assertEquals
import org.junit.Test

class LongSpikeMetricsTest {
    private fun words(text: String) = text.split(" ").filter { it.isNotEmpty() }

    @Test
    fun perfectTranscript() {
        val a = WordAlignment.align(words("a b c d"), words("a b c d"))
        assertEquals(4, a.hits)
        assertEquals(0.0, a.wer, 0.0)
        assertEquals(emptyList<List<String>>(), a.missedRuns)
    }

    @Test
    fun countsEditsAndMissedRuns() {
        val a = WordAlignment.align(words("one two three four five six seven eight"), words("one two four five extra eight"))
        assertEquals(5, a.hits)
        assertEquals(3, a.substitutions + a.deletions + a.insertions)
        assertEquals(3 / 8.0, a.wer, 1e-9)
    }

    @Test
    fun longestGapComesFirst() {
        val a = WordAlignment.align(words("a b c d e f g h i j"), words("a c d i j"))
        assertEquals(listOf(listOf("e", "f", "g", "h"), listOf("b")), a.missedRuns)
        assertEquals(5, a.deletions)
    }

    @Test
    fun emptyInputs() {
        assertEquals(3, WordAlignment.align(words("a b c"), emptyList()).deletions)
        assertEquals(2, WordAlignment.align(emptyList(), words("a b")).insertions)
        assertEquals(0.0, WordAlignment.align(emptyList(), emptyList()).wer, 0.0)
    }

    @Test
    fun uncoveredSpans() {
        val covered = listOf(AudioSpan(500, 2_000), AudioSpan(1_500, 3_000), AudioSpan(4_000, 9_000))
        assertEquals(listOf(AudioSpan(0, 500), AudioSpan(3_000, 4_000), AudioSpan(9_000, 10_000)), AudioSpan.uncovered(covered, 10_000))
        assertEquals(emptyList<AudioSpan>(), AudioSpan.uncovered(listOf(AudioSpan(0, 12_000)), 10_000))
        assertEquals(listOf(AudioSpan(0, 1_000)), AudioSpan.uncovered(emptyList(), 1_000))
    }

    @Test
    fun coveredEndUsesEndOfSpeechUnlessSegmented() {
        val restart = SpikeSession(1, 0).apply { endOfSpeechMs = 4_000; endMs = 5_000 }
        assertEquals(4_000L, restart.coveredEndMs)
        val segmented = SpikeSession(1, 0).apply { endOfSpeechMs = 4_000; endMs = 5_000; segmentedEnd = true }
        assertEquals(5_000L, segmented.coveredEndMs)
        assertEquals(5_000L, SpikeSession(2, 1_000).apply { endMs = 5_000 }.coveredEndMs)
    }
}
