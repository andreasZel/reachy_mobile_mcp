package io.github.andreaszel.reachymobile.mood

// ARGB pixels -> NCHW RGB floats, ImageNet-normalized like training/common.py
object MoodInput {
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    fun tensor(crops: List<IntArray>, size: Int = CropRule.SIZE): FloatArray {
        val plane = size * size
        val out = FloatArray(crops.size * 3 * plane)
        crops.forEachIndexed { n, pixels ->
            require(pixels.size == plane) { "Crop has ${pixels.size} pixels, expected $plane" }
            val base = n * 3 * plane
            pixels.forEachIndexed { i, argb ->
                out[base + i] = ((argb shr 16 and 0xFF) / 255f - MEAN[0]) / STD[0]
                out[base + plane + i] = ((argb shr 8 and 0xFF) / 255f - MEAN[1]) / STD[1]
                out[base + 2 * plane + i] = ((argb and 0xFF) / 255f - MEAN[2]) / STD[2]
            }
        }
        return out
    }
}
