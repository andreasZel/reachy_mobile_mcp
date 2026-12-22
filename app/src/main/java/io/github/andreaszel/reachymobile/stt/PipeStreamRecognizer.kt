package io.github.andreaszel.reachymobile.stt

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionPart
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.coroutines.resume

// SpeechRecognizer fed from a live PcmCursor through an EXTRA_AUDIO_SOURCE pipe; main thread only
class PipeStreamRecognizer(private val context: Context, private val onDevice: Boolean = true, private val catchUpSpeed: Int = 2, private val log: (String) -> Unit = {}) : StreamRecognizer {
    override suspend fun session(audio: PcmCursor, language: String, segmented: Boolean, onSegment: (HeardSegment) -> Unit): SessionOutcome = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val recognizer = try {
                PcmRecognizer.create(context, onDevice, log)
            } catch (e: Exception) {
                cont.resume(SessionOutcome(SessionEnd.Failed(e.message ?: e::class.simpleName.orEmpty()), audio.position))
                return@suspendCancellableCoroutine
            }
            val (read, write) = ParcelFileDescriptor.createPipe()
            val done = AtomicBoolean(false)
            var endOfSpeech: Long? = null
            var partial: String? = null
            val writer = thread(name = "stt-stream-writer") { writeAudio(write, audio) }
            val teardown = {
                done.compareAndSet(false, true).also { first ->
                    if (first) {
                        writer.interrupt()
                        recognizer.destroy()
                        runCatching { read.close() }
                    }
                }
            }
            val finish = { end: SessionEnd ->
                val at = audio.position
                if (teardown()) cont.resume(SessionOutcome(end, at, endOfSpeech))
            }
            val segment = { bundle: Bundle? ->
                val heard = RecognizedText.choose(listOfNotNull(RecognizedText.firstNonBlank(bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))), partial).firstOrNull()
                partial = null
                heard?.let { onSegment(HeardSegment(it, audio.position, bundle?.let(::firstWordMs))) }
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    RecognizedText.firstNonBlank(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))?.let { partial = it }
                }

                override fun onEndOfSpeech() {
                    endOfSpeech = audio.position
                }

                override fun onSegmentResults(segmentResults: Bundle) {
                    if (!done.get()) segment(segmentResults)
                }

                override fun onEndOfSegmentedSession() {
                    finish(SessionEnd.SegmentedEnd)
                }

                override fun onResults(results: Bundle?) {
                    if (done.get()) return
                    segment(results)
                    finish(SessionEnd.Results)
                }

                override fun onError(error: Int) {
                    val name = recognizerErrorName(error)
                    if (!done.get() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) segment(null)
                    finish(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) SessionEnd.Quiet(name) else SessionEnd.Failed(name))
                }
            })
            cont.invokeOnCancellation { context.mainExecutor.execute { teardown() } }
            recognizer.startListening(intent(language, read, segmented))
        }
    }

    private fun intent(language: String, source: ParcelFileDescriptor, segmented: Boolean): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Protocol.SAMPLE_RATE)
        if (segmented) putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true)
    }

    // Backlog at catchUpSpeed x real time (0 = as fast as possible), live audio as it arrives
    private fun writeAudio(write: ParcelFileDescriptor, audio: PcmCursor) {
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                while (!Thread.currentThread().isInterrupted) {
                    val chunk = audio.read(CHUNK_BYTES, WAIT_MS) ?: break
                    if (chunk.isEmpty()) continue
                    out.write(chunk)
                    if (catchUpSpeed > 0 && audio.backlog > 0) Thread.sleep(CHUNK_MS / catchUpSpeed)
                }
                val silence = ByteArray(CHUNK_BYTES)
                repeat(SILENCE_CHUNKS) {
                    out.write(silence)
                    Thread.sleep(CHUNK_MS)
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: IOException) {
        }
    }

    private fun firstWordMs(bundle: Bundle): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val parts = bundle.getParcelableArrayList(SpeechRecognizer.RECOGNITION_PARTS, RecognitionPart::class.java).orEmpty()
        return parts.firstOrNull()?.timestampMillis?.takeIf { parts.any { it.timestampMillis > 0 } }
    }

    companion object {
        private const val CHUNK_MS = 100L
        private const val CHUNK_BYTES = (Protocol.BYTES_PER_SECOND * CHUNK_MS / 1000).toInt()
        private const val WAIT_MS = 20L
        private const val SILENCE_CHUNKS = 15
    }
}
