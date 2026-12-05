package io.github.andreaszel.reachymobile.server.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface PhoneMessage {
    @Serializable
    @SerialName("capture_frames")
    data class CaptureFrames(val count: Int) : PhoneMessage

    @Serializable
    @SerialName("start_stream")
    data object StartStream : PhoneMessage

    @Serializable
    @SerialName("stop_stream")
    data object StopStream : PhoneMessage

    @Serializable
    @SerialName("error")
    data class Error(val message: String) : PhoneMessage

    @Serializable
    @SerialName("idle")
    data object Idle : PhoneMessage
}
