package io.github.andreaszel.reachymobile.stt

import io.github.andreaszel.reachymobile.router.Route
import io.github.andreaszel.reachymobile.router.Router
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// Tries each language in order, keeps the first transcript the router understands
class CommandTranscriber(private val stt: SpeechToText, private val router: Router, private val languages: List<String> = DEFAULT_LANGUAGES, private val slack: Duration = 10.seconds) {
    suspend fun transcribe(pcm: ByteArray): Transcription {
        if (pcm.isEmpty()) return Transcription.Failed("Empty command audio")
        val timeout = Protocol.durationMs(pcm).milliseconds + slack
        val failures = mutableListOf<String>()
        var unrouted: Transcription.Text? = null
        for (language in languages) {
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
            val candidates = texts.map(String::trim).filter(String::isNotEmpty)
            if (candidates.isEmpty()) failures.add("$language: no speech recognized")
            for (text in candidates) {
                val route = router.route(text)
                if (route != Route.UNKNOWN) return Transcription.Text(text, language, route)
            }
            if (unrouted == null) unrouted = candidates.firstOrNull()?.let { Transcription.Text(it, language, Route.UNKNOWN) }
        }
        return unrouted ?: Transcription.Failed(failures.joinToString("; ").ifEmpty { "No languages configured" })
    }

    companion object {
        val DEFAULT_LANGUAGES = listOf("el-GR", "en-US")
    }
}

sealed interface Transcription {
    data class Text(val text: String, val language: String, val route: Route) : Transcription
    data class Failed(val reason: String) : Transcription
}
