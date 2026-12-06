package io.github.andreaszel.reachymobile.router

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Recent routing decisions and model load state for the UI
object LayaLog {
    private const val MAX_ENTRIES = 10
    private val _decisions = MutableStateFlow<List<LayaEntry>>(emptyList())
    private val _status = MutableStateFlow("Not loaded")

    val decisions: StateFlow<List<LayaEntry>> = _decisions.asStateFlow()
    val status: StateFlow<String> = _status.asStateFlow()

    fun add(decision: LayaDecision) {
        _decisions.update { (listOf(LayaEntry(System.currentTimeMillis(), decision)) + it).take(MAX_ENTRIES) }
    }

    fun status(text: String) {
        _status.value = text
    }
}

data class LayaEntry(val atMillis: Long, val decision: LayaDecision)
