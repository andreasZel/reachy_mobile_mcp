package io.github.andreaszel.reachymobile.server.protocol

import kotlinx.serialization.json.Json

object Protocol {
    const val SAMPLE_RATE = 16_000
    const val BYTES_PER_SECOND = SAMPLE_RATE * 2

    private val json = Json {
        classDiscriminator = "type"
        ignoreUnknownKeys = true
    }

    fun decode(text: String): RobotMessage = json.decodeFromString(RobotMessage.serializer(), text)

    fun encode(message: PhoneMessage): String = json.encodeToString(PhoneMessage.serializer(), message)

    fun durationMs(pcm: ByteArray): Long = pcm.size * 1000L / BYTES_PER_SECOND
}
