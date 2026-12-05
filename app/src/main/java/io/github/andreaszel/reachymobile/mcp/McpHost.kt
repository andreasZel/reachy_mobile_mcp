package io.github.andreaszel.reachymobile.mcp

import android.content.Context
import io.github.andreaszel.reachymobile.music.MediaSongPlayer
import io.github.andreaszel.reachymobile.music.MoodMusic
import io.github.andreaszel.reachymobile.music.SongListFile
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Owns the MCP server and one in-process client connected to it
class McpHost(private val server: Server) {
    private val mutex = Mutex()
    private var client: Client? = null

    suspend fun client(): Client = mutex.withLock {
        client ?: connect().also { client = it }
    }

    suspend fun close() {
        mutex.withLock {
            client?.close()
            client = null
        }
        server.close()
    }

    private suspend fun connect(): Client {
        val (clientTransport, serverTransport) = InProcessTransport.linkedPair()
        server.createSession(serverTransport)
        val next = Client(clientInfo = Implementation(name = CLIENT_NAME, version = ReachyMcpServer.VERSION))
        next.connect(clientTransport)
        return next
    }

    companion object {
        private const val CLIENT_NAME = "reachy-router"

        @Volatile
        private var instance: McpHost? = null

        @Volatile
        private var songs: SongListFile? = null

        fun get(context: Context): McpHost = instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } }

        fun songListFile(context: Context): SongListFile = songs ?: synchronized(this) { songs ?: SongListFile(context.applicationContext.let { it.getExternalFilesDir(null) ?: it.filesDir }).also { songs = it } }

        private fun create(context: Context): McpHost {
            val songs = songListFile(context)
            return McpHost(ReachyMcpServer.create(MoodMusic(songs::load, MediaSongPlayer(context))))
        }
    }
}
