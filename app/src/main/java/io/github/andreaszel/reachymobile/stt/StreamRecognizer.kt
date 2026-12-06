package io.github.andreaszel.reachymobile.stt

// One recognizer session fed from audio until the recognizer ends it or the stream closes
interface StreamRecognizer {
    suspend fun session(audio: PcmCursor, language: String, segmented: Boolean, onSegment: (HeardSegment) -> Unit): SessionOutcome
}

// atByte: stream position written when it arrived; wordMs: first word, from session start
data class HeardSegment(val text: String, val atByte: Long, val wordMs: Long? = null)

data class SessionOutcome(val end: SessionEnd, val endByte: Long, val endOfSpeechByte: Long? = null)

sealed interface SessionEnd {
    // Final result of a normal session (also a recognizer that ignores segmented mode)
    data object Results : SessionEnd

    data object SegmentedEnd : SessionEnd

    // Nothing recognized: silence or unclear speech
    data class Quiet(val reason: String) : SessionEnd

    data class Failed(val reason: String) : SessionEnd
}
