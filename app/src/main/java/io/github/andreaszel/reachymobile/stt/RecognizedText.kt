package io.github.andreaszel.reachymobile.stt

// EXTRA_AUDIO_SOURCE often ends with an empty final; the words are in the partials
object RecognizedText {
    fun choose(finals: List<String>, lastPartial: String?): List<String> = finals.filter { it.isNotBlank() }.ifEmpty { listOfNotNull(lastPartial?.takeIf { it.isNotBlank() }) }

    fun firstNonBlank(results: List<String>?): String? = results?.firstOrNull { it.isNotBlank() }
}
