package io.github.andreaszel.reachymobile.stt

// Growing live PCM buffer in stream byte positions; discardBefore() frees heard audio
class PcmStream(private val maxBacklogBytes: Int = Int.MAX_VALUE) {
    private val lock = Object()
    private var data = ByteArray(INITIAL_BYTES)
    private var base = 0L
    private var length = 0
    private var closed = false

    val end: Long get() = synchronized(lock) { base + length }

    val start: Long get() = synchronized(lock) { base }

    val isClosed: Boolean get() = synchronized(lock) { closed }

    // False when closed or the backlog is full; the audio is then dropped
    fun append(pcm: ByteArray): Boolean = synchronized(lock) {
        if (closed || length + pcm.size > maxBacklogBytes) return false
        if (length + pcm.size > data.size) data = data.copyOf(maxOf(data.size * 2, length + pcm.size))
        pcm.copyInto(data, length)
        length += pcm.size
        lock.notifyAll()
        true
    }

    fun close() = synchronized(lock) {
        closed = true
        lock.notifyAll()
    }

    fun discardBefore(position: Long) = synchronized(lock) {
        val drop = (position - base).coerceIn(0, length.toLong()).toInt()
        if (drop == 0) return
        data.copyInto(data, 0, drop, length)
        length -= drop
        base += drop
    }

    // Empty when nothing arrived within waitMs, null when closed and read to the end
    fun read(position: Long, max: Int, waitMs: Long): ByteArray? = synchronized(lock) {
        require(position >= base) { "Audio before byte $base was discarded" }
        if (position >= base + length && !closed && waitMs > 0) lock.wait(waitMs)
        val available = base + length - position
        val offset = (position - base).toInt()
        when {
            available > 0 -> data.copyOfRange(offset, offset + minOf(max.toLong(), available).toInt())
            closed -> null
            else -> ByteArray(0)
        }
    }

    companion object {
        private const val INITIAL_BYTES = 64 * 1024
    }
}

// One recognizer session's read position in a PcmStream
class PcmCursor(private val stream: PcmStream, start: Long) {
    @Volatile
    var position: Long = start
        private set

    val backlog: Long get() = stream.end - position

    fun read(max: Int, waitMs: Long): ByteArray? = stream.read(position, max, waitMs)?.also { position += it.size }
}
