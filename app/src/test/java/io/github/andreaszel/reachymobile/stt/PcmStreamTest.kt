package io.github.andreaszel.reachymobile.stt

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class PcmStreamTest {
    @Test
    fun cursorReadsWhatArrivedThenEndsAfterClose() {
        val stream = PcmStream()
        stream.append(byteArrayOf(1, 2, 3))
        val cursor = PcmCursor(stream, 1)
        assertArrayEquals(byteArrayOf(2), cursor.read(1, 0))
        assertEquals(1L, cursor.backlog)
        assertArrayEquals(byteArrayOf(3), cursor.read(10, 0))
        assertArrayEquals(ByteArray(0), cursor.read(10, 0))
        stream.close()
        assertNull(cursor.read(10, 0))
        assertEquals(3L, cursor.position)
        assertFalse(stream.append(byteArrayOf(4)))
    }

    @Test
    fun readWaitsForNewAudio() {
        val stream = PcmStream()
        thread {
            Thread.sleep(50)
            stream.append(byteArrayOf(7))
        }
        assertArrayEquals(byteArrayOf(7), stream.read(0, 10, 5_000))
    }

    @Test
    fun discardedAudioKeepsStreamPositions() {
        val stream = PcmStream()
        stream.append(ByteArray(100) { it.toByte() })
        stream.discardBefore(40)
        assertEquals(40L, stream.start)
        assertEquals(100L, stream.end)
        assertArrayEquals(byteArrayOf(40, 41), stream.read(40, 2, 0))
        assertTrue(runCatching { stream.read(39, 1, 0) }.isFailure)
    }

    @Test
    fun backlogOverTheCapIsRefused() {
        val stream = PcmStream(maxBacklogBytes = 10)
        assertTrue(stream.append(ByteArray(8)))
        assertFalse(stream.append(ByteArray(4)))
        stream.discardBefore(8)
        assertTrue(stream.append(ByteArray(10)))
        assertEquals(18L, stream.end)
    }
}
