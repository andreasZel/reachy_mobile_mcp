package io.github.andreaszel.reachymobile.stt

// Stream time range in ms, end exclusive
data class AudioSpan(val startMs: Long, val endMs: Long) {
    val lengthMs: Long get() = endMs - startMs

    companion object {
        fun uncovered(covered: List<AudioSpan>, totalMs: Long): List<AudioSpan> {
            val gaps = mutableListOf<AudioSpan>()
            var cursor = 0L
            covered.filter { it.endMs > it.startMs }.sortedBy { it.startMs }.forEach { span ->
                if (span.startMs > cursor) gaps.add(AudioSpan(cursor, minOf(span.startMs, totalMs)))
                cursor = maxOf(cursor, span.endMs)
            }
            if (cursor < totalMs) gaps.add(AudioSpan(cursor, totalMs))
            return gaps.filter { it.lengthMs > 0 }
        }
    }
}
