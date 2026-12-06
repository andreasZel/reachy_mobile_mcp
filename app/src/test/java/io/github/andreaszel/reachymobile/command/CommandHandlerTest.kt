package io.github.andreaszel.reachymobile.command

import io.github.andreaszel.reachymobile.evaluation.CommandTiming
import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.github.andreaszel.reachymobile.notes.NoteTaker
import io.github.andreaszel.reachymobile.router.CommandExecutor
import io.github.andreaszel.reachymobile.router.KeywordRouter
import io.github.andreaszel.reachymobile.router.Route
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.OneShotStreamRecognizer
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.github.andreaszel.reachymobile.stt.Transcription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration

class CommandHandlerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val played = mutableListOf<String>()
    private val sent = mutableListOf<PhoneMessage>()
    private val entries = mutableListOf<CommandEntry>()
    private val timings = mutableListOf<CommandTiming>()
    private val transcripts = mutableMapOf<String, List<String>>()
    private val player = object : SongPlayer {
        override suspend fun play(source: String) {
            played.add(source)
        }

        override fun stop() {
        }
    }
    private val robot = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
            sent.add(message)
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = emptyList()
    }
    private val stt = object : SpeechToText {
        override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = transcripts[language].orEmpty()
    }
    private val notes by lazy { NoteTaker(folder.root, OneShotStreamRecognizer(stt)) }
    private val host by lazy { McpHost(ReachyMcpServer.create(MoodMusic({ SongLists(neutral = listOf("calm.mp3")) }, player), notes)) }
    private val handler by lazy { CommandHandler(CommandTranscriber(stt, KeywordRouter()), CommandExecutor(KeywordRouter(), host::client), notes, entries::add, timings::add) }

    @After
    fun tearDown() = runBlocking {
        host.close()
    }

    @Test
    fun englishMusicCommandPlaysSongThenIdle() = run {
        transcripts["en-US"] = listOf("suggest a song")
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf("calm.mp3"), played)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Idle), sent)
        assertEquals(1000L, entries.single().audioMs)
        assertEquals("suggest a song", (entries.single().result as Transcription.Text).text)
        val timing = timings.single()
        assertEquals(listOf("en-US", "suggest a song", Route.PLAY_MUSIC, Mood.NEUTRAL, null), listOf(timing.language, timing.transcript, timing.route, timing.mood, timing.sttError))
        assertTrue(timing.moodMs != null && timing.toolMs != null && timing.totalMs >= timing.sttMs)
    }

    @Test
    fun silenceSendsError() = run {
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("el-GR: no speech recognized; en-US: no speech recognized")), sent)
        assertEquals(Transcription.Failed("el-GR: no speech recognized; en-US: no speech recognized"), entries.single().result)
        assertEquals("el-GR: no speech recognized; en-US: no speech recognized", timings.single().sttError)
        assertEquals(null, timings.single().route)
    }

    @Test
    fun unknownGreekCommandSendsError() = run {
        transcripts["el-GR"] = listOf("τι ώρα είναι")
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("Unknown command: τι ώρα είναι")), sent)
    }

    @Test
    fun greekNotesStreamIsSavedAsMarkdown() = run {
        transcripts["el-GR"] = listOf("κράτα σημειώσεις")
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf<PhoneMessage>(PhoneMessage.StartStream), sent)
        transcripts["el-GR"] = listOf("αγόρασε γάλα")
        handler.onStreamAudio(robot, ByteArray(32_000))
        handler.onStreamAudio(robot, ByteArray(32_000))
        handler.onStopRequested(robot)
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream, PhoneMessage.Idle), sent)
        val text = notes.files.value.single().file.readText()
        assertTrue(text, text.endsWith("\n\n**00:00** αγόρασε γάλα\n\n_2 s of audio, el-GR_\n"))
    }

    @Test
    fun stopRequestedWithoutNotesSendsError() = run {
        handler.onStopRequested(robot)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("No notes session running")), sent)
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
