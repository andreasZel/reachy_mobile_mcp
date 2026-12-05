package io.github.andreaszel.reachymobile.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeywordRouterTest {
    private val router = KeywordRouter()

    @Test
    fun normalizesAccentsCaseAndFinalSigma() {
        assertEquals(listOf("κρατα", "σημειωσεισ"), TextNormalizer.tokens("Κράτα ΣΗΜΕΙΏΣΕΙΣ!"))
        assertEquals(listOf("προτεινε", "μου", "ενα", "τραγουδι"), TextNormalizer.tokens("πρότεινέ μου ένα τραγούδι;"))
        assertEquals(listOf("i", "m", "listening"), TextNormalizer.tokens("I'm   LISTENING."))
    }

    @Test
    fun issuePhrases() {
        assertEquals(Route.PLAY_MUSIC, router.match("πρότεινέ μου ένα τραγούδι"))
        assertEquals(Route.PLAY_MUSIC, router.match("Suggest a song"))
        assertEquals(Route.START_NOTES, router.match("κράτα σημειώσεις"))
        assertEquals(Route.START_NOTES, router.match("Take notes"))
        assertEquals(Route.UNKNOWN, router.match("τι ώρα είναι;"))
        assertEquals(Route.UNKNOWN, router.match(""))
    }

    @Test
    fun accentAndCaseInsensitive() {
        assertEquals(Route.PLAY_MUSIC, router.match("ΠΡΟΤΕΙΝΕ ΜΟΥ ΕΝΑ ΤΡΑΓΟΥΔΙ"))
        assertEquals(Route.START_NOTES, router.match("κρατα σημειωσεις"))
        assertEquals(Route.PLAY_MUSIC, router.match("MUSIC please"))
    }

    @Test
    fun tieIsUnknown() {
        assertEquals(Route.UNKNOWN, router.match("write a song"))
    }

    // Same set the Laya baseline (#5) was scored on
    @Test
    fun spikeCommandSet() {
        val rows = File("../spikes/laya/commands.csv").readLines(Charsets.UTF_8).drop(1).filter { it.isNotBlank() }.map { it.split(",") }
        assertTrue(rows.size >= 50)
        val expected = mapOf("play_mood_music" to Route.PLAY_MUSIC, "start_transcription" to Route.START_NOTES, "none" to Route.UNKNOWN)
        val misses = rows.filter { router.match(it[1]) != expected.getValue(it[2]) }.map { "${it[0]}: ${it[1]} -> ${router.match(it[1])}, want ${it[2]}" }
        assertEquals(emptyList<String>(), misses)
    }
}
