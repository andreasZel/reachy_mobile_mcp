package io.github.andreaszel.reachymobile.dataset

import android.content.Context
import android.util.Log
import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.server.IdleFrameSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Labeled face photos: <dir>/<session>/<mood>/*.jpg plus captures.csv
class DatasetStore(private val dir: File, private val now: () -> LocalDateTime = LocalDateTime::now, private val timeout: Duration = 20.seconds, private val log: (String) -> Unit = {}) {
    private val mutex = Mutex()
    private val _sessions = MutableStateFlow(scan())

    val sessions: StateFlow<List<SessionCounts>> = _sessions.asStateFlow()

    suspend fun capture(robot: IdleFrameSource, session: String, mood: Mood, count: Int): CaptureResult {
        require(count in COUNT_RANGE) { "Frame count must be ${COUNT_RANGE.first}–${COUNT_RANGE.last}" }
        val id = sessionId(session)
        val frames = robot.captureWhileIdle(count, timeout)
        val jpegs = frames.filter(::isJpeg)
        if (jpegs.size < frames.size) log("Dropped ${frames.size - jpegs.size} frames that are not JPEG")
        if (jpegs.isEmpty()) throw IllegalStateException("Robot sent no JPEG frames (${frames.size} frames)")
        val saved = mutex.withLock { save(id, mood, jpegs) }
        log("Saved ${saved.size} ${mood.wireName} frames to session $id")
        return CaptureResult(saved, frames.size - jpegs.size)
    }

    private fun save(session: String, mood: Mood, jpegs: List<ByteArray>): List<File> {
        val at = now()
        val folder = File(dir, "$session/${mood.wireName}").apply { mkdirs() }
        val prefix = "${session}_${mood.wireName}_${at.format(FILE_FORMAT)}"
        val first = generateSequence(1) { it + 1 }.first { attempt -> jpegs.indices.none { File(folder, name(prefix, attempt, it)).exists() } }
        val files = jpegs.mapIndexed { i, bytes -> File(folder, name(prefix, first, i)).apply { writeBytes(bytes) } }
        val index = File(dir, INDEX_NAME)
        if (!index.exists()) index.writeText("file,session,label,captured_at\n")
        index.appendText(files.joinToString("") { "${it.relativeTo(dir).invariantSeparatorsPath},$session,${mood.wireName},${at.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)}\n" })
        _sessions.value = scan()
        return files
    }

    private fun name(prefix: String, attempt: Int, index: Int): String = "$prefix${if (attempt == 1) "" else "-$attempt"}_${"%02d".format(index + 1)}.jpg"

    private fun scan(): List<SessionCounts> = dir.listFiles(File::isDirectory).orEmpty().sortedByDescending { it.name }.map { session -> SessionCounts(session.name, Mood.entries.associateWith { mood -> File(session, mood.wireName).listFiles { file -> file.name.endsWith(".jpg") }?.size ?: 0 }) }

    companion object {
        const val DIR_NAME = "dataset"
        const val INDEX_NAME = "captures.csv"
        val COUNT_RANGE = 1..30
        private val FILE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private const val TAG = "Dataset"

        @Volatile
        private var instance: DatasetStore? = null

        fun get(context: Context): DatasetStore = instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } }

        // Date plus a lighting/place tag, e.g. 2026-12-05_window-light
        fun defaultSession(tag: String, date: LocalDate = LocalDate.now()): String = sessionId("${date}_$tag")

        fun sessionId(raw: String): String {
            val id = raw.trim().lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-', '_')
            require(id.isNotEmpty()) { "Session id is empty" }
            return id
        }

        fun isJpeg(bytes: ByteArray): Boolean = bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

        private fun create(context: Context): DatasetStore {
            val root = context.getExternalFilesDir(null) ?: context.filesDir
            return DatasetStore(File(root, DIR_NAME), log = { Log.i(TAG, it) })
        }
    }
}

data class SessionCounts(val session: String, val counts: Map<Mood, Int>)

data class CaptureResult(val files: List<File>, val dropped: Int)
