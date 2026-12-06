package io.github.andreaszel.reachymobile.mood

import io.github.andreaszel.reachymobile.server.RobotLink
import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.Closeable
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class FrameMoodSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val cropper = object : FaceCropper {
        override fun crop(jpeg: ByteArray): FaceCrop = FaceCrop(IntArray(CropRule.SIZE * CropRule.SIZE), 0.9f)
    }
    private val positive = object : MoodModel {
        override fun predict(input: FloatArray, count: Int): List<FloatArray> = List(count) { floatArrayOf(0.9f, 0.05f, 0.05f) }
    }
    private val requests = mutableListOf<Pair<Int, Duration>>()
    private val entries = mutableListOf<MoodEntry>()

    private fun robot(frames: () -> List<ByteArray>) = object : RobotLink {
        override suspend fun send(message: PhoneMessage) {
        }

        override suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray> {
            requests.add(count to timeout)
            return frames()
        }
    }

    private fun source() = FrameMoodSource(MoodEstimator(cropper, { positive }), onEstimate = { entries.add(it) }, work = Dispatchers.Unconfined)

    @Test
    fun capturesFiveFramesAndReturnsTheMood() = runBlocking {
        assertEquals(Mood.POSITIVE, source().mood(robot { List(5) { byteArrayOf(1) } }))
        assertEquals(listOf(5 to 10.seconds), requests)
        assertEquals(5, entries.single().estimate.faces)
    }

    @Test
    fun captureFailureGivesNeutralAndIsLogged() = runBlocking {
        assertEquals(Mood.NEUTRAL, source().mood(robot { error("Timed out waiting for frames") }))
        assertEquals("Mood failed: Timed out waiting for frames", entries.single().estimate.fallback)
    }

    @Test
    fun modelFileLoadsOnceAndReloadsWhenChanged() {
        val file = File(folder.root, MoodModelFile.RELATIVE_PATH)
        val loads = mutableListOf<String>()
        val closed = mutableListOf<String>()
        val models = MoodModelFile(file) { f ->
            val text = f.readText().also { loads.add(it) }
            object : MoodModel, Closeable {
                override fun predict(input: FloatArray, count: Int): List<FloatArray> = emptyList()
                override fun close() {
                    closed.add(text)
                }
            }
        }
        assertEquals(null, models.get())
        file.parentFile!!.mkdirs()
        file.writeText("v1")
        val first = models.get()
        assertTrue(first === models.get())
        file.writeText("v2-longer")
        models.get()
        file.delete()
        assertEquals(null, models.get())
        assertEquals(listOf("v1", "v2-longer"), loads)
        assertEquals(listOf("v1", "v2-longer"), closed)
    }
}
