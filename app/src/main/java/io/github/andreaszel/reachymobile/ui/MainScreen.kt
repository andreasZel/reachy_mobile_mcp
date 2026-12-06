package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andreaszel.reachymobile.net.NetworkAddress
import io.github.andreaszel.reachymobile.server.ServerService
import io.github.andreaszel.reachymobile.server.ServerState
import io.github.andreaszel.reachymobile.server.ServerStatus
import io.github.andreaszel.reachymobile.settings.AppSettings
import io.github.andreaszel.reachymobile.ui.components.SwitchRow

@Composable
fun MainScreen(onOpenSpeechTest: () -> Unit, onOpenLongTranscription: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings.get(context) }
    val port by settings.port.collectAsStateWithLifecycle()
    val serverState by ServerStatus.state.collectAsStateWithLifecycle()
    val ip by remember { NetworkAddress.ipv4(context) }.collectAsStateWithLifecycle(initialValue = null)
    var portInput by remember(port) { mutableStateOf(port.toString()) }
    val parsedPort = portInput.toIntOrNull()?.takeIf { it in AppSettings.PORT_RANGE }
    val running = serverState is ServerState.Running
    var captureMode by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(text = "Reachy Mobile", style = MaterialTheme.typography.headlineMedium)

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Robot connects to", style = MaterialTheme.typography.labelLarge)
                    Text(text = if (ip != null) "ws://$ip:$port" else "No network connection", style = MaterialTheme.typography.titleLarge)
                    when (val state = serverState) {
                        is ServerState.Running -> Text(text = if (state.robotConnected) "Server running, robot connected" else "Server running, waiting for robot", color = MaterialTheme.colorScheme.primary)
                        is ServerState.Failed -> Text(text = "Server failed: ${state.message}", color = MaterialTheme.colorScheme.error)
                        ServerState.Stopped -> Text(text = "Server stopped", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = portInput, onValueChange = { portInput = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, singleLine = true, enabled = !running, isError = parsedPort == null, supportingText = { Text(if (running) "Stop the server to change the port" else "${AppSettings.PORT_RANGE.first}–${AppSettings.PORT_RANGE.last}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { parsedPort?.let(settings::setPort) }, enabled = !running && parsedPort != null && parsedPort != port) {
                    Text("Save")
                }
            }

            Button(onClick = { if (running) ServerService.stop(context) else ServerService.start(context) }, enabled = running || portInput == port.toString(), modifier = Modifier.fillMaxWidth()) {
                Text(if (running) "Stop server" else "Start server")
            }

            OutlinedButton(onClick = onOpenSpeechTest, modifier = Modifier.fillMaxWidth()) {
                Text("Speech test")
            }

            OutlinedButton(onClick = onOpenLongTranscription, modifier = Modifier.fillMaxWidth()) {
                Text("Long transcription test")
            }

            CommandLogCard()

            RouterCard()

            NotesCard()

            MoodCard()

            MusicTestCard()

            SwitchRow(label = "Dataset capture mode", checked = captureMode, onCheckedChange = { captureMode = it })

            if (captureMode) DatasetCaptureCard()
        }
    }
}
