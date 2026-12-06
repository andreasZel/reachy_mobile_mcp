package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.mood.FrameMoodSource
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.mood.MoodHost
import io.github.andreaszel.reachymobile.mood.MoodLog
import io.github.andreaszel.reachymobile.server.ServerStatus
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// Mood estimates from robot frames, plus a manual test while idle
@Composable
fun MoodCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by MoodLog.entries.collectAsStateWithLifecycle()
    val robot by ServerStatus.robot.collectAsStateWithLifecycle()
    val modelFile = remember { MoodHost.modelFile(context).file }
    val modelFound = remember(entries) { modelFile.isFile }
    var busy by remember { mutableStateOf(false) }
    val timeFormat = DateFormat.getTimeInstance(DateFormat.MEDIUM)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Mood", style = MaterialTheme.typography.labelLarge)
            Text(text = "Model: ${modelFile.path}" + if (modelFound) "" else " (missing, mood is always neutral)", style = MaterialTheme.typography.bodySmall, color = if (modelFound) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = {
                val source = robot ?: return@OutlinedButton
                busy = true
                scope.launch {
                    try {
                        MoodHost.source(context).estimate { source.captureWhileIdle(FrameMoodSource.FRAME_COUNT, FrameMoodSource.TIMEOUT) }
                    } finally {
                        busy = false
                    }
                }
            }, enabled = robot != null && !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Reading mood..." else if (robot == null) "Read mood (no robot)" else "Read mood from ${FrameMoodSource.FRAME_COUNT} frames")
            }
            if (entries.isEmpty()) Text(text = "No estimates yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            entries.forEach { entry ->
                val estimate = entry.estimate
                Column {
                    Text(text = estimate.mood.wireName, style = MaterialTheme.typography.bodyLarge)
                    estimate.probabilities?.let { probs -> Text(text = Mood.entries.zip(probs).joinToString("  ") { (mood, p) -> String.format(Locale.ROOT, "%s %.2f", mood.wireName, p) }, style = MaterialTheme.typography.bodySmall) }
                    estimate.fallback?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Text(text = "${timeFormat.format(Date(entry.atMillis))} · ${estimate.faces}/${estimate.frames} faces · ${entry.tookMs} ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
