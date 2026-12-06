package io.github.andreaszel.reachymobile.mood

// JPEG -> best face crop resized to CropRule.SIZE, or null when no face
interface FaceCropper {
    fun crop(jpeg: ByteArray): FaceCrop?
}

class FaceCrop(val pixels: IntArray, val score: Float)
