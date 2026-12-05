package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.command.CommandLog
import io.github.andreaszel.reachymobile.stt.Transcription
import java.text.DateFormat
import java.util.Date

// Transcripts of the robot's commands, newest first
@Composable
fun CommandLogCard() {
    val entries by CommandLog.entries.collectAsStateWithLifecycle()
    val timeFormat = DateFormat.getTimeInstance(DateFormat.MEDIUM)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Robot commands", style = MaterialTheme.typography.labelLarge)
            if (entries.isEmpty()) Text(text = "No commands yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            entries.forEach { entry ->
                Column {
                    when (val result = entry.result) {
                        is Transcription.Text -> Text(text = "\"${result.text}\"", style = MaterialTheme.typography.bodyLarge)
                        is Transcription.Failed -> Text(text = result.reason, color = MaterialTheme.colorScheme.error)
                    }
                    val detail = (entry.result as? Transcription.Text)?.let { "${it.language} · ${it.route.name.lowercase()} · " }.orEmpty()
                    Text(text = "${timeFormat.format(Date(entry.atMillis))} · $detail${entry.audioMs} ms audio · ${entry.tookMs} ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
