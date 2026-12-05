package io.github.andreaszel.reachymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.mood.Mood
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Calls play_mood_music through the in-process MCP client
@Composable
fun MusicTestCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val songsPath = remember { McpHost.songListFile(context).file.path }
    var result by remember { mutableStateOf<MusicResult?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Music test", style = MaterialTheme.typography.labelLarge)
            Text(text = "Song lists: $songsPath", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mood.entries.forEach { mood ->
                    OutlinedButton(onClick = {
                        scope.launch {
                            result = try {
                                val response = McpHost.get(context).client().callTool(ReachyMcpServer.PLAY_MOOD_MUSIC, mapOf(ReachyMcpServer.ARG_MOOD to mood.wireName))
                                MusicResult(response.content.filterIsInstance<TextContent>().joinToString(" ") { it.text }, response.isError == true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                MusicResult(e.message ?: e::class.simpleName.orEmpty(), true)
                            }
                        }
                    }, modifier = Modifier.weight(1f)) {
                        Text(mood.wireName)
                    }
                }
            }
            result?.let { Text(text = it.text, color = if (it.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        }
    }
}

private data class MusicResult(val text: String, val isError: Boolean)
