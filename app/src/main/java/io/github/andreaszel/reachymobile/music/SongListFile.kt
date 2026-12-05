package io.github.andreaszel.reachymobile.music

import java.io.File

// songs.json in dir, relative entries resolve against dir
class SongListFile(private val dir: File) {
    val file: File = File(dir, FILE_NAME)

    fun load(): SongLists {
        if (!file.exists()) {
            dir.mkdirs()
            file.writeText(SongLists.encode(SongLists()))
        }
        return SongLists.parse(file.readText()).map(::resolve)
    }

    private fun resolve(entry: String): String = when {
        entry.contains("://") -> entry
        File(entry).isAbsolute -> entry
        else -> File(dir, entry).path
    }

    companion object {
        const val FILE_NAME = "songs.json"
    }
}
