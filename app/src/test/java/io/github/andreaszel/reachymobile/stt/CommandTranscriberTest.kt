package io.github.andreaszel.reachymobile.stt

import io.github.andreaszel.reachymobile.router.KeywordRouter
import io.github.andreaszel.reachymobile.router.Route
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class CommandTranscriberTest {
    private val pcm = ByteArray(3_200)
    private val calls = mutableListOf<String>()

    private fun stt(vararg results: Pair<String, List<String>>) = object : SpeechToText {
        override suspend fun transcribe(pcm: ByteArray, language: String): List<String> {
            calls.add(language)
            return results.toMap()[language] ?: emptyList()
        }
    }

    private fun transcriber(stt: SpeechToText) = CommandTranscriber(stt, KeywordRouter(), slack = 200.milliseconds)

    @Test
    fun greekCommandStopsAtGreek() = runBlocking {
        val result = transcriber(stt("el-GR" to listOf("πρότεινέ μου ένα τραγούδι"))).transcribe(pcm)
        assertEquals(Transcription.Text("πρότεινέ μου ένα τραγούδι", "el-GR", Route.PLAY_MUSIC), result)
        assertEquals(listOf("el-GR"), calls)
    }

    @Test
    fun englishCommandFallsThroughGreek() = runBlocking {
        val result = transcriber(stt("el-GR" to listOf("τέικ νόουτς"), "en-US" to listOf("take notes"))).transcribe(pcm)
        assertEquals(Transcription.Text("take notes", "en-US", Route.START_NOTES), result)
        assertEquals(listOf("el-GR", "en-US"), calls)
    }

    @Test
    fun laterAlternativeThatRoutesWins() = runBlocking {
        val result = transcriber(stt("el-GR" to listOf("κράτα σημεία", "κράτα σημειώσεις"))).transcribe(pcm)
        assertEquals(Transcription.Text("κράτα σημειώσεις", "el-GR", Route.START_NOTES), result)
    }

    @Test
    fun unroutedTextKeepsFirstLanguageTranscript() = runBlocking {
        val result = transcriber(stt("el-GR" to listOf("τι ώρα είναι"), "en-US" to listOf("tea or a eat any"))).transcribe(pcm)
        assertEquals(Transcription.Text("τι ώρα είναι", "el-GR", Route.UNKNOWN), result)
    }

    @Test
    fun nothingRecognizedFails() = runBlocking {
        val result = transcriber(stt("el-GR" to listOf("  "))).transcribe(pcm)
        assertEquals(Transcription.Failed("el-GR: no speech recognized; en-US: no speech recognized"), result)
    }

    @Test
    fun emptyAudioFailsWithoutRecognizing() = runBlocking {
        assertEquals(Transcription.Failed("Empty command audio"), transcriber(stt()).transcribe(ByteArray(0)))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun timeoutAndErrorsAreReported() = runBlocking {
        val stt = object : SpeechToText {
            override suspend fun transcribe(pcm: ByteArray, language: String): List<String> = if (language == "el-GR") awaitCancellation() else throw SttException("Speech recognizer error NETWORK (2)")
        }
        val result = transcriber(stt).transcribe(pcm)
        assertEquals(Transcription.Failed("el-GR: timed out after 0 s; en-US: Speech recognizer error NETWORK (2)"), result)
    }
}
