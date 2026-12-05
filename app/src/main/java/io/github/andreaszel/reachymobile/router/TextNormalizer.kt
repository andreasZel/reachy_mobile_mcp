package io.github.andreaszel.reachymobile.router

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    // Lowercase, no accents or diaeresis, final sigma as σ
    fun normalize(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(marks, "").replace('ς', 'σ')

    fun tokens(text: String): List<String> = normalize(text).split(separators).filter { it.isNotEmpty() }
}
