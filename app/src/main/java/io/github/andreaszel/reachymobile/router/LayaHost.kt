package io.github.andreaszel.reachymobile.router

import android.content.Context
import android.util.Log
import java.io.File

// App-wide Laya router: model + tokenizer from the external files dir, keyword fallback
object LayaHost {
    const val TAG = "Laya"

    @Volatile
    private var files: LayaModelFiles? = null

    @Volatile
    private var router: LayaRouter? = null

    fun files(context: Context): LayaModelFiles = files ?: synchronized(this) {
        files ?: filesDir(context).let { dir -> LayaModelFiles(File(dir, LayaModelFiles.MODEL_PATH), File(dir, LayaModelFiles.TOKENIZER_PATH), ::load) }.also { files = it }
    }

    fun router(context: Context): LayaRouter = router ?: synchronized(this) {
        router ?: LayaRouter(files(context)::get, KeywordRouter(), onDecision = LayaLog::add, log = { Log.i(TAG, it) }).also { router = it }
    }

    // Loading takes seconds, so do it before the first command
    fun preload(context: Context) {
        val files = files(context)
        if (!files.present) {
            LayaLog.status("Missing, keyword routing only")
            return
        }
        try {
            files.get()
        } catch (e: Exception) {
            Log.e(TAG, "Laya load failed", e)
            LayaLog.status("Load failed: ${e.message ?: e::class.simpleName}")
        }
    }

    private fun load(model: File, tokenizer: File): LayaModel {
        LayaLog.status("Loading...")
        val started = System.nanoTime()
        val loaded = OnnxLayaModel(model, LayaTokenizer.load(tokenizer))
        val ms = (System.nanoTime() - started) / 1_000_000
        Log.i(TAG, "Laya loaded in $ms ms")
        LayaLog.status("Loaded in $ms ms")
        return loaded
    }

    private fun filesDir(context: Context): File = context.applicationContext.let { it.getExternalFilesDir(null) ?: it.filesDir }
}
