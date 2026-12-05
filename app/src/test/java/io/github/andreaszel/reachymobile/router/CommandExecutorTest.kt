package io.github.andreaszel.reachymobile.router

import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration

class CommandExecutorTest {
    private val played = mutableListOf<String>()
    private val player = object : SongPlayer {
        override suspend fun play(source: String) {
            played.add(source)
        }

        override fun stop() {
        }
    }
    private val sent = mutableListOf<PhoneMessage>()
    private val robot = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
            sent.add(message)
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = emptyList()
    }
    private val host = McpHost(ReachyMcpServer.create(MoodMusic({ SongLists(positive = listOf("happy.mp3"), neutral = listOf("calm.mp3")) }, player)))
    private val executor = CommandExecutor(KeywordRouter(), host::client)

    @After
    fun tearDown() = runBlocking {
        host.close()
    }

    @Test
    fun greekMusicCommandPlaysNeutralSongThenIdle() = run {
        executor.run(robot, "πρότεινέ μου ένα τραγούδι")
        assertEquals(listOf("calm.mp3"), played)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Idle), sent)
    }

    @Test
    fun musicUsesTheMoodSource() = run {
        CommandExecutor(KeywordRouter(), host::client, { Mood.POSITIVE }).run(robot, "suggest a song")
        assertEquals(listOf("happy.mp3"), played)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Idle), sent)
    }

    @Test
    fun emptySongListSendsError() = run {
        CommandExecutor(KeywordRouter(), host::client, { Mood.NEGATIVE }).run(robot, "play some music")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("No songs listed for mood negative")), sent)
    }

    @Test
    fun notesCommandCallsStartTranscription() = run {
        executor.run(robot, "take notes")
        // Stub until #10, so the tool error reaches the robot
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("Not implemented yet")), sent)
        assertTrue(played.isEmpty())
    }

    @Test
    fun unknownCommandSendsError() = run {
        executor.run(robot, "τι ώρα είναι;")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("Unknown command: τι ώρα είναι;")), sent)
        assertTrue(played.isEmpty())
    }

    @Test
    fun mcpFailureSendsError() = run {
        CommandExecutor(KeywordRouter(), { error("MCP down") }).run(robot, "take notes")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("MCP down")), sent)
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
