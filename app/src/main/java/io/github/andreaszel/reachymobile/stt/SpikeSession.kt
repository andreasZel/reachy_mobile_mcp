package io.github.andreaszel.reachymobile.stt

// One recognizer run in the long transcription spike, positions in stream ms
class SpikeSession(val index: Int, val startMs: Long) {
    var readyLatencyMs: Long? = null
    var endOfSpeechMs: Long? = null
    var endMs: Long = startMs
    var closedAtEnd = false
    var segmentedEnd = false
    var error: String? = null
    val results = mutableListOf<TimedText>()

    val coveredEndMs: Long get() = if (segmentedEnd) endMs else endOfSpeechMs ?: endMs
}

// streamMs comes from word timing when wordTimed, else from arrival position
data class TimedText(val streamMs: Long, val text: String, val wordTimed: Boolean)
