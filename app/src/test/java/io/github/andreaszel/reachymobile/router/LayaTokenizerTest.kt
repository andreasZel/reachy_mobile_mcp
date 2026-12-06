package io.github.andreaszel.reachymobile.router

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test

class LayaTokenizerTest {
    private val tiny = LayaTokenizer.load(TINY.byteInputStream(Charsets.UTF_8))

    @Test
    fun mergesByRankAfterMetaspace() {
        assertEquals(listOf(10, 10), tiny.encode("ab ab"))
        assertEquals(listOf(5, 8), tiny.encode("  a"))
    }

    @Test
    fun unknownCharactersFallBackToBytesThenUnk() {
        assertEquals(listOf(5, 11, 12), tiny.encode("α"))
        assertEquals(listOf(5, 3), tiny.encode("x"))
    }

    @Test
    fun addedTokensSplitTheText() {
        assertEquals(listOf(5, 7, 4, 8), tiny.encode("b<mask>a"))
        assertEquals(2, tiny.clsId)
        assertEquals(1, tiny.sepId)
    }

    @Test
    fun matchesPythonSequencesForEveryCommand() {
        val tokenizer = LayaTestFiles.tokenizer
        assumeNotNull(tokenizer)
        LayaTestFiles.golden.forEach { case ->
            val input = LayaSequence.build(tokenizer!!, case.text)
            assertEquals(case.text, case.ids, input.ids.toList())
            assertEquals(case.text, case.markers, input.markers.toList())
        }
    }

    companion object {
        private const val TINY = """{"added_tokens": [{"id": 0, "content": "<pad>"}, {"id": 1, "content": "<eos>"}, {"id": 2, "content": "<bos>"}, {"id": 3, "content": "<unk>"}, {"id": 4, "content": "<mask>"}],
            "model": {"type": "BPE", "byte_fallback": true, "vocab": {"<pad>": 0, "<eos>": 1, "<bos>": 2, "<unk>": 3, "<mask>": 4, "▁": 5, "a": 6, "b": 7, "▁a": 8, "ab": 9, "▁ab": 10, "<0xCE>": 11, "<0xB1>": 12},
            "merges": [["a", "b"], ["▁", "a"], ["▁", "ab"]]}}"""
    }
}
