package io.github.andreaszel.reachymobile.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.andreaszel.reachymobile.stt.AudioSourceRecognizer
import io.github.andreaszel.reachymobile.stt.SpikeConfig
import io.github.andreaszel.reachymobile.stt.WavAudio
import io.github.andreaszel.reachymobile.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LANGUAGES = listOf("el-GR", "en-US")

@Composable
fun SpeechTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<String>() }
    val recognizer = remember { AudioSourceRecognizer(context.applicationContext) { lines.add(it) } }
    val listState = rememberLazyListState()
    var config by remember { mutableStateOf(SpikeConfig()) }
    var wav by remember { mutableStateOf<WavAudio?>(null) }
    var wavName by remember { mutableStateOf<String?>(null) }
    var micGranted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { WavAudio.parse(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) } }
            wav = loaded.getOrNull()
            wavName = uri.lastPathSegment
            lines.add(loaded.fold({ "loaded $wavName: $it" }, { "load failed: ${it.message}" }))
        }
    }

    BackHandler(onBack = onBack)
    DisposableEffect(Unit) { onDispose { recognizer.release() } }
    LaunchedEffect(Unit) { recognizer.availability() }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Speech test", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Back") }
            }

            if (!micGranted) {
                Button(onClick = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Grant microphone permission (required by SpeechRecognizer)")
                }
            }

            OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text(wavName?.let { "WAV: $it" } ?: "Pick a WAV file")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LANGUAGES.forEach { language ->
                    FilterChip(selected = config.language == language, onClick = { config = config.copy(language = language) }, label = { Text(language) })
                }
            }

            SwitchRow(label = "On-device recognizer", checked = config.onDevice, onCheckedChange = { config = config.copy(onDevice = it) })
            SwitchRow(label = "EXTRA_PREFER_OFFLINE", checked = config.preferOffline, onCheckedChange = { config = config.copy(preferOffline = it) })
            SwitchRow(label = "Send format extras", checked = config.formatExtras, onCheckedChange = { config = config.copy(formatExtras = it) })
            SwitchRow(label = "Real-time pacing", checked = config.realTime, onCheckedChange = { config = config.copy(realTime = it) })
            SwitchRow(label = "1.5 s trailing silence", checked = config.trailingSilence, onCheckedChange = { config = config.copy(trailingSilence = it) })
            SwitchRow(label = "Segmented session", checked = config.segmented, onCheckedChange = { config = config.copy(segmented = it) })

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { wav?.let { recognizer.transcribe(it, config) } }, enabled = wav != null && micGranted) { Text("Transcribe") }
                OutlinedButton(onClick = { recognizer.release(); lines.add("stopped") }) { Text("Stop") }
                OutlinedButton(onClick = { recognizer.checkSupport(config) }, enabled = micGranted) { Text("Check support") }
                OutlinedButton(onClick = { recognizer.downloadModel(config) }, enabled = micGranted && config.onDevice) { Text("Download model") }
                TextButton(onClick = { lines.clear() }) { Text("Clear log") }
            }

            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(lines) { _, line ->
                    Text(text = line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
