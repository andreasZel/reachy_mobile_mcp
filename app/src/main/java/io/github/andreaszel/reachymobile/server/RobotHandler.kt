package io.github.andreaszel.reachymobile.server

// Called one event at a time, off the socket read loop
interface RobotHandler {
    suspend fun onCommand(robot: RobotLink, pcm: ByteArray)

    suspend fun onStreamAudio(robot: RobotLink, pcm: ByteArray)

    suspend fun onStopRequested(robot: RobotLink)
}
