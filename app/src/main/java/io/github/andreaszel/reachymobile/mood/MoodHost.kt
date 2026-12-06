package io.github.andreaszel.reachymobile.mood

import android.content.Context
import android.util.Log
import java.io.File

// App-wide mood estimator: MediaPipe crops + ONNX model from the external files dir
object MoodHost {
    const val TAG = "Mood"

    @Volatile
    private var source: FrameMoodSource? = null

    @Volatile
    private var model: MoodModelFile? = null

    fun modelFile(context: Context): MoodModelFile = model ?: synchronized(this) { model ?: MoodModelFile(File(filesDir(context), MoodModelFile.RELATIVE_PATH), ::OnnxMoodModel).also { model = it } }

    fun source(context: Context): FrameMoodSource = source ?: synchronized(this) { source ?: create(context.applicationContext).also { source = it } }

    private fun create(context: Context): FrameMoodSource {
        val log: (String) -> Unit = { Log.i(TAG, it) }
        val estimator = MoodEstimator(MediaPipeFaceCropper(context), modelFile(context)::get, log = log)
        return FrameMoodSource(estimator, onEstimate = MoodLog::add, log = log)
    }

    private fun filesDir(context: Context): File = context.applicationContext.let { it.getExternalFilesDir(null) ?: it.filesDir }
}
