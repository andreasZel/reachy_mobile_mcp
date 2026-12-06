package io.github.andreaszel.reachymobile.mood

import kotlin.math.max
import kotlin.math.min

// Same square crop as training/crop_faces.py, keep both in sync
object CropRule {
    const val MARGIN = 0.1
    const val MIN_SCORE = 0.5f
    const val SIZE = 224

    // Python's round() is half-to-even, Math.rint matches it
    fun square(left: Double, top: Double, width: Double, height: Double, imageWidth: Int, imageHeight: Int): CropRect {
        val side = max(width, height) * (1 + 2 * MARGIN)
        val cx = left + width / 2
        val cy = top + height / 2
        return CropRect(max(0, Math.rint(cx - side / 2).toInt()), max(0, Math.rint(cy - side / 2).toInt()), min(imageWidth, Math.rint(cx + side / 2).toInt()), min(imageHeight, Math.rint(cy + side / 2).toInt()))
    }
}

data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}
