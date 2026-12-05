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
import io.github.andreaszel.reachymobile.ui.MainScreen
import io.github.andreaszel.reachymobile.ui.SpeechTestScreen
import io.github.andreaszel.reachymobile.ui.theme.ReachyTheme

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            ReachyTheme {
                var speechTest by rememberSaveable { mutableStateOf(false) }
                if (speechTest) SpeechTestScreen(onBack = { speechTest = false }) else MainScreen(onOpenSpeechTest = { speechTest = true })
            }
        }
    }
}
