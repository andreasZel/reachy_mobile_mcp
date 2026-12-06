package io.github.andreaszel.reachymobile.mood

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Recent mood estimates for the UI, newest first
object MoodLog {
    private const val MAX_ENTRIES = 10
    private val _entries = MutableStateFlow<List<MoodEntry>>(emptyList())

    val entries: StateFlow<List<MoodEntry>> = _entries.asStateFlow()

    fun add(entry: MoodEntry) {
        _entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
    }
}

data class MoodEntry(val atMillis: Long, val tookMs: Long, val estimate: MoodEstimate)
