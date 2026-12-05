package io.github.andreaszel.reachymobile.command

import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mcp.ReachyMcpServer
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongLists
import io.github.andreaszel.reachymobile.music.SongPlayer
import io.github.andreaszel.reachymobile.router.CommandExecutor
import io.github.andreaszel.reachymobile.router.KeywordRouter
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.github.andreaszel.reachymobile.stt.Transcription
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration

class CommandHandlerTest {
    private val played = mutableListOf<String>()
    private val sent = mutableListOf<PhoneMessage>()
    private val entries = mutableListOf<CommandEntry>()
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
    private val host = McpHost(ReachyMcpServer.create(MoodMusic({ SongLists(neutral = listOf("calm.mp3")) }, player)))
    private val handler = CommandHandler(CommandTranscriber(stt, KeywordRouter()), CommandExecutor(KeywordRouter(), host::client), entries::add)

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
    }

    @Test
    fun silenceSendsError() = run {
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("el-GR: no speech recognized; en-US: no speech recognized")), sent)
        assertEquals(Transcription.Failed("el-GR: no speech recognized; en-US: no speech recognized"), entries.single().result)
    }

    @Test
    fun unknownGreekCommandSendsError() = run {
        transcripts["el-GR"] = listOf("τι ώρα είναι")
        handler.onCommand(robot, ByteArray(32_000))
        assertEquals(listOf<PhoneMessage>(PhoneMessage.Error("Unknown command: τι ώρα είναι")), sent)
    }

    @Test
    fun stopRequestedStopsStreamThenIdle() = run {
        handler.onStopRequested(robot)
        assertEquals(listOf(PhoneMessage.StopStream, PhoneMessage.Idle), sent)
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
