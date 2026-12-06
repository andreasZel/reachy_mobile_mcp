package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.router.KeywordRouter
import io.github.andreaszel.reachymobile.router.LayaRouter
import io.github.andreaszel.reachymobile.router.LayaTestFiles
import io.github.andreaszel.reachymobile.router.Route
import io.github.andreaszel.reachymobile.router.Router
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

// Measurement, not a gate: writes build/reports/evaluation/routing.md and routing-laya.md
class RoutingEvaluationTest {
    // Laya int8 probabilities recorded on PC (golden.json) vs keyword
    @Test
    fun layaRouterReport() = runBlocking {
        val model = LayaTestFiles.recorded(fp32 = false)
        val keyword = KeywordRouter()
        val keywordFirst = object : Router {
            override suspend fun route(text: String): Route = keyword.match(text).takeIf { it != Route.UNKNOWN } ?: LayaRouter({ model }, object : Router {
                override suspend fun route(text: String): Route = Route.UNKNOWN
            }).route(text)
        }
        val routers = listOf("LayaRouter, gate ${LayaRouter.DEFAULT_THRESHOLD} then keyword (shipped)" to LayaRouter({ model }, keyword), "Laya alone (argmax)" to LayaRouter({ model }, keyword, threshold = 0f), "Laya fp32 alone (argmax)" to LayaRouter({ LayaTestFiles.recorded(fp32 = true) }, keyword, threshold = 0f), "Keyword, then Laya >= ${LayaRouter.DEFAULT_THRESHOLD} when unknown" to keywordFirst, "KeywordRouter" to keyword)
        val sets = listOf("Held-out set (evaluation/routing.csv)" to RoutingEvaluation.read(File("../evaluation/routing.csv")), "Tuning set (spikes/laya/commands.csv)" to RoutingEvaluation.read(File("../spikes/laya/commands.csv")))
        val report = buildString {
            appendLine("# Routing: Laya vs keyword")
            appendLine()
            appendLine("Laya probabilities recorded by spikes/laya/golden.py (int8 unless named, ONNX Runtime 1.32 on the PC CPU); the phone's ARM int8 kernels can differ.")
            appendLine()
            appendLine("| router | ${sets.joinToString(" | ") { it.first }} |")
            appendLine("|---|" + "---|".repeat(sets.size))
            routers.forEach { (name, router) -> appendLine("| $name | ${sets.joinToString(" | ") { (_, cases) -> summary(runBlocking { RoutingEvaluation.score(router, cases) }) }} |") }
            appendLine()
            sets.forEach { (title, cases) ->
                val gated = cases.filter { case -> model.probabilities(case.text).max() >= LayaRouter.DEFAULT_THRESHOLD }
                val wrong = RoutingEvaluation.score(LayaRouter({ model }, keyword, threshold = 0f), gated).count { !it.correct }
                appendLine("$title: Laya answers ${gated.size}/${cases.size} at >= ${LayaRouter.DEFAULT_THRESHOLD}, $wrong wrong.")
                appendLine()
            }
            routers.take(2).forEach { (name, router) -> sets.forEach { (title, cases) -> append(RoutingEvaluation.markdown("$name, $title", RoutingEvaluation.score(router, cases))).appendLine() } }
        }
        val out = File("build/reports/evaluation/routing-laya.md")
        out.parentFile.mkdirs()
        out.writeText(report, Charsets.UTF_8)
        println(report)
    }

    private fun summary(results: List<RoutingResult>): String = results.groupBy { it.case.language }.toSortedMap().map { (language, rows) -> String.format(Locale.ROOT, "%s %.3f", language, rows.count { it.correct }.toDouble() / rows.size) }.joinToString(", ") + String.format(Locale.ROOT, ", all %.3f", results.count { it.correct }.toDouble() / results.size)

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
