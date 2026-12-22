package io.github.andreaszel.reachymobile.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecognizedTextTest {
    @Test
    fun finalResultsWin() {
        assertEquals(listOf("play some music", "play sun music"), RecognizedText.choose(listOf("play some music", "play sun music"), "place some"))
    }

    @Test
    fun emptyFinalFallsBackToLastPartial() {
        assertEquals(listOf("place some music"), RecognizedText.choose(emptyList(), "place some music"))
    }

    @Test
    fun blankFinalsCountAsEmpty() {
        assertEquals(listOf("play some music"), RecognizedText.choose(listOf("", "  "), "play some music"))
        assertEquals(listOf("play"), RecognizedText.choose(listOf("", "play"), "something else"))
    }

    @Test
    fun nothingHeardIsEmpty() {
        assertEquals(emptyList<String>(), RecognizedText.choose(emptyList(), null))
        assertEquals(emptyList<String>(), RecognizedText.choose(emptyList(), " "))
    }

    @Test
    fun firstNonBlankSkipsBlanks() {
        assertEquals("play", RecognizedText.firstNonBlank(listOf("", "play")))
        assertNull(RecognizedText.firstNonBlank(listOf(" ")))
        assertNull(RecognizedText.firstNonBlank(null))
    }
}
