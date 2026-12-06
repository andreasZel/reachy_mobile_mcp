package io.github.andreaszel.reachymobile.stt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

// Runs one script per session; later sessions read to the end and hear nothing
class ScriptedStreamRecognizer(vararg scripts: suspend Session.() -> SessionOutcome) : StreamRecognizer {
    private val pending = ArrayDeque(scripts.toList())
    val starts = mutableListOf<Long>()
    val modes = mutableListOf<Boolean>()

    override suspend fun session(audio: PcmCursor, language: String, segmented: Boolean, onSegment: (HeardSegment) -> Unit): SessionOutcome {
        starts.add(audio.position)
        modes.add(segmented)
        val session = Session(audio, onSegment)
        return pending.removeFirstOrNull()?.invoke(session) ?: session.run {
            readTo(Long.MAX_VALUE)
            SessionOutcome(SessionEnd.Quiet("NO_MATCH"), audio.position)
        }
    }

    class Session(val audio: PcmCursor, val onSegment: (HeardSegment) -> Unit) {
        // Reads until position or the closed stream's end
        suspend fun readTo(position: Long) {
            while (audio.position < position) runInterruptible(Dispatchers.IO) { audio.read((position - audio.position).coerceAtMost(4_096).toInt(), 20) } ?: return
        }

        fun hear(text: String, wordMs: Long? = null) = onSegment(HeardSegment(text, audio.position, wordMs))
    }
}
