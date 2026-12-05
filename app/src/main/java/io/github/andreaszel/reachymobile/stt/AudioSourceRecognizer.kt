package io.github.andreaszel.reachymobile.stt

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlin.concurrent.thread

class AudioSourceRecognizer(private val context: Context, private val onLog: (String) -> Unit) {
    private var recognizer: SpeechRecognizer? = null
    private var readEnd: ParcelFileDescriptor? = null
    private var writer: Thread? = null
    @Volatile private var cancelled = false
    private var startedAt = 0L

    fun availability() {
        log("isRecognitionAvailable=${SpeechRecognizer.isRecognitionAvailable(context)} isOnDeviceRecognitionAvailable=${SpeechRecognizer.isOnDeviceRecognitionAvailable(context)}")
    }

    fun checkSupport(config: SpikeConfig) {
        release()
        val created = create(config) ?: return
        recognizer = created
        created.checkRecognitionSupport(intent(config, null, null), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                log("support ${config.language}: installed=${support.installedOnDeviceLanguages} pending=${support.pendingOnDeviceLanguages} supported=${support.supportedOnDeviceLanguages} online=${support.onlineLanguages}")
            }

            override fun onError(error: Int) {
                log("support error ${errorName(error)}")
            }
        })
    }

    fun downloadModel(config: SpikeConfig) {
        release()
        val created = create(config) ?: return
        recognizer = created
        created.triggerModelDownload(intent(config, null, null))
        log("model download requested for ${config.language}")
    }

    fun transcribe(wav: WavAudio, config: SpikeConfig) {
        release()
        val created = create(config) ?: return
        val (read, write) = ParcelFileDescriptor.createPipe()
        recognizer = created
        readEnd = read
        cancelled = false
        startedAt = SystemClock.elapsedRealtime()
        log("start: $config, audio $wav")
        created.setRecognitionListener(listener())
        created.startListening(intent(config, read, wav))
        writer = thread(name = "stt-audio-writer") { writeAudio(write, wav, config) }
    }

    fun release() {
        cancelled = true
        writer?.interrupt()
        writer = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        readEnd?.close()
        readEnd = null
    }

    private fun writeAudio(write: ParcelFileDescriptor, wav: WavAudio, config: SpikeConfig) {
        val chunk = wav.bytesPerSecond / 10 / wav.frameSize * wav.frameSize
        var written = 0
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                while (written < wav.pcm.size && !cancelled) {
                    val size = minOf(chunk, wav.pcm.size - written)
                    out.write(wav.pcm, written, size)
                    written += size
                    if (config.realTime) Thread.sleep(100)
                }
                val silence = ByteArray(chunk)
                repeat(if (config.trailingSilence) 15 else 0) {
                    if (!cancelled) out.write(silence)
                    if (config.realTime && !cancelled) Thread.sleep(100)
                }
            }
            log("audio closed: $written bytes")
        } catch (e: Exception) {
            log("writer stopped after $written bytes: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
        }
    }

    private fun listener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = log("ready")
        override fun onBeginningOfSpeech() = log("speech begins")
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() = log("speech ends")
        override fun onEvent(eventType: Int, params: Bundle?) = log("event $eventType")

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { log("partial: $it") }
        }

        override fun onResults(results: Bundle?) {
            log("RESULT ${describe(results)}")
            finish()
        }

        override fun onSegmentResults(segmentResults: Bundle) = log("SEGMENT ${describe(segmentResults)}")

        override fun onEndOfSegmentedSession() {
            log("segmented session ended")
            finish()
        }

        override fun onError(error: Int) {
            log("ERROR ${errorName(error)}")
            finish()
        }
    }

    private fun finish() {
        log("done in ${SystemClock.elapsedRealtime() - startedAt} ms")
        release()
    }

    private fun create(config: SpikeConfig): SpeechRecognizer? = runCatching {
        if (config.onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
    }.onFailure { log("create failed: ${it.javaClass.simpleName} ${it.message.orEmpty()}") }.getOrNull()

    private fun intent(config: SpikeConfig, source: ParcelFileDescriptor?, wav: WavAudio?): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.language)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        if (config.preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        if (source != null) putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
        if (source != null && config.segmented) putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        if (wav != null && config.formatExtras) {
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, wav.encoding)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, wav.channels)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, wav.sampleRate)
        }
    }

    private fun describe(bundle: Bundle?): String {
        val texts = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val scores = bundle?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
        return texts.mapIndexed { i, text -> "\"$text\"" + (scores?.getOrNull(i)?.let { " ($it)" } ?: "") }.joinToString(" | ").ifEmpty { "(empty)" }
    }

    private fun errorName(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "NETWORK_TIMEOUT"
        SpeechRecognizer.ERROR_NETWORK -> "NETWORK"
        SpeechRecognizer.ERROR_AUDIO -> "AUDIO"
        SpeechRecognizer.ERROR_SERVER -> "SERVER"
        SpeechRecognizer.ERROR_CLIENT -> "CLIENT"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "SPEECH_TIMEOUT"
        SpeechRecognizer.ERROR_NO_MATCH -> "NO_MATCH"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "RECOGNIZER_BUSY"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "INSUFFICIENT_PERMISSIONS"
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "TOO_MANY_REQUESTS"
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "SERVER_DISCONNECTED"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "LANGUAGE_NOT_SUPPORTED"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "LANGUAGE_UNAVAILABLE"
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "CANNOT_CHECK_SUPPORT"
        else -> "ERROR_$error"
    } + " ($error)"

    private fun log(message: String) {
        Log.i(TAG, message)
        context.mainExecutor.execute { onLog(message) }
    }

    companion object {
        const val TAG = "SttSpike"
    }
}
