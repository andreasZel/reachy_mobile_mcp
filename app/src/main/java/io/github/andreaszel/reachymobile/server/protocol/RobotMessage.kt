package io.github.andreaszel.reachymobile.server.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface RobotMessage {
    @Serializable
    @SerialName("command_start")
    data object CommandStart : RobotMessage

    @Serializable
    @SerialName("command_end")
    data object CommandEnd : RobotMessage

    @Serializable
    @SerialName("frames_done")
    data object FramesDone : RobotMessage

    @Serializable
    @SerialName("stop_requested")
    data object StopRequested : RobotMessage
}
