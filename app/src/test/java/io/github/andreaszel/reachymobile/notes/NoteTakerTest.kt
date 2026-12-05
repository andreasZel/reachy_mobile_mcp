package io.github.andreaszel.reachymobile.notes

import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.github.andreaszel.reachymobile.stt.SttException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class NoteTakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sent = mutableListOf<PhoneMessage>()
    private val heard = mutableListOf<Pair<Int, String>>()
    private val transcripts = mutableMapOf<String, List<String>>()
    private val robot = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
            sent.add(message)
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> = emptyList()
    }
    private val stt = object : SpeechToText {
        override suspend fun transcribe(pcm: ByteArray, language: String): List<String> {
            heard.add(pcm.size to language)
            return transcripts[language].orEmpty()
        }
    }
    private val at = LocalDateTime.of(2026, 12, 5, 14, 3, 22)
    private val notes by lazy { NoteTaker(folder.root, stt, now = { at }) }

    @Test
    fun startStreamsThenStopWritesTranscriptAndIdles() = run {
        transcripts["el-GR"] = listOf("αγόρασε γάλα", "αγόρασε γάλο")
        notes.attach(robot)
        val file = notes.start(null)
        assertEquals("notes-2026-12-05_14-03-22.md", file.name)
        assertEquals(listOf<PhoneMessage>(PhoneMessage.StartStream), sent)
        notes.append(ByteArray(32_000))
        notes.append(ByteArray(32_000))
        assertEquals(file, notes.stop())
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream, PhoneMessage.Idle), sent)
        assertEquals(listOf(64_000 to "el-GR"), heard)
        assertEquals("# Notes 2026-12-05 14:03:22\n\nαγόρασε γάλα\n\n_2 s of audio, el-GR_\n", file.readText())
        assertEquals(listOf(file), notes.files.value.map { it.file })
    }

    @Test
    fun commandLanguageIsTriedFirstThenTheOthers() = run {
        transcripts["el-GR"] = listOf("καλημέρα")
        notes.attach(robot)
        notes.start("en-US")
        notes.append(ByteArray(3_200))
        val file = notes.stop()
        assertEquals(listOf("en-US", "el-GR"), heard.map { it.second })
        assertTrue(file.readText().contains("καλημέρα\n\n_0 s of audio, el-GR_"))
    }

    @Test
    fun silenceIsSavedAsNoSpeech() = run {
        notes.attach(robot)
        val file = notes.start(null)
        notes.append(ByteArray(32_000))
        notes.stop()
        assertTrue(file.readText().endsWith("_No speech recognized in 1 s of audio_\n"))
        assertEquals(PhoneMessage.Idle, sent.last())
    }

    @Test
    fun noAudioSkipsTheRecognizer() = run {
        notes.attach(robot)
        notes.start(null)
        notes.stop()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun recognizerFailureIsWrittenAndThrownAfterStopStream() = run {
        val failing = NoteTaker(folder.root, object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = throw SttException("busy")
        }, now = { at })
        failing.attach(robot)
        val file = failing.start(null)
        failing.append(ByteArray(3_200))
        try {
            failing.stop()
            fail("Expected SttException")
        } catch (e: SttException) {
            assertEquals("el-GR: busy; en-US: busy", e.message)
        }
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream), sent)
        assertTrue(file.readText().endsWith("_Transcription failed: el-GR: busy; en-US: busy_\n"))
    }

    @Test
    fun recognizerTimeoutCountsAsFailure() = run {
        val slow = NoteTaker(folder.root, object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = awaitCancellation()
        }, languages = listOf("el-GR"), now = { at }, slack = 50.milliseconds)
        slow.attach(robot)
        slow.start(null)
        slow.append(ByteArray(320))
        try {
            slow.stop()
            fail("Expected SttException")
        } catch (e: SttException) {
            assertEquals("el-GR: timed out after 0 s", e.message)
        }
    }

    @Test
    fun audioOverTheCapIsDropped() = run {
        val capped = NoteTaker(folder.root, stt, now = { at }, maxBytes = 1_000)
        capped.attach(robot)
        capped.start(null)
        capped.append(ByteArray(600))
        capped.append(ByteArray(600))
        capped.append(ByteArray(400))
        capped.stop()
        assertEquals(listOf(1_000, 1_000), heard.map { it.first })
    }

    @Test
    fun audioOutsideASessionIsIgnored() = run {
        notes.attach(robot)
        notes.append(ByteArray(3_200))
        notes.start(null)
        notes.stop()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun startWithoutRobotFails() = run {
        try {
            notes.start(null)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("No robot connected", e.message)
        }
        assertTrue(folder.root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun stopWithoutSessionFails() = run {
        try {
            notes.stop()
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("No notes session running", e.message)
        }
    }

    @Test
    fun unstoppedSessionIsClosedByTheNextStart() = run {
        notes.attach(robot)
        val first = notes.start(null)
        val second = notes.start(null)
        assertEquals("notes-2026-12-05_14-03-22-2.md", second.name)
        assertTrue(first.readText().contains("_Interrupted"))
        assertEquals(listOf(second, first), notes.files.value.map { it.file })
    }

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }
}
