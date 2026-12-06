package io.github.andreaszel.reachymobile.ui

import android.net.Uri
import android.os.Build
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
import io.github.andreaszel.reachymobile.stt.CatchUp
import io.github.andreaszel.reachymobile.stt.LongSpikeConfig
import io.github.andreaszel.reachymobile.stt.LongSpikeMode
import io.github.andreaszel.reachymobile.stt.LongTranscriptionSpike
import io.github.andreaszel.reachymobile.stt.WavAudio
import io.github.andreaszel.reachymobile.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LANGUAGES = listOf("el-GR", "en-US")
private val OVERLAPS = listOf(0, 500, 1000, 2000)

@Composable
fun LongTranscriptionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<String>() }
    var summary by remember { mutableStateOf<String?>(null) }
    val spike = remember { LongTranscriptionSpike(context.applicationContext, { lines.add(it) }, { report, file -> summary = report.summary() + (file?.let { "\n${it.path}" } ?: "") }) }
    val listState = rememberLazyListState()
    var config by remember { mutableStateOf(LongSpikeConfig()) }
    var wav by remember { mutableStateOf<WavAudio?>(null) }
    var wavName by remember { mutableStateOf<String?>(null) }
    var reference by remember { mutableStateOf<String?>(null) }
    var referenceName by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("idle") }
    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { WavAudio.parse(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) } }
            wav = loaded.getOrNull()
            wavName = uri.lastPathSegment
            lines.add(loaded.fold({ "loaded $wavName: $it" }, { "load failed: ${it.message}" }))
        }
    }
    val referencePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } } }
            reference = loaded.getOrNull()
            referenceName = uri.lastPathSegment
            lines.add(loaded.fold({ "reference $referenceName: ${it.length} chars" }, { "reference failed: ${it.message}" }))
        }
    }

    BackHandler(onBack = onBack)
    DisposableEffect(Unit) { onDispose { spike.stop(report = false) } }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }
    LaunchedEffect(Unit) {
        while (true) {
            running = spike.isRunning
            status = spike.status()
            delay(500)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Long transcription", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("Back") }
            }

            OutlinedButton(onClick = { wavPicker.launch(arrayOf("audio/*")) }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Text(wavName?.let { "WAV: $it" } ?: "Pick a WAV file (5+ min)")
            }
            OutlinedButton(onClick = { referencePicker.launch(arrayOf("text/*")) }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Text(referenceName?.let { "Reference: $it" } ?: "Pick the reference text (optional)")
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LANGUAGES.forEach { language ->
                    FilterChip(selected = config.language == language, onClick = { config = config.copy(language = language) }, label = { Text(language) }, enabled = !running)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LongSpikeMode.entries.forEach { mode ->
                    FilterChip(selected = config.mode == mode, onClick = { config = config.copy(mode = mode) }, label = { Text(mode.label) }, enabled = !running)
                }
            }
            if (config.mode == LongSpikeMode.RESTART_BUFFERED) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("Overlap")
                    OVERLAPS.forEach { overlap ->
                        FilterChip(selected = config.overlapMs == overlap, onClick = { config = config.copy(overlapMs = overlap) }, label = { Text("$overlap ms") }, enabled = !running)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("Catch-up")
                    CatchUp.entries.forEach { catchUp ->
                        FilterChip(selected = config.catchUp == catchUp, onClick = { config = config.copy(catchUp = catchUp) }, label = { Text(catchUp.label) }, enabled = !running)
                    }
                }
            }

            SwitchRow(label = "On-device recognizer", checked = config.onDevice, onCheckedChange = { config = config.copy(onDevice = it) }, enabled = !running)
            SwitchRow(label = "Word timing (Android 14+)", checked = config.wordTiming, onCheckedChange = { config = config.copy(wordTiming = it) }, enabled = !running && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { wav?.let { summary = null; spike.start(it, reference, config) } }, enabled = wav != null && !running) { Text("Start") }
                OutlinedButton(onClick = { spike.stop() }, enabled = running) { Text("Stop") }
                TextButton(onClick = { lines.clear() }) { Text("Clear log") }
            }

            Text(text = status, style = MaterialTheme.typography.bodyMedium)
            summary?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(lines) { _, line ->
                    Text(text = line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
