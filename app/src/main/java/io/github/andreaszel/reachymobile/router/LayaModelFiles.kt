package io.github.andreaszel.reachymobile.router

import java.io.Closeable
import java.io.File

// Loads model + tokenizer on demand and reloads them after an adb push
class LayaModelFiles(val model: File, val tokenizer: File, private val load: (File, File) -> LayaModel = { m, t -> OnnxLayaModel(m, LayaTokenizer.load(t)) }) {
    private var loaded: LayaModel? = null
    private var stamp: List<Long>? = null

    val present: Boolean get() = model.isFile && tokenizer.isFile

    @Synchronized
    fun get(): LayaModel? {
        if (!present) {
            release()
            return null
        }
        val current = listOf(model.lastModified(), model.length(), tokenizer.lastModified(), tokenizer.length())
        if (loaded == null || current != stamp) {
            release()
            loaded = load(model, tokenizer)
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
        const val MODEL_PATH = "models/laya-int8.onnx"
        const val TOKENIZER_PATH = "models/laya-tokenizer.json"
    }
}
