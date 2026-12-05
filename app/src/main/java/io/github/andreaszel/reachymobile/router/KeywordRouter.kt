package io.github.andreaszel.reachymobile.router

// A word matches a stem it starts with; most matched words wins, a tie is unknown
class KeywordRouter(stems: Map<Route, List<String>> = DEFAULT_STEMS) : Router {
    private val stems = stems.mapValues { (_, list) -> list.map(TextNormalizer::normalize) }

    override suspend fun route(text: String): Route = match(text)

    fun match(text: String): Route {
        val words = TextNormalizer.tokens(text)
        val scores = stems.mapValues { (_, list) -> words.count { word -> list.any { word.startsWith(it) } } }.filterValues { it > 0 }
        val best = scores.maxOfOrNull { it.value } ?: return Route.UNKNOWN
        return scores.filterValues { it == best }.keys.singleOrNull() ?: Route.UNKNOWN
    }

    companion object {
        val DEFAULT_STEMS = mapOf(
            Route.PLAY_MUSIC to listOf("τραγουδ", "μουσικ", "κομματ", "ακουσ", "μελωδ", "song", "music", "track", "tune", "listen"),
            Route.START_NOTES to listOf("σημειω", "καταγρ", "κατεγρ", "γραψ", "υπαγορ", "note", "transcri", "dictat", "writ"),
        )
    }
}
