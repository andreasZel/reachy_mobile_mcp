package io.github.andreaszel.reachymobile.stt

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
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
import kotlin.coroutines.resumeWithException

// SpeechRecognizer fed from a pipe (EXTRA_AUDIO_SOURCE); runs on the main thread
class PcmRecognizer(private val context: Context, private val onDevice: Boolean = true, private val realTime: Boolean = true, private val log: (String) -> Unit = {}) : SpeechToText {
    override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val recognizer = create()
            val (read, write) = ParcelFileDescriptor.createPipe()
            val done = AtomicBoolean(false)
            var partial: String? = null
            val writer = thread(name = "stt-command-writer") { writeAudio(write, pcm) }
            val finish = {
                done.compareAndSet(false, true).also { first ->
                    if (first) {
                        writer.interrupt()
                        recognizer.destroy()
                        read.close()
                    }
                }
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    RecognizedText.firstNonBlank(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))?.let { partial = it }
                }

                override fun onResults(results: Bundle?) {
                    if (finish()) cont.resume(RecognizedText.choose(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty(), partial))
                }

                override fun onError(error: Int) {
                    if (!finish()) return
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) cont.resume(RecognizedText.choose(emptyList(), partial))
                    else cont.resumeWithException(SttException("Speech recognizer error ${recognizerErrorName(error)}"))
                }
            })
            cont.invokeOnCancellation { context.mainExecutor.execute { finish() } }
            recognizer.startListening(intent(language, read))
        }
    }

    private fun create(): SpeechRecognizer = create(context, onDevice, log)

    private fun intent(language: String, source: ParcelFileDescriptor): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Protocol.SAMPLE_RATE)
    }

    // Trailing silence lets the recognizer's endpointer close the utterance
    private fun writeAudio(write: ParcelFileDescriptor, pcm: ByteArray) {
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                var written = 0
                while (written < pcm.size) {
                    val size = minOf(CHUNK_BYTES, pcm.size - written)
                    out.write(pcm, written, size)
                    written += size
                    if (realTime) Thread.sleep(CHUNK_MS)
                }
                val silence = ByteArray(CHUNK_BYTES)
                repeat(SILENCE_CHUNKS) {
                    out.write(silence)
                    if (realTime) Thread.sleep(CHUNK_MS)
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: IOException) {
        }
    }

    companion object {
        fun create(context: Context, onDevice: Boolean, log: (String) -> Unit): SpeechRecognizer = when {
            onDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context).also { if (onDevice) log("On-device recognizer unavailable, using the default one") }
            else -> throw SttException("No speech recognizer on this phone")
        }

        private const val MAX_RESULTS = 3
        private const val CHUNK_MS = 100L
        private const val CHUNK_BYTES = (Protocol.BYTES_PER_SECOND * CHUNK_MS / 1000).toInt()
        private const val SILENCE_CHUNKS = 15
    }
}
