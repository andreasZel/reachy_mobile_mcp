package io.github.andreaszel.reachymobile.router

// Port of laya.common.build_sequence for one choice question
object LayaSequence {
    const val MAX_LEN = 1024
    const val HEAD_MAX_LEN = 256
    private const val OPTION_MAX_TOKENS = 48

    const val INSTRUCTIONS = "Which tool should handle this voice command?"

    // Same question as spikes/laya/baseline.py, in option order
    val OPTIONS = listOf(
        LayaOption("play_mood_music", "play or suggest a song or music", Route.PLAY_MUSIC),
        LayaOption("start_transcription", "take notes, write down or transcribe what the user says", Route.START_NOTES),
        LayaOption("none", "anything else", Route.UNKNOWN),
    )

    fun build(tokenizer: LayaTokenizer, text: String, instructions: String = INSTRUCTIONS, options: List<LayaOption> = OPTIONS, maxLen: Int = MAX_LEN, headMaxLen: Int = HEAD_MAX_LEN): LayaInput {
        val mask = LayaTokenizer.MASK
        var optionIds = options.map { listOf(tokenizer.maskId) + tokenizer.encode(" " + "${it.name}: ${it.description}".replace(mask, " ")).take(OPTION_MAX_TOKENS) }
        var budget = headMaxLen - optionIds.sumOf { it.size }
        if (budget < 16) {
            val per = maxOf(4, (headMaxLen - 16) / maxOf(1, optionIds.size))
            optionIds = optionIds.map { it.take(per) }
            budget = headMaxLen - optionIds.sumOf { it.size }
        }
        val head = tokenizer.encode("choice question: ${instructions.replace(mask, " ")}").take(maxOf(8, budget))
        val ids = ArrayList<Int>()
        ids += tokenizer.clsId
        ids += head
        ids += tokenizer.sepId
        val markers = ArrayList<Int>()
        optionIds.forEach {
            markers += ids.size
            ids += it
        }
        ids += tokenizer.sepId
        val room = maxOf(0, maxLen - ids.size - 1)
        ids += tokenizer.encode(text.replace(mask, " ")).take(room)
        ids += tokenizer.sepId
        return LayaInput(ids.take(maxLen).toIntArray(), markers.filter { it < maxLen }.toIntArray())
    }
}

data class LayaOption(val name: String, val description: String, val route: Route)

class LayaInput(val ids: IntArray, val markers: IntArray)
