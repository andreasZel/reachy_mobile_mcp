package io.github.andreaszel.reachymobile.mood

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CropRuleTest {
    // Expected values printed by training/crop_faces.py square_box
    @Test
    fun matchesTrainingCrop() {
        assertEquals(CropRect(80, 40, 200, 160), CropRule.square(100.0, 50.0, 80.0, 100.0, 640, 480))
        assertEquals(CropRect(590, 385, 640, 480), CropRule.square(600.0, 400.0, 100.0, 90.0, 640, 480))
        assertEquals(CropRect(0, 0, 45, 52), CropRule.square(-5.0, -3.0, 40.0, 50.0, 320, 240))
        assertEquals(CropRect(10, 4, 40, 34), CropRule.square(12.0, 7.0, 25.0, 25.0, 640, 480))
    }

    @Test
    fun roundsHalfToEvenLikePython() {
        assertEquals(CropRect(8, 8, 26, 26), CropRule.square(10.0, 10.0, 15.0, 15.0, 640, 480))
    }

    @Test
    fun tensorIsNchwImageNetNormalized() {
        val size = 2
        val white = 0xFFFFFFFF.toInt()
        val red = 0xFFFF0000.toInt()
        val tensor = MoodInput.tensor(listOf(intArrayOf(white, red, 0, 0)), size)
        val expected = floatArrayOf((1 - 0.485f) / 0.229f, (1 - 0.485f) / 0.229f, -0.485f / 0.229f, -0.485f / 0.229f, (1 - 0.456f) / 0.224f, -0.456f / 0.224f, -0.456f / 0.224f, -0.456f / 0.224f, (1 - 0.406f) / 0.225f, -0.406f / 0.225f, -0.406f / 0.225f, -0.406f / 0.225f)
        assertArrayEquals(expected, tensor, 1e-5f)
    }
}
