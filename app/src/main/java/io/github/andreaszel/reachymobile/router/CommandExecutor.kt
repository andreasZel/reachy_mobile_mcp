package io.github.andreaszel.reachymobile.router

import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource

// MCP client side: routes command text and calls the matching tool
class CommandExecutor(private val router: Router, private val client: suspend () -> Client, private val mood: suspend (RobotLink) -> Mood = { Mood.NEUTRAL }, private val log: (String) -> Unit = {}) {
    suspend fun run(robot: RobotLink, text: String, language: String? = null): CommandRun {
        val started = TimeSource.Monotonic.markNow()
        val route = router.route(text)
        val routeMs = started.elapsedNow().inWholeMilliseconds
        log("Route for \"$text\": $route")
        var current: Mood? = null
        var moodMs: Long? = null
        var toolMs: Long? = null
        guarded(robot) {
            when (route) {
                Route.UNKNOWN -> robot.send(PhoneMessage.Error("Unknown command: $text"))
                Route.PLAY_MUSIC -> {
                    val moodStarted = TimeSource.Monotonic.markNow()
                    val estimated = mood(robot).also { current = it }
                    moodMs = moodStarted.elapsedNow().inWholeMilliseconds
                    val toolStarted = TimeSource.Monotonic.markNow()
                    val result = client().callTool(ReachyMcpServer.PLAY_MOOD_MUSIC, mapOf(ReachyMcpServer.ARG_MOOD to estimated.wireName))
                    toolMs = toolStarted.elapsedNow().inWholeMilliseconds
                    robot.send(failureOf(result) ?: PhoneMessage.Idle)
                }
                // start_transcription sends start_stream itself, idle comes after stop
                Route.START_NOTES -> {
                    val toolStarted = TimeSource.Monotonic.markNow()
                    val result = client().callTool(ReachyMcpServer.START_TRANSCRIPTION, language?.let { mapOf(ReachyMcpServer.ARG_LANGUAGE to it) }.orEmpty())
                    toolMs = toolStarted.elapsedNow().inWholeMilliseconds
                    failureOf(result)?.let { robot.send(it) }
                }
            }
        }
        return CommandRun(route, current, routeMs, moodMs, toolMs)
    }

    // stop_transcription sends stop_stream and idle itself
    suspend fun stopNotes(robot: RobotLink) {
        guarded(robot) { failureOf(client().callTool(ReachyMcpServer.STOP_TRANSCRIPTION, emptyMap()))?.let { robot.send(it) } }
    }

    private suspend fun guarded(robot: RobotLink, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Command failed: $e")
            robot.send(PhoneMessage.Error(e.message ?: e::class.simpleName.orEmpty()))
        }
    }

    private fun failureOf(result: CallToolResult?): PhoneMessage.Error? = when {
        result == null -> PhoneMessage.Error("No tool result")
        result.isError == true -> PhoneMessage.Error(result.content.filterIsInstance<TextContent>().joinToString(" ") { it.text })
        else -> null
    }
}

// Stage times in ms, null when the stage did not run
data class CommandRun(val route: Route, val mood: Mood?, val routeMs: Long, val moodMs: Long?, val toolMs: Long?)
