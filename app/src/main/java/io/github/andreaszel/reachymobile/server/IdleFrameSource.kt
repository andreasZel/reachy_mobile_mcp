package io.github.andreaszel.reachymobile.server

import kotlin.time.Duration

// Frames requested by the app, outside any robot command
interface IdleFrameSource {
    // Fails unless the robot is idle; sends idle afterwards
    suspend fun captureWhileIdle(count: Int, timeout: Duration): List<ByteArray>
}
