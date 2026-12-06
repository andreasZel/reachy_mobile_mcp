package io.github.andreaszel.reachymobile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.andreaszel.reachymobile.ui.LongTranscriptionScreen
import io.github.andreaszel.reachymobile.ui.MainScreen
import io.github.andreaszel.reachymobile.ui.Screen
import io.github.andreaszel.reachymobile.ui.SpeechTestScreen
import io.github.andreaszel.reachymobile.ui.theme.ReachyTheme

class MainActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // RECORD_AUDIO is required by SpeechRecognizer even with EXTRA_AUDIO_SOURCE
        val missing = listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECORD_AUDIO).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissions.launch(missing.toTypedArray())
        setContent {
            ReachyTheme {
                var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
                when (screen) {
                    Screen.MAIN -> MainScreen(onOpenSpeechTest = { screen = Screen.SPEECH_TEST }, onOpenLongTranscription = { screen = Screen.LONG_TRANSCRIPTION })
                    Screen.SPEECH_TEST -> SpeechTestScreen(onBack = { screen = Screen.MAIN })
                    Screen.LONG_TRANSCRIPTION -> LongTranscriptionScreen(onBack = { screen = Screen.MAIN })
                }
            }
        }
    }
}
