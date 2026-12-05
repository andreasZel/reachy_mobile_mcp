package io.github.andreaszel.reachymobile.music

import io.github.andreaszel.reachymobile.mood.Mood
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Song sources per mood: file paths or URLs
@Serializable
data class SongLists(val positive: List<String> = emptyList(), val neutral: List<String> = emptyList(), val negative: List<String> = emptyList()) {
    fun forMood(mood: Mood): List<String> = when (mood) {
        Mood.POSITIVE -> positive
        Mood.NEUTRAL -> neutral
        Mood.NEGATIVE -> negative
    }

    fun map(transform: (String) -> String): SongLists = SongLists(positive.map(transform), neutral.map(transform), negative.map(transform))

    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

        fun parse(text: String): SongLists = json.decodeFromString(serializer(), text)

        fun encode(lists: SongLists): String = json.encodeToString(serializer(), lists)
    }
}
