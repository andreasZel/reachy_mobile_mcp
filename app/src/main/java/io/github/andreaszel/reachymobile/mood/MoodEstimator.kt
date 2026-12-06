package io.github.andreaszel.reachymobile.mood

import java.util.Locale

// Frames -> face crops -> model, probabilities averaged; neutral when unsure
class MoodEstimator(private val cropper: FaceCropper, private val model: () -> MoodModel?, private val minConfidence: Float = MIN_CONFIDENCE, private val log: (String) -> Unit = {}) {
    @Synchronized
    fun estimate(frames: List<ByteArray>): MoodEstimate {
        if (frames.isEmpty()) return MoodEstimate.neutral(0, 0, "No frames received")
        val crops = frames.mapIndexedNotNull { i, jpeg ->
            try {
                cropper.crop(jpeg)
            } catch (e: Exception) {
                log("Frame ${i + 1}: ${e.message ?: e::class.simpleName}")
                null
            }
        }
        if (crops.isEmpty()) return MoodEstimate.neutral(frames.size, 0, "No face in ${frames.size} frames")
        val current = model() ?: return MoodEstimate.neutral(frames.size, crops.size, "No mood model")
        val outputs = current.predict(MoodInput.tensor(crops.map { it.pixels }), crops.size)
        require(outputs.size == crops.size && outputs.all { it.size == Mood.entries.size }) { "Model returned ${outputs.size} x ${outputs.firstOrNull()?.size} probabilities" }
        val average = List(Mood.entries.size) { k -> outputs.map { it[k] }.average().toFloat() }
        val best = average.indices.maxBy { average[it] }
        val confidence = average[best]
        if (confidence < minConfidence) return MoodEstimate(Mood.NEUTRAL, average, frames.size, crops.size, String.format(Locale.ROOT, "Low confidence: %s %.2f", Mood.entries[best].wireName, confidence))
        return MoodEstimate(Mood.entries[best], average, frames.size, crops.size, null)
    }

    companion object {
        const val MIN_CONFIDENCE = 0.5f
    }
}

// fallback is set when mood defaulted to neutral
data class MoodEstimate(val mood: Mood, val probabilities: List<Float>?, val frames: Int, val faces: Int, val fallback: String?) {
    companion object {
        fun neutral(frames: Int, faces: Int, reason: String) = MoodEstimate(Mood.NEUTRAL, null, frames, faces, reason)
    }
}
