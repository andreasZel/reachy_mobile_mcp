package io.github.andreaszel.reachymobile.router

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.File
import java.io.InputStream

// Port of the mmBERT/Gemma tokenizer.json: Metaspace + BPE with byte fallback
class LayaTokenizer private constructor(private val vocab: Map<String, Int>, private val merges: HashMap<Long, Long>, addedTokens: Map<String, Int>) {
    private val byteIds = IntArray(256) { vocab[String.format("<0x%02X>", it)] ?: -1 }
    private val unkId = vocab[UNK] ?: error("tokenizer.json has no $UNK")
    private val added = addedTokens.filterKeys { it.isNotEmpty() }
    private val addedPattern = added.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }.takeIf { it.isNotEmpty() }?.toRegex()

    val clsId = id(CLS)
    val sepId = id(SEP)
    val maskId = id(MASK)
    val padId = id(PAD)

    fun id(token: String): Int = added[token] ?: vocab[token] ?: error("Unknown token $token")

    fun encode(text: String): List<Int> {
        val out = ArrayList<Int>()
        var start = 0
        addedPattern?.findAll(text)?.forEach { match ->
            encodeSegment(text.substring(start, match.range.first), out)
            out += added.getValue(match.value)
            start = match.range.last + 1
        }
        encodeSegment(text.substring(start), out)
        return out
    }

    private fun encodeSegment(text: String, out: MutableList<Int>) {
        if (text.isEmpty()) return
        val normalized = text.replace(' ', SPACE).let { if (it.startsWith(SPACE)) it else "$SPACE$it" }
        var start = 0
        for (i in 1 until normalized.length) {
            if (normalized[i] == SPACE) {
                encodeWord(normalized.substring(start, i), out)
                start = i
            }
        }
        encodeWord(normalized.substring(start), out)
    }

    private fun encodeWord(word: String, out: MutableList<Int>) {
        val texts = ArrayList<String>()
        var i = 0
        while (i < word.length) {
            val next = word.offsetByCodePoints(i, 1)
            texts += word.substring(i, next)
            i = next
        }
        val ids = texts.mapTo(ArrayList()) { vocab[it] ?: -1 }
        while (ids.size > 1) {
            var best = -1
            var bestRank = Int.MAX_VALUE
            var bestId = -1
            for (j in 0 until ids.size - 1) {
                if (ids[j] < 0 || ids[j + 1] < 0) continue
                val merge = merges[pair(ids[j], ids[j + 1])] ?: continue
                val rank = (merge ushr 32).toInt()
                if (rank < bestRank) {
                    bestRank = rank
                    best = j
                    bestId = merge.toInt()
                }
            }
            if (best < 0) break
            ids[best] = bestId
            texts[best] = texts[best] + texts[best + 1]
            ids.removeAt(best + 1)
            texts.removeAt(best + 1)
        }
        ids.forEachIndexed { j, id ->
            if (id >= 0) out += id else texts[j].toByteArray(Charsets.UTF_8).forEach { b -> out += byteIds[b.toInt() and 0xFF].takeIf { it >= 0 } ?: unkId }
        }
    }

    companion object {
        const val SPACE = '▁'
        const val CLS = "<bos>"
        const val SEP = "<eos>"
        const val MASK = "<mask>"
        const val PAD = "<pad>"
        const val UNK = "<unk>"

        private val json = Json { ignoreUnknownKeys = true }

        fun load(file: File): LayaTokenizer = file.inputStream().buffered(1 shl 16).use(::load)

        @OptIn(ExperimentalSerializationApi::class)
        fun load(input: InputStream): LayaTokenizer {
            val parsed = json.decodeFromStream<TokenizerJson>(input)
            require(parsed.model.type == "BPE") { "Expected a BPE tokenizer, got ${parsed.model.type}" }
            val vocab = parsed.model.vocab
            val merges = HashMap<Long, Long>(parsed.model.merges.size * 2)
            parsed.model.merges.forEachIndexed { rank, (a, b) ->
                val left = vocab[a] ?: return@forEachIndexed
                val right = vocab[b] ?: return@forEachIndexed
                val merged = vocab[a + b] ?: return@forEachIndexed
                merges.putIfAbsent(pair(left, right), (rank.toLong() shl 32) or merged.toLong())
            }
            return LayaTokenizer(vocab, merges, parsed.addedTokens.associate { it.content to it.id })
        }

        private fun pair(left: Int, right: Int): Long = (left.toLong() shl 32) or right.toLong()
    }
}

@Serializable
private class TokenizerJson(val model: BpeJson, @SerialName("added_tokens") val addedTokens: List<AddedTokenJson> = emptyList())

@Serializable
private class BpeJson(val type: String, val vocab: Map<String, Int>, val merges: List<List<String>>)

@Serializable
private class AddedTokenJson(val id: Int, val content: String)
