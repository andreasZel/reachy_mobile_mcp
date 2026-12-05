package io.github.andreaszel.reachymobile.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ServerStatus {
    private val _state = MutableStateFlow<ServerState>(ServerState.Stopped)

    val state: StateFlow<ServerState> = _state.asStateFlow()

    internal fun update(value: ServerState) {
        _state.value = value
    }
}

sealed interface ServerState {
    data object Stopped : ServerState
    data class Running(val port: Int, val robotConnected: Boolean = false) : ServerState
    data class Failed(val message: String) : ServerState
}
