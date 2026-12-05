package io.github.andreaszel.reachymobile.router

// Transcribed command text -> route; Laya (#14) implements this too
interface Router {
    suspend fun route(text: String): Route
}
