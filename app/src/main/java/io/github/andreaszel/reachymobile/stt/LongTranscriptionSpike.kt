package io.github.andreaszel.reachymobile.stt

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionPart
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

// Streams a WAV in real time like the robot and keeps a recognizer on it
class LongTranscriptionSpike(private val context: Context, private val onLog: (String) -> Unit, private val onReport: (LongSpikeReport, File?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var wav: WavAudio? = null
    private var reference: String? = null
    private var config = LongSpikeConfig()
    private var chunk = 0
    @Volatile private var produced = 0
    @Volatile private var running = false
    private var producer: Thread? = null
    private var live: Live? = null
    private val sessions = mutableListOf<SpikeSession>()
    private var startedAt = 0L
    private var lastEndAt = 0L
    private var errorsInRow = 0

    val isRunning: Boolean get() = running

    fun status(): String {
        val audio = wav ?: return "idle"
        val current = live?.let { "session ${it.session.index} at ${LongSpikeReport.clock(ms(it.written))}" } ?: "between sessions"
        return "stream ${LongSpikeReport.clock(ms(produced))} / ${LongSpikeReport.clock(audio.durationMs)}, $current"
    }

    fun start(audio: WavAudio, referenceText: String?, spikeConfig: LongSpikeConfig) {
        stop(report = false)
        wav = audio
        reference = referenceText
        config = spikeConfig
        chunk = audio.bytesPerSecond / 10 / audio.frameSize * audio.frameSize
        produced = 0
        sessions.clear()
        errorsInRow = 0
        running = true
        startedAt = SystemClock.elapsedRealtime()
        lastEndAt = startedAt
        log("start: $config, audio $audio")
        producer = thread(name = "spike-stream") { produce(audio) }
        startSession(0)
    }

    fun stop(report: Boolean = true) {
        val wasRunning = running
        running = false
        producer?.interrupt()
        producer = null
        live?.let { teardown(it) }
        live = null
        if (report && wasRunning) finish(stopped = true)
    }

    // Robot side: PCM becomes available at real-time pace
    private fun produce(audio: WavAudio) {
        val begin = SystemClock.elapsedRealtime()
        try {
            while (running && produced < audio.pcm.size) {
                val due = (SystemClock.elapsedRealtime() - begin) * audio.bytesPerSecond / 1000
                produced = minOf(audio.pcm.size.toLong(), due / chunk * chunk).toInt()
                Thread.sleep(PRODUCER_TICK_MS)
            }
            produced = audio.pcm.size
        } catch (_: InterruptedException) {
        }
    }

    private fun startSession(startByte: Int) {
        val audio = wav ?: return
        val recognizer = runCatching { if (config.onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context) }.getOrElse {
            log("create failed: ${it.javaClass.simpleName} ${it.message.orEmpty()}")
            stop()
            return
        }
        val (read, write) = ParcelFileDescriptor.createPipe()
        val session = SpikeSession(sessions.size + 1, ms(startByte))
        sessions.add(session)
        val current = Live(session, recognizer, read, startByte)
        live = current
        recognizer.setRecognitionListener(listener(current))
        recognizer.startListening(intent(audio, read))
        current.writer = thread(name = "spike-writer-${session.index}") { writeSession(current, write, audio) }
        log("session ${session.index} from ${LongSpikeReport.clock(session.startMs)}")
    }

    private fun writeSession(current: Live, write: ParcelFileDescriptor, audio: WavAudio) {
        val pause = if (config.catchUp.speed == 0) 0L else CHUNK_MS / config.catchUp.speed
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                while (running && current.active) {
                    val backlog = produced - current.written
                    when {
                        backlog > 0 -> {
                            val size = minOf(chunk, backlog)
                            out.write(audio.pcm, current.written, size)
                            current.written += size
                            if (backlog > size && pause > 0) Thread.sleep(pause)
                        }
                        produced >= audio.pcm.size -> {
                            val silence = ByteArray(chunk)
                            repeat(TRAILING_SILENCE_CHUNKS) {
                                out.write(silence)
                                Thread.sleep(CHUNK_MS)
                            }
                            current.closedAtEnd = true
                            return
                        }
                        else -> Thread.sleep(WRITER_IDLE_MS)
                    }
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: IOException) {
        }
    }

    private fun listener(current: Live) = object : RecognitionListener {
        val session = current.session

        override fun onReadyForSpeech(params: Bundle?) {
            session.readyLatencyMs = SystemClock.elapsedRealtime() - lastEndAt
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onEndOfSpeech() {
            session.endOfSpeechMs = ms(current.written)
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            addResult(current, segmentResults, "segment")
        }

        override fun onEndOfSegmentedSession() {
            session.segmentedEnd = true
            endSession(current, null)
        }

        override fun onResults(results: Bundle?) {
            if (config.mode == LongSpikeMode.SEGMENTED) log("onResults in segmented mode: the recognizer may not support segmented sessions")
            addResult(current, results, "result")
            endSession(current, null)
        }

        override fun onError(error: Int) {
            endSession(current, error)
        }
    }

    private fun addResult(current: Live, bundle: Bundle?, kind: String) {
        val text = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
        val wordMs = firstWordMs(bundle)
        val timed = TimedText(if (wordMs != null) current.session.startMs + wordMs else ms(current.written), text, wordMs != null)
        current.session.results.add(timed)
        log("$kind ${current.session.index} [${LongSpikeReport.clock(timed.streamMs)}${if (timed.wordTimed) "" else "~"}] $text")
    }

    private fun firstWordMs(bundle: Bundle): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val parts = bundle.getParcelableArrayList(SpeechRecognizer.RECOGNITION_PARTS, RecognitionPart::class.java).orEmpty()
        return parts.firstOrNull()?.timestampMillis?.takeIf { parts.any { p -> p.timestampMillis > 0 } }
    }

    private fun endSession(current: Live, error: Int?) {
        if (live !== current) return
        val audio = wav ?: return
        val session = current.session
        teardown(current)
        live = null
        lastEndAt = SystemClock.elapsedRealtime()
        session.endMs = ms(current.written)
        session.closedAtEnd = current.closedAtEnd
        val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (error != null) session.error = recognizerErrorName(error)
        log("session ${session.index} ended at ${LongSpikeReport.clock(session.endMs)}, end of speech ${session.endOfSpeechMs?.let(LongSpikeReport::clock) ?: "-"}${session.error?.let { ", $it" } ?: ""}")
        if (!running) return
        if (config.mode == LongSpikeMode.SEGMENTED) {
            finish(stopped = false)
            return
        }
        errorsInRow = if (error == null || quiet) 0 else errorsInRow + 1
        if (errorsInRow > MAX_ERRORS_IN_ROW) {
            log("too many recognizer errors in a row, stopping")
            stop()
            return
        }
        val coveredEnd = bytes(session.coveredEndMs, audio)
        val next = when (config.mode) {
            LongSpikeMode.RESTART_LIVE -> produced
            else -> minOf(maxOf((coveredEnd - bytes(config.overlapMs.toLong(), audio)).takeIf { it > current.startByte } ?: coveredEnd, current.startByte + chunk), audio.pcm.size)
        }
        if (session.closedAtEnd && next >= audio.pcm.size - chunk) finish(stopped = false)
        else if (errorsInRow > 0) main.postDelayed({ if (running && live == null) startSession(next) }, ERROR_RETRY_MS)
        else startSession(next)
    }

    private fun finish(stopped: Boolean) {
        val audio = wav ?: return
        running = false
        producer?.interrupt()
        producer = null
        val report = LongSpikeReport(config, audio.toString(), audio.durationMs, SystemClock.elapsedRealtime() - startedAt, stopped, sessions.toList(), reference)
        val file = runCatching { save(report) }.onFailure { log("report not saved: ${it.message}") }.getOrNull()
        log("done: ${report.summary()}")
        file?.let { log("report: ${it.path}") }
        main.post { onReport(report, file) }
    }

    private fun save(report: LongSpikeReport): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, DIR_NAME).apply { mkdirs() }
        val name = "long-${config.mode.name.lowercase(Locale.ROOT)}-${SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date())}.md"
        return File(dir, name).apply { writeText(report.toMarkdown()) }
    }

    private fun teardown(current: Live) {
        current.active = false
        current.writer?.interrupt()
        current.recognizer.cancel()
        current.recognizer.destroy()
        runCatching { current.read.close() }
    }

    private fun intent(audio: WavAudio, source: ParcelFileDescriptor): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.language)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, audio.encoding)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, audio.channels)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, audio.sampleRate)
        if (config.mode == LongSpikeMode.SEGMENTED) putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        if (config.wordTiming && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true)
    }

    private fun ms(byteCount: Int): Long = wav?.let { byteCount * 1000L / it.bytesPerSecond } ?: 0L

    private fun bytes(ms: Long, audio: WavAudio): Int = (ms * audio.bytesPerSecond / 1000 / audio.frameSize * audio.frameSize).toInt().coerceIn(0, audio.pcm.size)

    private fun log(message: String) {
        Log.i(TAG, message)
        main.post { onLog(message) }
    }

    private class Live(val session: SpikeSession, val recognizer: SpeechRecognizer, val read: ParcelFileDescriptor, val startByte: Int) {
        @Volatile var written = startByte
        @Volatile var active = true
        @Volatile var closedAtEnd = false
        var writer: Thread? = null
    }

    companion object {
        const val TAG = "LongSttSpike"
        const val DIR_NAME = "spike"
        private const val CHUNK_MS = 100L
        private const val PRODUCER_TICK_MS = 20L
        private const val WRITER_IDLE_MS = 10L
        private const val TRAILING_SILENCE_CHUNKS = 15
        private const val MAX_ERRORS_IN_ROW = 5
        private const val ERROR_RETRY_MS = 250L
    }
}
