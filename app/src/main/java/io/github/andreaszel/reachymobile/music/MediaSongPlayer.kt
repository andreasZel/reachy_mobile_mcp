package io.github.andreaszel.reachymobile.music

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Plays one song at a time, a new song replaces the current one
class MediaSongPlayer(private val context: Context) : SongPlayer {
    private var current: MediaPlayer? = null

    override suspend fun play(source: String): Unit = withContext(Dispatchers.IO) {
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            if (source.contains("://")) next.setDataSource(context, source.toUri()) else next.setDataSource(source)
            next.prepare()
        } catch (e: Exception) {
            next.release()
            throw e
        }
        next.setOnCompletionListener { finished -> release(finished) }
        synchronized(this@MediaSongPlayer) {
            current?.release()
            current = next
            next.start()
        }
    }

    override fun stop() {
        synchronized(this) {
            current?.release()
            current = null
        }
    }

    private fun release(player: MediaPlayer) {
        synchronized(this) {
            if (current === player) current = null
        }
        player.release()
    }
}
