package io.github.andreaszel.reachymobile.router

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import kotlin.math.exp

// spikes/laya/export_onnx.py graph: ids, mask, markers, qtype -> logits per marker
class OnnxLayaModel(modelFile: File, private val tokenizer: LayaTokenizer) : LayaModel, Closeable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(modelFile.path, OrtSession.SessionOptions())

    override fun probabilities(text: String): FloatArray {
        val input = LayaSequence.build(tokenizer, text)
        val k = input.markers.size
        val columns = maxOf(k, 2)
        val ids = input.ids.map { it.toLong() }.toLongArray()
        val markerPos = LongArray(columns) { if (it < k) input.markers[it].toLong() else 0L }
        val markerMask = BooleanArray(columns) { it < k }
        val tensors = mapOf(
            "input_ids" to OnnxTensor.createTensor(env, arrayOf(ids)),
            "attention_mask" to OnnxTensor.createTensor(env, arrayOf(LongArray(ids.size) { 1L })),
            "marker_pos" to OnnxTensor.createTensor(env, arrayOf(markerPos)),
            "marker_mask" to OnnxTensor.createTensor(env, arrayOf(markerMask)),
            "qtype" to OnnxTensor.createTensor(env, longArrayOf(QTYPE_CHOICE)),
        )
        try {
            val logits = session.run(tensors, setOf("logits")).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result.get(0).value as Array<FloatArray>)[0]
            }
            return softmax(logits, k)
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        private const val QTYPE_CHOICE = 0L

        // Checkpoint temperatures are all 1.0, so plain softmax
        fun softmax(logits: FloatArray, k: Int): FloatArray {
            val max = (0 until k).maxOf { logits[it] }
            val e = FloatArray(k) { exp(logits[it] - max) }
            val sum = e.sum()
            return FloatArray(k) { e[it] / sum }
        }
    }
}
