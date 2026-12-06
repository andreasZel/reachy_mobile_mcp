package io.github.andreaszel.reachymobile.router

import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.mood.CropRule
import io.github.andreaszel.reachymobile.mood.FaceCrop
import io.github.andreaszel.reachymobile.mood.FaceCropper
import io.github.andreaszel.reachymobile.mood.FrameMoodSource
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.mood.MoodEstimator
import io.github.andreaszel.reachymobile.mood.MoodModel
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.github.andreaszel.reachymobile.notes.NoteTaker
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.OneShotStreamRecognizer
import io.github.andreaszel.reachymobile.stt.SpeechToText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration

class CommandExecutorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val heardLanguages = mutableListOf<String>()
    private val stt = object : SpeechToText {
        override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = listOf("buy milk").also { heardLanguages.add(language) }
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
    private val sent = mutableListOf<PhoneMessage>()
    private val robot = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
            sent.add(message)
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = emptyList()
    }
    private val host by lazy { McpHost(ReachyMcpServer.create(MoodMusic({ SongLists(positive = listOf("happy.mp3"), neutral = listOf("calm.mp3")) }, player), notes)) }
    private val executor by lazy { CommandExecutor(KeywordRouter(), host::client) }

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
        val result = CommandExecutor(KeywordRouter(), host::client, { Mood.POSITIVE }).run(robot, "suggest a song")
        assertEquals(listOf("happy.mp3"), played)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Idle), sent)
        assertEquals(Route.PLAY_MUSIC, result.route)
        assertEquals(Mood.POSITIVE, result.mood)
        assertTrue(result.moodMs != null && result.toolMs != null)
    }

    @Test
    fun musicFlowCapturesFramesEstimatesMoodAndPlays() = run {
        val requested = mutableListOf<Int>()
        val camera = object : RobotLink by robot {
            override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = List(count) { byteArrayOf(1) }.also { requested.add(count) }
        }
        val cropper = object : FaceCropper {
            override fun crop(jpeg: ByteArray): FaceCrop = FaceCrop(IntArray(CropRule.SIZE * CropRule.SIZE), 0.9f)
        }
        val model = object : MoodModel {
            override fun predict(input: FloatArray, count: Int): List<FloatArray> = List(count) { floatArrayOf(0.7f, 0.2f, 0.1f) }
        }
        CommandExecutor(KeywordRouter(), host::client, FrameMoodSource(MoodEstimator(cropper, { model }))::mood).run(camera, "suggest a song")
        assertEquals(listOf(5), requested)
        assertEquals(listOf("happy.mp3"), played)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Idle), sent)
    }

    @Test
    fun emptySongListSendsError() = run {
        CommandExecutor(KeywordRouter(), host::client, { Mood.NEGATIVE }).run(robot, "play some music")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("No songs listed for mood negative")), sent)
    }

    @Test
    fun notesCommandStartsStreamingThenStopIdles() = run {
        notes.attach(robot)
        executor.run(robot, "take notes", "en-US")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.StartStream), sent)
        notes.append(ByteArray(3_200))
        executor.stopNotes(robot)
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream, PhoneMessage.Idle), sent)
        assertEquals(listOf("en-US"), heardLanguages)
        assertTrue(played.isEmpty())
    }

    @Test
    fun notesWithoutRobotSendsError() = run {
        executor.run(robot, "κράτα σημειώσεις")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("No robot connected")), sent)
    }

    @Test
    fun stopWithoutNotesSendsError() = run {
        executor.stopNotes(robot)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("No notes session running")), sent)
    }

    @Test
    fun unknownCommandSendsError() = run {
        val result = executor.run(robot, "τι ώρα είναι;")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("Unknown command: τι ώρα είναι;")), sent)
        assertTrue(played.isEmpty())
        assertEquals(CommandRun(Route.UNKNOWN, null, result.routeMs, null, null), result)
    }

    @Test
    fun mcpFailureSendsError() = run {
        CommandExecutor(KeywordRouter(), { error("MCP down") }).run(robot, "take notes")
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("MCP down")), sent)
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
