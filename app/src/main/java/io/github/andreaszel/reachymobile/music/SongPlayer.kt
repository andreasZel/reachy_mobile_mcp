package io.github.andreaszel.reachymobile.music

interface SongPlayer {
    suspend fun play(source: String)

    fun stop()
}
