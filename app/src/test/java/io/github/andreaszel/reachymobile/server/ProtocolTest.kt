package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.Protocol
import io.github.andreaszel.reachymobile.server.protocol.RobotMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtocolTest {
    @Test
    fun decodesRobotMessages() {
        assertEquals(RobotMessage.CommandStart, Protocol.decode("""{"type":"command_start"}"""))
        assertEquals(RobotMessage.CommandEnd, Protocol.decode("""{"type":"command_end"}"""))
        assertEquals(RobotMessage.FramesDone, Protocol.decode("""{"type":"frames_done","extra":1}"""))
        assertEquals(RobotMessage.StopRequested, Protocol.decode("""{"type":"stop_requested"}"""))
    }

    @Test
    fun encodesPhoneMessages() {
        assertEquals("""{"type":"capture_frames","count":5}""", Protocol.encode(PhoneMessage.CaptureFrames(5)))
        assertEquals("""{"type":"start_stream"}""", Protocol.encode(PhoneMessage.StartStream))
        assertEquals("""{"type":"stop_stream"}""", Protocol.encode(PhoneMessage.StopStream))
        assertEquals("""{"type":"error","message":"Unknown command"}""", Protocol.encode(PhoneMessage.Error("Unknown command")))
        assertEquals("""{"type":"idle"}""", Protocol.encode(PhoneMessage.Idle))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownType() {
        Protocol.decode("""{"type":"dance"}""")
    }

    @Test
    fun audioDuration() {
        assertEquals(1500L, Protocol.durationMs(ByteArray(48_000)))
    }
}
