package io.github.andreaszel.reachymobile.stt

// Word-level Levenshtein of a transcript against a reference text
data class WordAlignment(val referenceWords: Int, val hits: Int, val substitutions: Int, val deletions: Int, val insertions: Int, val missedRuns: List<List<String>>) {
    val wer: Double get() = if (referenceWords == 0) 0.0 else (substitutions + deletions + insertions).toDouble() / referenceWords

    companion object {
        fun align(reference: List<String>, hypothesis: List<String>): WordAlignment {
            val rows = reference.size + 1
            val cols = hypothesis.size + 1
            val cost = Array(rows) { IntArray(cols) }
            for (i in 0 until rows) cost[i][0] = i
            for (j in 0 until cols) cost[0][j] = j
            for (i in 1 until rows) for (j in 1 until cols) {
                val diagonal = cost[i - 1][j - 1] + if (reference[i - 1] == hypothesis[j - 1]) 0 else 1
                cost[i][j] = minOf(diagonal, cost[i - 1][j] + 1, cost[i][j - 1] + 1)
            }
            var hits = 0
            var substitutions = 0
            var deletions = 0
            var insertions = 0
            val runs = mutableListOf<List<String>>()
            val run = ArrayDeque<String>()
            val closeRun = { if (run.isNotEmpty()) runs.add(run.toList()).also { run.clear() } }
            var i = reference.size
            var j = hypothesis.size
            while (i > 0 || j > 0) {
                val match = i > 0 && j > 0 && reference[i - 1] == hypothesis[j - 1]
                when {
                    i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + (if (match) 0 else 1) -> {
                        if (match) hits++ else substitutions++
                        closeRun()
                        i--
                        j--
                    }
                    i > 0 && cost[i][j] == cost[i - 1][j] + 1 -> {
                        deletions++
                        run.addFirst(reference[i - 1])
                        i--
                    }
                    else -> {
                        insertions++
                        j--
                    }
                }
            }
            closeRun()
            return WordAlignment(reference.size, hits, substitutions, deletions, insertions, runs.sortedByDescending { it.size })
        }
    }
}
