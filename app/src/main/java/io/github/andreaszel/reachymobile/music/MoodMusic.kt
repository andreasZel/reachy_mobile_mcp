package io.github.andreaszel.reachymobile.music

import io.github.andreaszel.reachymobile.mood.Mood
import kotlin.random.Random

class MoodMusic(private val songLists: () -> SongLists, private val player: SongPlayer, private val random: Random = Random.Default) {
    // Returns the source that started playing
    suspend fun play(mood: Mood): String {
        val songs = songLists().forMood(mood)
        require(songs.isNotEmpty()) { "No songs listed for mood ${mood.wireName}" }
        val song = songs.random(random)
        player.play(song)
        return song
    }

    fun stop() = player.stop()
}
