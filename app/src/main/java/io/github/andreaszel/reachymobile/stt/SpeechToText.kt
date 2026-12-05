package io.github.andreaszel.reachymobile.stt

// 16 kHz mono 16-bit PCM -> alternatives, best first; empty when nothing was heard
interface SpeechToText {
    suspend fun transcribe(pcm: ByteArray, language: String): List<String>
}

class SttException(message: String) : Exception(message)
