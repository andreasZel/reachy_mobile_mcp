package io.github.andreaszel.reachymobile.command

import io.github.andreaszel.reachymobile.stt.Transcription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Recent robot commands for the UI, newest first
object CommandLog {
    private const val MAX_ENTRIES = 20
    private val _entries = MutableStateFlow<List<CommandEntry>>(emptyList())

    val entries: StateFlow<List<CommandEntry>> = _entries.asStateFlow()

    fun add(entry: CommandEntry) {
        _entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
    }
}

data class CommandEntry(val atMillis: Long, val audioMs: Long, val tookMs: Long, val result: Transcription)
