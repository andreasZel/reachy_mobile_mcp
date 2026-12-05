package io.github.andreaszel.reachymobile.music

import io.github.andreaszel.reachymobile.mood.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SongListFileTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun missingFileIsCreatedEmpty() {
        val songs = SongListFile(File(temp.root, "files"))
        val lists = songs.load()
        assertTrue(songs.file.exists())
        Mood.entries.forEach { assertTrue(lists.forMood(it).isEmpty()) }
    }

    @Test
    fun entriesResolveAgainstTheFolder() {
        val absolute = File(temp.root, "elsewhere/song.mp3").absolutePath.replace("\\", "/")
        File(temp.root, SongListFile.FILE_NAME).writeText("""{"positive": ["music/a.mp3"], "neutral": ["$absolute"], "negative": ["https://example.com/b.mp3"], "comment": "ignored"}""")
        val lists = SongListFile(temp.root).load()
        assertEquals(listOf(File(temp.root, "music/a.mp3").path), lists.forMood(Mood.POSITIVE))
        assertEquals(listOf(absolute), lists.forMood(Mood.NEUTRAL))
        assertEquals(listOf("https://example.com/b.mp3"), lists.forMood(Mood.NEGATIVE))
    }
}
