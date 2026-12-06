package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.router.KeywordRouter
import io.github.andreaszel.reachymobile.router.Route
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// Measurement, not a gate: writes build/reports/evaluation/routing.md
class RoutingEvaluationTest {
    @Test
    fun keywordRouterReport() = runBlocking {
        val heldOut = RoutingEvaluation.read(File("../evaluation/routing.csv"))
        val tuning = RoutingEvaluation.read(File("../spikes/laya/commands.csv"))
        assertTrue(heldOut.map { it.language }.toSet() == setOf("el", "en"))
        assertTrue(heldOut.none { case -> tuning.any { it.text == case.text } })
        val router = KeywordRouter()
        val report = "# Routing: KeywordRouter\n\n" + RoutingEvaluation.markdown("Held-out set (evaluation/routing.csv)", RoutingEvaluation.score(router, heldOut)) + "\n" + RoutingEvaluation.markdown("Tuning set (spikes/laya/commands.csv)", RoutingEvaluation.score(router, tuning))
        val out = File("build/reports/evaluation/routing.md")
        out.parentFile.mkdirs()
        out.writeText(report, Charsets.UTF_8)
        println(report)
    }

    @Test
    fun markdownCountsPerLanguageAndMisses() {
        val results = listOf(RoutingResult(RoutingCase("el", "a", Route.PLAY_MUSIC), Route.PLAY_MUSIC), RoutingResult(RoutingCase("el", "b", Route.UNKNOWN), Route.START_NOTES), RoutingResult(RoutingCase("en", "c", Route.START_NOTES), Route.START_NOTES))
        val md = RoutingEvaluation.markdown("t", results)
        assertTrue(md.contains("| el | 1/2 | 0.500 |"))
        assertTrue(md.contains("| en | 1/1 | 1.000 |"))
        assertTrue(md.contains("| all | 2/3 | 0.667 |"))
        assertTrue(md.contains("| UNKNOWN | 0 | 1 | 0 |"))
        assertEquals(1, md.lines().count { it.startsWith("- ") })
    }
}
