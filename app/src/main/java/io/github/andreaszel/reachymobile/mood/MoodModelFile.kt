package io.github.andreaszel.reachymobile.mood

import java.io.Closeable
import java.io.File

// Loads the model file on demand and reloads it after an adb push
class MoodModelFile(val file: File, private val load: (File) -> MoodModel) {
    private var loaded: MoodModel? = null
    private var stamp: Pair<Long, Long>? = null

    @Synchronized
    fun get(): MoodModel? {
        if (!file.isFile) {
            release()
            return null
        }
        val current = file.lastModified() to file.length()
        if (loaded == null || current != stamp) {
            release()
            loaded = load(file)
            stamp = current
        }
        return loaded
    }

    @Synchronized
    fun release() {
        (loaded as? Closeable)?.close()
        loaded = null
        stamp = null
    }

    companion object {
        const val RELATIVE_PATH = "models/mood_b0.onnx"
    }
}
