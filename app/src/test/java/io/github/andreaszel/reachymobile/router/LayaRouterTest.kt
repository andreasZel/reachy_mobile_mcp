package io.github.andreaszel.reachymobile.router

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class LayaRouterTest {
    private val keyword = object : Router {
        override suspend fun route(text: String): Route = Route.START_NOTES
    }

    @Test
    fun confidentLayaAnswerWins() = runBlocking {
        val decisions = mutableListOf<LayaDecision>()
        val router = LayaRouter({ LayaModel { floatArrayOf(0.9f, 0.05f, 0.05f) } }, keyword, onDecision = decisions::add)
        assertEquals(Route.PLAY_MUSIC, router.route("song"))
        assertTrue(decisions.single().byLaya)
    }

    @Test
    fun confidentNoneIsUnknown() = runBlocking {
        assertEquals(Route.UNKNOWN, LayaRouter({ LayaModel { floatArrayOf(0.05f, 0.05f, 0.9f) } }, keyword).route("delete my notes"))
    }

    @Test
    fun lowConfidenceFallsBackToKeyword() = runBlocking {
        val decision = LayaRouter({ LayaModel { floatArrayOf(0.6f, 0.3f, 0.1f) } }, keyword).decide("notes")
        assertEquals(Route.START_NOTES, decision.route)
        assertFalse(decision.byLaya)
        assertEquals("Low confidence: play_mood_music 0.60", decision.fallbackReason)
    }

    @Test
    fun missingOrFailingModelFallsBack() = runBlocking {
        assertEquals("No Laya model", LayaRouter({ null }, keyword).decide("a").fallbackReason)
        val failed = LayaRouter({ LayaModel { error("boom") } }, keyword).decide("a")
        assertEquals(Route.START_NOTES, failed.route)
        assertEquals("Laya failed: boom", failed.fallbackReason)
    }

    @Test
    fun sameTextIsScoredOnce() = runBlocking {
        var calls = 0
        val router = LayaRouter({ LayaModel { calls++; floatArrayOf(0.9f, 0.05f, 0.05f) } }, keyword)
        router.route("song")
        router.route("song")
        router.route("music")
        assertEquals(2, calls)
    }

    @Test
    fun onnxFp32MatchesPythonProbabilities() {
        val model = LayaTestFiles.onnxFp32
        assumeNotNull(model)
        LayaTestFiles.golden.forEach { case ->
            val probs = model!!.probabilities(case.text)
            case.probsFp32.forEachIndexed { i, p -> assertEquals("${case.text} option $i", p, probs[i], 2e-3f) }
        }
    }
}
