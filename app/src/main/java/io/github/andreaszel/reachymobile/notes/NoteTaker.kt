package io.github.andreaszel.reachymobile.notes

import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.SpeechToText
import io.github.andreaszel.reachymobile.stt.SttException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// One notes session at a time: buffers streamed PCM, transcribes it once on stop
class NoteTaker(private val dir: File, private val stt: SpeechToText, private val languages: List<String> = CommandTranscriber.DEFAULT_LANGUAGES, private val now: () -> LocalDateTime = LocalDateTime::now, private val slack: Duration = 10.seconds, private val maxBytes: Int = MAX_SECONDS * Protocol.BYTES_PER_SECOND, private val log: (String) -> Unit = {}) {
    private val mutex = Mutex()
    private val audio = ByteArrayOutputStream()
    private var active: Session? = null
    private val _files = MutableStateFlow(listFiles())

    @Volatile
    private var robot: RobotLink? = null

    val files: StateFlow<List<NoteFile>> = _files.asStateFlow()

    // The robot that start() streams from
    fun attach(link: RobotLink) {
        robot = link
    }

    suspend fun start(language: String?): File = mutex.withLock {
        val link = robot ?: throw IllegalStateException("No robot connected")
        active?.let { interrupted(it) }
        dir.mkdirs()
        val at = now()
        val file = generateSequence(1) { it + 1 }.map { File(dir, "notes-${at.format(FILE_FORMAT)}${if (it == 1) "" else "-$it"}.md") }.first { !it.exists() }
        file.writeText("# Notes ${at.format(TITLE_FORMAT)}\n\n")
        audio.reset()
        val session = Session(file, link, language)
        active = session
        refresh()
        try {
            link.send(PhoneMessage.StartStream)
        } catch (e: Exception) {
            active = null
            throw e
        }
        log("Notes started: ${file.name}, language ${language ?: "auto"}")
        file
    }

    suspend fun append(pcm: ByteArray) {
        mutex.withLock {
            val session = active ?: return
            if (audio.size() + pcm.size <= maxBytes) audio.write(pcm)
            else if (!session.truncated) {
                session.truncated = true
                log("Notes audio over $MAX_SECONDS s, dropping the rest")
            }
        }
    }

    // Sends stop_stream, writes the transcript, then sends idle
    suspend fun stop(): File {
        val (session, pcm) = mutex.withLock {
            val session = active ?: throw IllegalStateException("No notes session running")
            active = null
            session to audio.toByteArray().also { audio.reset() }
        }
        session.robot.send(PhoneMessage.StopStream)
        val seconds = Protocol.durationMs(pcm) / 1000
        val texts = try {
            transcribe(pcm, session.language)
        } catch (e: SttException) {
            write(session.file, "_Transcription failed: ${e.message}_\n")
            throw e
        }
        val body = texts?.let { (text, language) -> "$text\n\n_${seconds} s of audio, $language${if (session.truncated) ", truncated" else ""}_\n" } ?: "_No speech recognized in $seconds s of audio_\n"
        write(session.file, body)
        log("Notes saved: ${session.file.name}, $seconds s audio")
        session.robot.send(PhoneMessage.Idle)
        return session.file
    }

    // First language with speech wins; throws when every language failed
    private suspend fun transcribe(pcm: ByteArray, preferred: String?): Pair<String, String>? {
        if (pcm.isEmpty()) return null
        val timeout = Protocol.durationMs(pcm).milliseconds + slack
        val failures = mutableListOf<String>()
        for (language in listOfNotNull(preferred) + languages.filter { it != preferred }) {
            val texts = try {
                withTimeout(timeout) { stt.transcribe(pcm, language) }
            } catch (_: TimeoutCancellationException) {
                failures.add("$language: timed out after ${timeout.inWholeSeconds} s")
                continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures.add("$language: ${e.message ?: e::class.simpleName}")
                continue
            }
            texts.map(String::trim).firstOrNull(String::isNotEmpty)?.let { return it to language }
        }
        if (failures.isNotEmpty()) throw SttException(failures.joinToString("; "))
        return null
    }

    private fun interrupted(session: Session) {
        log("Notes ${session.file.name} never stopped, closing it")
        write(session.file, "_Interrupted: a new notes session started before this one stopped_\n")
    }

    private fun write(file: File, text: String) {
        file.appendText(text)
        refresh()
    }

    private fun refresh() {
        _files.value = listFiles()
    }

    private fun listFiles(): List<NoteFile> = dir.listFiles { file -> file.isFile && file.name.endsWith(".md") }.orEmpty().sortedByDescending { it.nameWithoutExtension }.map { NoteFile(it, it.lastModified(), it.length()) }

    companion object {
        const val DIR_NAME = "notes"
        const val MAX_SECONDS = 5 * 60
        private val FILE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        private val TITLE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }

    private class Session(val file: File, val robot: RobotLink, val language: String?) {
        var truncated = false
    }
}

data class NoteFile(val file: File, val modifiedMillis: Long, val bytes: Long)
