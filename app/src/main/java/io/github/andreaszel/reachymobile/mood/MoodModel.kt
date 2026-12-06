package io.github.andreaszel.reachymobile.mood

// NCHW input for `count` crops -> per-crop probabilities in Mood.entries order
interface MoodModel {
    fun predict(input: FloatArray, count: Int): List<FloatArray>
}
