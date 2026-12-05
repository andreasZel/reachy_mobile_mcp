package io.github.andreaszel.reachymobile.stt

import android.media.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavAudio(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val encoding: Int, val pcm: ByteArray) {
    val frameSize: Int get() = channels * bitsPerSample / 8
    val bytesPerSecond: Int get() = sampleRate * frameSize
    val durationMs: Long get() = pcm.size * 1000L / bytesPerSecond

    override fun toString(): String = "$sampleRate Hz, $channels ch, $bitsPerSample bit, ${durationMs} ms"

    companion object {
        private const val FORMAT_PCM = 1
        private const val FORMAT_FLOAT = 3
        private const val FORMAT_EXTENSIBLE = 0xFFFE

        fun parse(bytes: ByteArray): WavAudio {
            require(bytes.size >= 12 && ascii(bytes, 0) == "RIFF" && ascii(bytes, 8) == "WAVE") { "Not a RIFF/WAVE file" }
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var formatTag = -1
            var channels = 0
            var sampleRate = 0
            var bits = 0
            var data: ByteArray? = null
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = ascii(bytes, pos)
                val body = pos + 8
                val declared = buffer.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                val size = minOf(declared, (bytes.size - body).toLong()).toInt()
                when (id) {
                    "fmt " -> {
                        formatTag = buffer.getShort(body).toInt() and 0xFFFF
                        channels = buffer.getShort(body + 2).toInt()
                        sampleRate = buffer.getInt(body + 4)
                        bits = buffer.getShort(body + 14).toInt()
                        if (formatTag == FORMAT_EXTENSIBLE && size >= 26) formatTag = buffer.getShort(body + 24).toInt() and 0xFFFF
                    }
                    "data" -> data = bytes.copyOfRange(body, body + size)
                }
                pos = body + size + (size and 1)
            }
            requireNotNull(data) { "No data chunk" }
            require(channels > 0 && sampleRate > 0) { "No fmt chunk" }
            val encoding = when {
                formatTag == FORMAT_PCM && bits == 16 -> AudioFormat.ENCODING_PCM_16BIT
                formatTag == FORMAT_PCM && bits == 8 -> AudioFormat.ENCODING_PCM_8BIT
                formatTag == FORMAT_PCM && bits == 32 -> AudioFormat.ENCODING_PCM_32BIT
                formatTag == FORMAT_FLOAT && bits == 32 -> AudioFormat.ENCODING_PCM_FLOAT
                else -> throw IllegalArgumentException("Unsupported format tag $formatTag with $bits bit")
            }
            return WavAudio(sampleRate, channels, bits, encoding, data)
        }

        private fun ascii(bytes: ByteArray, offset: Int): String = String(bytes, offset, 4, Charsets.US_ASCII)
    }
}
