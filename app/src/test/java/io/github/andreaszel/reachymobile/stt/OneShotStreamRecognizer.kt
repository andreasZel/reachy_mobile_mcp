package io.github.andreaszel.reachymobile.stt

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.ByteArrayOutputStream

// Reads the stream to its end, then answers once through a SpeechToText
class OneShotStreamRecognizer(private val stt: SpeechToText) : StreamRecognizer {
    override suspend fun session(audio: PcmCursor, language: String, segmented: Boolean, onSegment: (HeardSegment) -> Unit): SessionOutcome {
        val pcm = ByteArrayOutputStream()
        while (true) pcm.write(runInterruptible(Dispatchers.IO) { audio.read(4_096, 20) } ?: break)
        val texts = try {
            stt.transcribe(pcm.toByteArray(), language)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return SessionOutcome(SessionEnd.Failed(e.message.orEmpty()), audio.position)
        }
        val text = texts.map(String::trim).firstOrNull(String::isNotEmpty) ?: return SessionOutcome(SessionEnd.Quiet("NO_MATCH"), audio.position)
        onSegment(HeardSegment(text, audio.position))
        return SessionOutcome(SessionEnd.Results, audio.position)
    }
}
