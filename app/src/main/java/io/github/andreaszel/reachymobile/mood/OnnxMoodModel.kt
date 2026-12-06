package io.github.andreaszel.reachymobile.mood

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer

// mood_b0.onnx from training/export_onnx.py: input [N,3,224,224] -> probs [N,3]
class OnnxMoodModel(file: File) : MoodModel, Closeable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(file.path, OrtSession.SessionOptions())
    private val inputName = session.inputNames.first()

    override fun predict(input: FloatArray, count: Int): List<FloatArray> {
        val shape = longArrayOf(count.toLong(), 3, CropRule.SIZE.toLong(), CropRule.SIZE.toLong())
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result.get(0).value as Array<FloatArray>).toList()
            }
        }
    }

    override fun close() {
        session.close()
    }
}
