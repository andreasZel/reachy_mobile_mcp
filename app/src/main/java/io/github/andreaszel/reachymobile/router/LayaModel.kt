package io.github.andreaszel.reachymobile.router

// Option probabilities for a command, in LayaSequence.OPTIONS order
fun interface LayaModel {
    fun probabilities(text: String): FloatArray
}
