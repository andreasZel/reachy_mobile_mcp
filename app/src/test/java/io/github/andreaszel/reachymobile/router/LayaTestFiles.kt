package io.github.andreaszel.reachymobile.router

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

// Real Laya files on this PC (spikes/laya, HF cache); tests skip without them
object LayaTestFiles {
    // fp32: int8 output depends on the ORT version, the test ORT is older than the app's
    val model: File? = (System.getenv("LAYA_ONNX_FP32")?.let(::File) ?: File("../spikes/laya/onnx/laya.onnx")).takeIf { it.isFile }

    val tokenizerFile: File? = System.getenv("LAYA_TOKENIZER")?.let(::File)?.takeIf { it.isFile } ?: hfCache()?.resolve("models--convaiinnovations--laya-multilingual/snapshots")?.listFiles()?.map { it.resolve("tokenizer/tokenizer.json") }?.firstOrNull { it.isFile }

    val tokenizer: LayaTokenizer? by lazy { tokenizerFile?.let(LayaTokenizer::load) }

    val onnxFp32: OnnxLayaModel? by lazy { model?.let { m -> tokenizer?.let { OnnxLayaModel(m, it) } } }

    val golden: List<GoldenCase> by lazy {
        val root = Json.parseToJsonElement(File("src/test/resources/laya/golden.json").readText(Charsets.UTF_8)).jsonObject
        root.getValue("cases").jsonArray.map { it.jsonObject.toCase() }
    }

    // Probabilities spikes/laya/golden.py recorded with the app's ORT version
    fun recorded(fp32: Boolean): LayaModel {
        val byText = golden.associateBy { it.text }
        return LayaModel { text -> byText.getValue(text).let { if (fp32) it.probsFp32 else it.probs }.toFloatArray() }
    }

    private fun hfCache(): File? = System.getenv("HF_HOME")?.let { File(it, "hub") } ?: File(System.getProperty("user.home"), ".cache/huggingface/hub").takeIf { it.isDirectory }

    private fun JsonObject.toCase(): GoldenCase = GoldenCase(getValue("set").jsonPrimitive.content, getValue("lang").jsonPrimitive.content, getValue("text").jsonPrimitive.content, getValue("tool").jsonPrimitive.content, getValue("ids").jsonArray.map { it.jsonPrimitive.int }, getValue("markers").jsonArray.map { it.jsonPrimitive.int }, getValue("probs").jsonArray.map { it.jsonPrimitive.float }, getValue("choice").jsonPrimitive.content, getValue("probs_fp32").jsonArray.map { it.jsonPrimitive.float })
}

data class GoldenCase(val set: String, val lang: String, val text: String, val tool: String, val ids: List<Int>, val markers: List<Int>, val probs: List<Float>, val choice: String, val probsFp32: List<Float>)
