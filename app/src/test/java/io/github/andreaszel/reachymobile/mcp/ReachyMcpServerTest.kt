package io.github.andreaszel.reachymobile.mcp

import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.github.andreaszel.reachymobile.notes.NoteTaker
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.OneShotStreamRecognizer
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random
import kotlin.time.Duration

class ReachyMcpServerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sent = mutableListOf<PhoneMessage>()
    private val robot = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
            sent.add(message)
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = emptyList()
    }
    private val stt = object : SpeechToText {
        override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = if (language == "en-US") listOf("buy milk") else emptyList()
    }
    private val notes by lazy { NoteTaker(folder.root, OneShotStreamRecognizer(stt)) }
    private val played = mutableListOf<String>()
    private val player = object : SongPlayer {
        override suspend fun play(source: String) {
            played.add(source)
        }

        override fun stop() {
        }
    }
    private var lists = SongLists(positive = listOf("happy.mp3"), neutral = listOf("calm-1.mp3", "calm-2.mp3"))
    private val host by lazy { McpHost(ReachyMcpServer.create(MoodMusic({ lists }, player, Random(1)), notes)) }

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
    fun transcriptionToolsWriteANotesFile() = run {
        notes.attach(robot)
        val started = host.client().callTool(ReachyMcpServer.START_TRANSCRIPTION, mapOf(ReachyMcpServer.ARG_LANGUAGE to "en-US"))!!
        assertEquals(false, started.isError ?: false)
        assertTrue(started.text().startsWith("Notes started: notes-"))
        notes.append(ByteArray(32_000))
        val stopped = host.client().callTool(ReachyMcpServer.STOP_TRANSCRIPTION, emptyMap())!!
        assertEquals(false, stopped.isError ?: false)
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream, PhoneMessage.Idle), sent)
        assertTrue(notes.files.value.single().file.readText().contains("buy milk"))
    }

    @Test
    fun transcriptionToolErrorsComeBackAsIsError() = run {
        val start = host.client().callTool(ReachyMcpServer.START_TRANSCRIPTION, emptyMap())!!
        assertEquals(true, start.isError)
        assertEquals("No robot connected", start.text())
        val stop = host.client().callTool(ReachyMcpServer.STOP_TRANSCRIPTION, emptyMap())!!
        assertEquals(true, stop.isError)
        assertEquals("No notes session running", stop.text())
    }

    private suspend fun call(mood: String): CallToolResult = host.client().callTool(ReachyMcpServer.PLAY_MOOD_MUSIC, mapOf(ReachyMcpServer.ARG_MOOD to mood))!!

    private fun CallToolResult.text() = content.filterIsInstance<TextContent>().joinToString(" ") { it.text }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
