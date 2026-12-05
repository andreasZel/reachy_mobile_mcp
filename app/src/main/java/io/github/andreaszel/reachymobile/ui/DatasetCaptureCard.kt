package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.dataset.DatasetStore
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.server.ServerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

// Debug: asks the robot for frames and saves them under a session and mood label
@Composable
fun DatasetCaptureCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { DatasetStore.get(context) }
    val sessions by store.sessions.collectAsStateWithLifecycle()
    val robot by ServerStatus.robot.collectAsStateWithLifecycle()
    var session by remember { mutableStateOf(DatasetStore.defaultSession("day")) }
    var countInput by remember { mutableStateOf("10") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CaptureMessage?>(null) }
    val count = countInput.toIntOrNull()?.takeIf { it in DatasetStore.COUNT_RANGE }
    val sessionValid = runCatching { DatasetStore.sessionId(session) }.isSuccess

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Mood dataset capture", style = MaterialTheme.typography.labelLarge)
            Text(text = File(context.getExternalFilesDir(null) ?: context.filesDir, DatasetStore.DIR_NAME).path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(value = session, onValueChange = { session = it }, label = { Text("Session (date_lighting)") }, singleLine = true, isError = !sessionValid, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = countInput, onValueChange = { countInput = it.filter(Char::isDigit).take(2) }, label = { Text("Frames per capture") }, singleLine = true, isError = count == null, supportingText = { Text("${DatasetStore.COUNT_RANGE.first}–${DatasetStore.COUNT_RANGE.last}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            if (robot == null) Text(text = "Connect the robot to capture", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mood.entries.forEach { mood ->
                    Button(onClick = {
                        val link = robot ?: return@Button
                        busy = true
                        scope.launch {
                            result = try {
                                val saved = store.capture(link, session, mood, count ?: return@launch)
                                CaptureMessage("Saved ${saved.files.size} ${mood.wireName}${if (saved.dropped > 0) ", dropped ${saved.dropped} non-JPEG" else ""}", false)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                CaptureMessage(e.message ?: e::class.simpleName.orEmpty(), true)
                            } finally {
                                busy = false
                            }
                        }
                    }, enabled = robot != null && !busy && count != null && sessionValid, modifier = Modifier.weight(1f)) {
                        Text(mood.wireName)
                    }
                }
            }
            result?.let { Text(text = it.text, color = if (it.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            if (sessions.isEmpty()) Text(text = "No captures yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            sessions.forEach { counts ->
                Text(text = "${counts.session}: ${Mood.entries.joinToString(" · ") { "${it.wireName} ${counts.counts[it] ?: 0}" }}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private data class CaptureMessage(val text: String, val isError: Boolean)
