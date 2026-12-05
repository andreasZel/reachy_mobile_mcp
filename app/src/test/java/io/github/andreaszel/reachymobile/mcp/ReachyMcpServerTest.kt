package io.github.andreaszel.reachymobile.mcp

import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ReachyMcpServerTest {
    private val played = mutableListOf<String>()
    private val player = object : SongPlayer {
        override suspend fun play(source: String) {
            played.add(source)
        }

        override fun stop() {
        }
    }
    private var lists = SongLists(positive = listOf("happy.mp3"), neutral = listOf("calm-1.mp3", "calm-2.mp3"))
    private val host = McpHost(ReachyMcpServer.create(MoodMusic({ lists }, player, Random(1))))

    @After
    fun tearDown() = runBlocking {
        host.close()
    }

    @Test
    fun listsAllTools() = run {
        val names = host.client().listTools().tools.map { it.name }.toSet()
        assertEquals(setOf(ReachyMcpServer.PLAY_MOOD_MUSIC, ReachyMcpServer.START_TRANSCRIPTION, ReachyMcpServer.STOP_TRANSCRIPTION), names)
    }

    @Test
    fun playMoodMusicPlaysASongFromThatList() = run {
        val result = call("positive")
        assertEquals(false, result.isError ?: false)
        assertEquals("Playing happy.mp3", result.text())
        assertEquals(listOf("happy.mp3"), played)
    }

    @Test
    fun playMoodMusicPicksFromTheMoodList() = run {
        repeat(5) { call("neutral") }
        assertTrue(played.all { it in lists.neutral })
    }

    @Test
    fun emptyListIsAnError() = run {
        val result = call("negative")
        assertEquals(true, result.isError)
        assertEquals("No songs listed for mood negative", result.text())
        assertTrue(played.isEmpty())
    }

    @Test
    fun unknownMoodIsAnError() = run {
        val result = call("happy")
        assertEquals(true, result.isError)
        assertTrue(played.isEmpty())
    }

    @Test
    fun transcriptionToolsAreStubs() = run {
        assertEquals(true, host.client().callTool(ReachyMcpServer.START_TRANSCRIPTION, emptyMap())?.isError)
        assertEquals(true, host.client().callTool(ReachyMcpServer.STOP_TRANSCRIPTION, emptyMap())?.isError)
    }

    private suspend fun call(mood: String): CallToolResult = host.client().callTool(ReachyMcpServer.PLAY_MOOD_MUSIC, mapOf(ReachyMcpServer.ARG_MOOD to mood))!!

    private fun CallToolResult.text() = content.filterIsInstance<TextContent>().joinToString(" ") { it.text }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
