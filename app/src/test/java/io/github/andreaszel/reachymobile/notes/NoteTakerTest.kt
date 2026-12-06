package io.github.andreaszel.reachymobile.notes

import io.github.andreaszel.reachymobile.evaluation.NotesRun
import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.stt.AudioSpan
import io.github.andreaszel.reachymobile.stt.OneShotStreamRecognizer
import io.github.andreaszel.reachymobile.stt.ScriptedStreamRecognizer
import io.github.andreaszel.reachymobile.stt.SessionEnd
import io.github.andreaszel.reachymobile.stt.SessionOutcome
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.github.andreaszel.reachymobile.stt.StreamConfig
import io.github.andreaszel.reachymobile.stt.SttException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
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
    private val runs = mutableListOf<NotesRun>()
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
    private val notes by lazy { NoteTaker(folder.root, OneShotStreamRecognizer(stt), now = { at }) }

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
        assertEquals("# Notes 2026-12-05 14:03:22\n\n**00:00** αγόρασε γάλα\n\n_2 s of audio, el-GR_\n", file.readText())
        assertEquals(listOf(file), notes.files.value.map { it.file })
    }

    @Test
    fun commandLanguageIsUsedForTheWholeSession() = run {
        transcripts["en-US"] = listOf("good morning")
        notes.attach(robot)
        notes.start("en-US")
        notes.append(ByteArray(3_200))
        val file = notes.stop()
        assertEquals(listOf("en-US"), heard.map { it.second })
        assertTrue(file.readText().endsWith("**00:00** good morning\n\n_0 s of audio, en-US_\n"))
    }

    @Test
    fun segmentsAreWrittenWhileAudioArrives() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(32_000)
            hear("first part")
            SessionOutcome(SessionEnd.Results, audio.position, 32_000)
        })
        val live = NoteTaker(folder.root, recognizer, now = { at })
        live.attach(robot)
        val file = live.start(null)
        live.append(ByteArray(32_000))
        while (!file.readText().contains("**00:00** first part")) delay(10)
        live.append(ByteArray(64_000))
        live.stop()
        assertEquals(listOf(0L, 3_200L), recognizer.starts)
        assertTrue(file.readText().endsWith("**00:00** first part\n\n_3 s of audio, el-GR_\n"))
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
    fun noAudioIsSavedAsNoSpeech() = run {
        notes.attach(robot)
        val file = notes.start(null)
        notes.stop()
        assertTrue(file.readText().endsWith("_No speech recognized in 0 s of audio_\n"))
    }

    @Test
    fun recognizerFailureIsWrittenAndThrownAfterStopStream() = run {
        val failing = NoteTaker(folder.root, OneShotStreamRecognizer(object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = throw SttException("busy")
        }), now = { at }, config = StreamConfig(maxErrorsInRow = 1, retryDelay = 1.milliseconds))
        failing.attach(robot)
        val file = failing.start(null)
        failing.append(ByteArray(3_200))
        try {
            failing.stop()
            fail("Expected SttException")
        } catch (e: SttException) {
            assertEquals("2 recognizer errors in a row at 00:00, last: busy", e.message)
        }
        assertEquals(listOf(PhoneMessage.StartStream, PhoneMessage.StopStream), sent)
        assertTrue(file.readText().endsWith("_Transcription failed: 2 recognizer errors in a row at 00:00, last: busy_\n"))
    }

    @Test
    fun recognizerTimeoutCountsAsFailure() = run {
        val slow = NoteTaker(folder.root, OneShotStreamRecognizer(object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = awaitCancellation()
        }), now = { at }, slack = 50.milliseconds)
        slow.attach(robot)
        val file = slow.start(null)
        slow.append(ByteArray(320))
        try {
            slow.stop()
            fail("Expected SttException")
        } catch (e: SttException) {
            assertEquals("Notes transcription timed out after 0 s", e.message)
        }
        assertTrue(file.readText().endsWith("_Transcription timed out 0 s after stop_\n"))
    }

    @Test
    fun audioOverTheCapIsDropped() = run {
        val capped = NoteTaker(folder.root, OneShotStreamRecognizer(stt), now = { at }, maxBacklogBytes = 1_000)
        capped.attach(robot)
        val file = capped.start(null)
        capped.append(ByteArray(600))
        capped.append(ByteArray(600))
        capped.append(ByteArray(400))
        capped.stop()
        assertEquals(listOf(1_000), heard.map { it.first })
        assertTrue(file.readText().endsWith("_No speech recognized in 0 s of audio, some audio dropped_\n"))
    }

    @Test
    fun finishedRunReportsDroppedAudio() = run {
        val capped = NoteTaker(folder.root, OneShotStreamRecognizer(stt), now = { at }, maxBacklogBytes = 1_000, onFinished = runs::add)
        capped.attach(robot)
        capped.start("en-US")
        capped.append(ByteArray(600))
        capped.append(ByteArray(640))
        capped.append(ByteArray(400))
        capped.stop()
        val run = runs.single()
        assertEquals("notes-2026-12-05_14-03-22.md", run.file)
        assertEquals("en-US", run.language)
        assertEquals(20L, run.droppedMs)
        assertEquals(31L, run.summary?.audioMs)
        assertEquals(null, run.error)
    }

    @Test
    fun skippedAudioIsWrittenAsNotHeard() = run {
        val recognizer = ScriptedStreamRecognizer({
            readTo(32_000)
            hear("hello")
            readTo(96_000)
            SessionOutcome(SessionEnd.Failed("SERVER (4)"), audio.position, 96_000)
        })
        val live = NoteTaker(folder.root, recognizer, now = { at }, config = StreamConfig(retryDelay = 1.milliseconds), onFinished = runs::add)
        live.attach(robot)
        val file = live.start(null)
        live.append(ByteArray(128_000))
        live.stop()
        assertEquals(listOf(0L, 64_000L), recognizer.starts)
        assertTrue(file.readText().endsWith("**00:00** hello\n\n_4 s of audio, el-GR, 1.0 s not heard_\n"))
        assertEquals(listOf(AudioSpan(1_000, 2_000)), runs.single().summary?.uncovered)
    }

    @Test
    fun failedRunIsReportedWithItsError() = run {
        val failing = NoteTaker(folder.root, OneShotStreamRecognizer(object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = throw SttException("busy")
        }), now = { at }, config = StreamConfig(maxErrorsInRow = 0, retryDelay = 1.milliseconds), onFinished = runs::add)
        failing.attach(robot)
        failing.start(null)
        try {
            failing.stop()
            fail("Expected SttException")
        } catch (_: SttException) {
        }
        assertEquals(null, runs.single().summary)
        assertEquals("1 recognizer errors in a row at 00:00, last: busy", runs.single().error)
    }

    @Test
    fun audioOutsideASessionIsIgnored() = run {
        notes.attach(robot)
        notes.append(ByteArray(3_200))
        notes.start(null)
        notes.stop()
        assertEquals(listOf(0), heard.map { it.first })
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
