package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import kotlin.time.Duration

interface RobotLink {
    suspend fun send(message: PhoneMessage)

    // Sends capture_frames and waits for frames_done
    suspend fun captureFrames(count: Int, timeout: Duration): List<ByteArray>
}
