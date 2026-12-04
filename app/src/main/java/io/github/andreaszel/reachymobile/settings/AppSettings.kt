package io.github.andreaszel.reachymobile.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppSettings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _port = MutableStateFlow(prefs.getInt(KEY_PORT, DEFAULT_PORT))

    val port: StateFlow<Int> = _port.asStateFlow()

    fun setPort(value: Int) {
        require(value in PORT_RANGE) { "Port must be in $PORT_RANGE" }
        prefs.edit { putInt(KEY_PORT, value) }
        _port.value = value
    }

    companion object {
        const val DEFAULT_PORT = 8765
        val PORT_RANGE = 1024..65535
        private const val KEY_PORT = "port"

        @Volatile
        private var instance: AppSettings? = null

        fun get(context: Context): AppSettings = instance ?: synchronized(this) { instance ?: AppSettings(context.applicationContext).also { instance = it } }
    }
}
