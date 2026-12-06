package io.github.andreaszel.reachymobile.mood

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodEstimatorTest {
    private val plane = CropRule.SIZE * CropRule.SIZE

    // A frame's first byte says which fake output it gets, 0 means no face
    private val cropper = object : FaceCropper {
        override fun crop(jpeg: ByteArray): FaceCrop? = when (jpeg[0].toInt()) {
            0 -> null
            9 -> error("bad jpeg")
            else -> FaceCrop(IntArray(plane) { jpeg[0].toInt() }, 0.9f)
        }
    }

    private val outputs = mapOf(1 to floatArrayOf(0.8f, 0.1f, 0.1f), 2 to floatArrayOf(0.6f, 0.3f, 0.1f), 3 to floatArrayOf(0.1f, 0.2f, 0.7f), 4 to floatArrayOf(0.2f, 0.3f, 0.5f))
    private val modelCalls = mutableListOf<Int>()
    private val model = object : MoodModel {
        override fun predict(input: FloatArray, count: Int): List<FloatArray> {
            modelCalls.add(count)
            assertEquals(count * 3 * plane, input.size)
            return List(count) { n -> outputs.getValue(firstPixelOf(input, n)) }
        }
    }
    private val logs = mutableListOf<String>()
    private val estimator = MoodEstimator(cropper, { model }, log = { logs.add(it) })

    @Test
    fun averagesProbabilitiesOverFacesOnly() {
        val estimate = estimator.estimate(frames(1, 0, 2, 9, 1))
        assertEquals(Mood.POSITIVE, estimate.mood)
        assertEquals(5, estimate.frames)
        assertEquals(3, estimate.faces)
        assertArrayEquals(floatArrayOf(2.2f / 3, 0.5f / 3, 0.3f / 3), estimate.probabilities!!.toFloatArray(), 1e-6f)
        assertNull(estimate.fallback)
        assertEquals(listOf(3), modelCalls)
        assertEquals(listOf("Frame 4: bad jpeg"), logs)
    }

    @Test
    fun negativeWins() {
        assertEquals(Mood.NEGATIVE, estimator.estimate(frames(3, 3, 4)).mood)
    }

    @Test
    fun lowConfidenceFallsBackToNeutral() {
        // average of 1 and 3: positive 0.45, neutral 0.15, negative 0.40
        val estimate = estimator.estimate(frames(1, 3))
        assertEquals(Mood.NEUTRAL, estimate.mood)
        assertEquals("Low confidence: positive 0.45", estimate.fallback)
        assertEquals(3, estimate.probabilities!!.size)
    }

    @Test
    fun noFaceFallsBackToNeutralWithoutModel() {
        val estimate = estimator.estimate(frames(0, 0, 0, 0, 0))
        assertEquals(MoodEstimate.neutral(5, 0, "No face in 5 frames"), estimate)
        assertTrue(modelCalls.isEmpty())
    }

    @Test
    fun noFramesFallsBackToNeutral() {
        assertEquals(MoodEstimate.neutral(0, 0, "No frames received"), estimator.estimate(emptyList()))
    }

    @Test
    fun missingModelFallsBackToNeutral() {
        assertEquals(MoodEstimate.neutral(1, 1, "No mood model"), MoodEstimator(cropper, { null }).estimate(frames(1)))
    }

    private fun frames(vararg ids: Int): List<ByteArray> = ids.map { byteArrayOf(it.toByte()) }

    // Fake pixels are 0x00_00_00_id, so the blue channel carries the id
    private fun firstPixelOf(input: FloatArray, n: Int): Int = Math.round((input[(n * 3 + 2) * plane] * 0.225f + 0.406f) * 255f)
}
