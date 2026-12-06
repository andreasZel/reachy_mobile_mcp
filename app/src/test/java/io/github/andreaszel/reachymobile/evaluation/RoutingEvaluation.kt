package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.router.Route
import io.github.andreaszel.reachymobile.router.Router
import java.io.File
import java.util.Locale

// Scores a Router on lang,text,tool rows, per language
object RoutingEvaluation {
    val TOOL_ROUTES = mapOf("play_mood_music" to Route.PLAY_MUSIC, "start_transcription" to Route.START_NOTES, "none" to Route.UNKNOWN)

    fun read(file: File): List<RoutingCase> = file.readLines(Charsets.UTF_8).drop(1).filter { it.isNotBlank() }.map { line ->
        val parts = line.split(",")
        require(parts.size == 3) { "Expected lang,text,tool in ${file.name}: $line" }
        RoutingCase(parts[0], parts[1], TOOL_ROUTES[parts[2]] ?: error("Unknown tool ${parts[2]} in ${file.name}"))
    }

    suspend fun score(router: Router, cases: List<RoutingCase>): List<RoutingResult> = cases.map { RoutingResult(it, router.route(it.text)) }

    fun markdown(title: String, results: List<RoutingResult>): String = buildString {
        appendLine("## $title")
        appendLine()
        appendLine("| language | correct | accuracy |")
        appendLine("|---|---|---|")
        (results.groupBy { it.case.language }.toSortedMap() + ("all" to results)).forEach { (language, rows) -> appendLine("| $language | ${rows.count { it.correct }}/${rows.size} | ${accuracy(rows)} |") }
        appendLine()
        appendLine("| true \\ predicted | ${Route.entries.joinToString(" | ")} |")
        appendLine("|---" + "|---".repeat(Route.entries.size) + "|")
        Route.entries.forEach { truth -> appendLine("| $truth | ${Route.entries.joinToString(" | ") { predicted -> results.count { it.case.expected == truth && it.predicted == predicted }.toString() }} |") }
        appendLine()
        val misses = results.filterNot { it.correct }
        appendLine(if (misses.isEmpty()) "No misses." else "Misses:")
        misses.forEach { appendLine("- ${it.case.language} \"${it.case.text}\": ${it.predicted}, expected ${it.case.expected}") }
    }

    private fun accuracy(rows: List<RoutingResult>): String = if (rows.isEmpty()) "-" else String.format(Locale.ROOT, "%.3f", rows.count { it.correct }.toDouble() / rows.size)
}

data class RoutingCase(val language: String, val text: String, val expected: Route)

data class RoutingResult(val case: RoutingCase, val predicted: Route) {
    val correct: Boolean get() = predicted == case.expected
}
