package io.github.andreaszel.reachymobile.mcp

import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.notes.NoteTaker
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object ReachyMcpServer {
    const val NAME = "reachy-mobile"
    const val VERSION = "0.1.0"
    const val PLAY_MOOD_MUSIC = "play_mood_music"
    const val START_TRANSCRIPTION = "start_transcription"
    const val STOP_TRANSCRIPTION = "stop_transcription"
    const val ARG_MOOD = "mood"
    const val ARG_LANGUAGE = "language"

    fun create(music: MoodMusic, notes: NoteTaker): Server {
        val server = Server(Implementation(name = NAME, version = VERSION), ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false))))
        val moodSchema = ToolSchema(properties = buildJsonObject { putJsonObject(ARG_MOOD) { put("type", "string"); putJsonArray("enum") { Mood.entries.forEach { add(it.wireName) } } } }, required = listOf(ARG_MOOD))

        server.addTool(name = PLAY_MOOD_MUSIC, description = "Play a random song from the list for the given mood", inputSchema = moodSchema) { request ->
            val value = (request.arguments?.get(ARG_MOOD) as? JsonPrimitive)?.contentOrNull
            val mood = value?.let(Mood::fromWire) ?: return@addTool failure("Invalid mood: $value")
            guarded { "Playing ${music.play(mood)}" }
        }

        val languageSchema = ToolSchema(properties = buildJsonObject { putJsonObject(ARG_LANGUAGE) { put("type", "string"); put("description", "BCP 47 tag tried first, e.g. el-GR") } })
        server.addTool(name = START_TRANSCRIPTION, description = "Ask the robot to stream audio and start a timestamped Markdown notes file", inputSchema = languageSchema) { request ->
            val language = (request.arguments?.get(ARG_LANGUAGE) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
            guarded { "Notes started: ${notes.start(language).name}" }
        }
        server.addTool(name = STOP_TRANSCRIPTION, description = "Stop the robot's audio stream, write the transcript and close the notes file") {
            guarded { "Notes saved: ${notes.stop().name}" }
        }
        return server
    }

    private suspend fun guarded(block: suspend () -> String): CallToolResult = try {
        CallToolResult(content = listOf(TextContent(text = block())))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failure(e.message ?: e::class.simpleName.orEmpty())
    }

    private fun failure(message: String) = CallToolResult(content = listOf(TextContent(text = message)), isError = true)
}
