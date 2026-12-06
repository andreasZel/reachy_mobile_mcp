package io.github.andreaszel.reachymobile.notes

import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.PcmStream
import io.github.andreaszel.reachymobile.stt.StreamConfig
import io.github.andreaszel.reachymobile.stt.StreamRecognizer
import io.github.andreaszel.reachymobile.stt.StreamSummary
import io.github.andreaszel.reachymobile.stt.StreamTranscriber
import io.github.andreaszel.reachymobile.stt.SttException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// One notes session at a time: transcribes the stream while it arrives, segment by segment
class NoteTaker(private val dir: File, private val recognizer: StreamRecognizer, private val languages: List<String> = CommandTranscriber.DEFAULT_LANGUAGES, private val now: () -> LocalDateTime = LocalDateTime::now, private val slack: Duration = 30.seconds, private val maxBacklogBytes: Int = MAX_BACKLOG_SECONDS * Protocol.BYTES_PER_SECOND, private val config: StreamConfig = StreamConfig(), private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default), private val log: (String) -> Unit = {}) {
    private val mutex = Mutex()
    private val fileLock = Any()
    private val _files = MutableStateFlow(listFiles())

    @Volatile
    private var active: Session? = null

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
        refresh()
        val spoken = language ?: languages.first()
        val stream = PcmStream(maxBacklogBytes)
        link.send(PhoneMessage.StartStream)
        val job = scope.async { transcribe(file, stream, spoken) }
        active = Session(file, link, spoken, stream, job)
        log("Notes started: ${file.name}, language $spoken")
        file
    }

    fun append(pcm: ByteArray) {
        val session = active ?: return
        if (!session.stream.append(pcm) && !session.dropped) {
            session.dropped = true
            log("Notes backlog over $MAX_BACKLOG_SECONDS s, dropping audio until the recognizer catches up")
        }
    }

    // Sends stop_stream, waits for the rest of the audio, writes the summary, then sends idle
    suspend fun stop(): File {
        val session = mutex.withLock {
            val session = active ?: throw IllegalStateException("No notes session running")
            active = null
            session
        }
        session.robot.send(PhoneMessage.StopStream)
        session.stream.close()
        val left = StreamTranscriber.ms(session.stream.end - session.stream.start).milliseconds + slack
        val summary = try {
            withTimeout(left) { session.job.await() }
        } catch (_: TimeoutCancellationException) {
            session.job.cancel()
            write(session.file, "_Transcription timed out ${left.inWholeSeconds} s after stop_\n")
            throw SttException("Notes transcription timed out after ${left.inWholeSeconds} s")
        }
        val seconds = summary.audioMs / 1000
        val dropped = if (session.dropped) ", some audio dropped" else ""
        write(session.file, if (summary.segments == 0) "_No speech recognized in $seconds s of audio${dropped}_\n" else "_${seconds} s of audio, ${session.language}${dropped}_\n")
        log("Notes saved: ${session.file.name}, $seconds s audio, ${summary.segments} segments, ${summary.sessions} sessions, ${summary.errors} errors${if (summary.segmentedFellBack) ", segmented unsupported" else ""}")
        session.robot.send(PhoneMessage.Idle)
        return session.file
    }

    // A failure is written at once; stop() rethrows it
    private suspend fun transcribe(file: File, stream: PcmStream, language: String): StreamSummary = try {
        StreamTranscriber(recognizer, config, log).run(stream, language) { segment -> write(file, "**${StreamTranscriber.clock(segment.streamMs)}** ${segment.text}\n\n") }
    } catch (e: SttException) {
        log("Notes transcription failed: ${e.message}")
        write(file, "_Transcription failed: ${e.message}_\n")
        throw e
    }

    private fun interrupted(session: Session) {
        log("Notes ${session.file.name} never stopped, closing it")
        session.job.cancel(CancellationException("Interrupted"))
        write(session.file, "_Interrupted: a new notes session started before this one stopped_\n")
    }

    private fun write(file: File, text: String) {
        synchronized(fileLock) { file.appendText(text) }
        refresh()
    }

    private fun refresh() {
        _files.value = listFiles()
    }

    private fun listFiles(): List<NoteFile> = dir.listFiles { file -> file.isFile && file.name.endsWith(".md") }.orEmpty().sortedByDescending { it.nameWithoutExtension }.map { NoteFile(it, it.lastModified(), it.length()) }

    companion object {
        const val DIR_NAME = "notes"
        const val MAX_BACKLOG_SECONDS = 5 * 60
        private val FILE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        private val TITLE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }

    private class Session(val file: File, val robot: RobotLink, val language: String, val stream: PcmStream, val job: Deferred<StreamSummary>) {
        @Volatile
        var dropped = false
    }
}

data class NoteFile(val file: File, val modifiedMillis: Long, val bytes: Long)
