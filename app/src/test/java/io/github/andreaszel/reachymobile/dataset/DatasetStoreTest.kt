package io.github.andreaszel.reachymobile.dataset

import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.server.IdleFrameSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.time.Duration

class DatasetStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2)
    private var frames = listOf(jpeg, jpeg)
    private val requests = mutableListOf<Int>()
    private val robot = object : IdleFrameSource {
        override suspend fun captureWhileIdle(count: Int, timeout: Duration): List<ByteArray> {
            requests.add(count)
            return frames
        }
    }
    private val at = LocalDateTime.of(2026, 12, 5, 14, 3, 22)
    private val store by lazy { DatasetStore(folder.root, now = { at }) }

    @Test
    fun capturesAreSavedBySessionAndLabelWithIndex() = runBlocking {
        val result = store.capture(robot, "2026-12-05_Window Light", Mood.POSITIVE, 2)
        assertEquals(listOf(2), requests)
        assertEquals(listOf("2026-12-05_window-light_positive_20261205-140322_01.jpg", "2026-12-05_window-light_positive_20261205-140322_02.jpg"), result.files.map { it.name })
        assertEquals(File(folder.root, "2026-12-05_window-light/positive"), result.files.first().parentFile)
        assertTrue(result.files.first().readBytes().contentEquals(jpeg))
        val index = File(folder.root, DatasetStore.INDEX_NAME).readLines()
        assertEquals("file,session,label,captured_at", index.first())
        assertEquals("2026-12-05_window-light/positive/2026-12-05_window-light_positive_20261205-140322_01.jpg,2026-12-05_window-light,positive,2026-12-05T14:03:22", index[1])
        assertEquals(listOf(SessionCounts("2026-12-05_window-light", mapOf(Mood.POSITIVE to 2, Mood.NEUTRAL to 0, Mood.NEGATIVE to 0))), store.sessions.value)
    }

    @Test
    fun sameSecondDoesNotOverwrite() = runBlocking {
        val first = store.capture(robot, "s1", Mood.NEUTRAL, 2)
        val second = store.capture(robot, "s1", Mood.NEUTRAL, 2)
        assertEquals("s1_neutral_20261205-140322-2_01.jpg", second.files.first().name)
        assertEquals(4, (first.files + second.files).map { it.name }.toSet().size)
        assertEquals(5, File(folder.root, DatasetStore.INDEX_NAME).readLines().size)
        assertEquals(4, store.sessions.value.single().counts[Mood.NEUTRAL])
    }

    @Test
    fun nonJpegFramesAreDropped() = runBlocking {
        frames = listOf(jpeg, byteArrayOf(1, 2, 3, 4))
        val result = store.capture(robot, "s1", Mood.NEGATIVE, 2)
        assertEquals(1, result.files.size)
        assertEquals(1, result.dropped)
    }

    @Test
    fun noFramesFailsAndSavesNothing() = runBlocking {
        frames = emptyList()
        try {
            store.capture(robot, "s1", Mood.NEGATIVE, 2)
            fail("Expected failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("no JPEG"))
        }
        assertEquals(emptyList<SessionCounts>(), store.sessions.value)
        assertTrue(!File(folder.root, DatasetStore.INDEX_NAME).exists())
    }

    @Test
    fun badCountOrSessionIsRejectedBeforeAsking() = runBlocking {
        listOf("s1" to 0, "s1" to 31, " ?! " to 5).forEach { (session, count) ->
            try {
                store.capture(robot, session, Mood.NEUTRAL, count)
                fail("Expected failure for $session/$count")
            } catch (_: IllegalArgumentException) {
            }
        }
        assertEquals(emptyList<Int>(), requests)
    }

    @Test
    fun defaultSessionIsDateAndTag() {
        assertEquals("2026-12-05_lamp-evening", DatasetStore.defaultSession("Lamp evening", LocalDate.of(2026, 12, 5)))
    }
}
