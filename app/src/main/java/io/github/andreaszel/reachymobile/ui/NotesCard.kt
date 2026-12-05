package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.notes.NoteTaker
import java.io.File

// Saved notes files, newest first; tap one to show it
@Composable
fun NotesCard() {
    val context = LocalContext.current
    val notes = remember { McpHost.noteTaker(context) }
    val files by notes.files.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Notes", style = MaterialTheme.typography.labelLarge)
            Text(text = File(context.getExternalFilesDir(null) ?: context.filesDir, NoteTaker.DIR_NAME).path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (files.isEmpty()) Text(text = "No notes yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            files.forEach { note ->
                val isOpen = opened == note.file.name
                Column(modifier = Modifier.fillMaxWidth().clickable { opened = if (isOpen) null else note.file.name }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = note.file.name, style = MaterialTheme.typography.bodyLarge)
                    Text(text = "${note.bytes} bytes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (isOpen) Text(text = remember(note) { runCatching { note.file.readText() }.getOrElse { "Cannot read: ${it.message}" } }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
