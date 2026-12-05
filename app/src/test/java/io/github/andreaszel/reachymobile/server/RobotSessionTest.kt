package io.github.andreaszel.reachymobile.server

import io.github.andreaszel.reachymobile.server.protocol.PhoneMessage
import io.github.andreaszel.reachymobile.server.protocol.RobotMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RobotSessionTest {
    private val session = RobotSession(maxCommandBytes = 10)

    @Test
    fun buffersCommandAudio() {
        assertEquals(SessionEvent.None, session.onReceived(RobotMessage.CommandStart))
        session.onBinary(byteArrayOf(1, 2))
        session.onBinary(byteArrayOf(3))
        val event = session.onReceived(RobotMessage.CommandEnd)
        assertArrayEquals(byteArrayOf(1, 2, 3), (event as SessionEvent.CommandAudio).pcm)
        assertEquals(SessionState.Busy, session.state)
    }

    @Test
    fun dropsAudioOverLimit() {
        session.onReceived(RobotMessage.CommandStart)
        session.onBinary(ByteArray(8))
        assertTrue(session.onBinary(ByteArray(4)) is SessionEvent.Ignored)
        assertEquals(8, (session.onReceived(RobotMessage.CommandEnd) as SessionEvent.CommandAudio).pcm.size)
    }

    @Test
    fun binaryAfterCaptureFramesIsJpeg() {
        session.onSent(PhoneMessage.CaptureFrames(2))
        assertEquals(SessionState.Frames(2), session.state)
        session.onBinary(byteArrayOf(9))
        session.onBinary(byteArrayOf(8))
        val event = session.onReceived(RobotMessage.FramesDone) as SessionEvent.Frames
        assertEquals(listOf(9.toByte(), 8.toByte()), event.jpegs.map { it[0] })
        assertEquals(SessionState.Busy, session.state)
    }

    @Test
    fun binaryWhileStreamingIsAudio() {
        session.onSent(PhoneMessage.StartStream)
        assertTrue(session.onBinary(byteArrayOf(1)) is SessionEvent.StreamAudio)
        assertEquals(SessionEvent.StopRequested, session.onReceived(RobotMessage.StopRequested))
        session.onSent(PhoneMessage.StopStream)
        assertTrue(session.onBinary(byteArrayOf(1)) is SessionEvent.Ignored)
        session.onSent(PhoneMessage.Idle)
        assertEquals(SessionState.Idle, session.state)
    }

    @Test
    fun ignoresOutOfOrderMessages() {
        assertTrue(session.onBinary(byteArrayOf(1)) is SessionEvent.Ignored)
        assertTrue(session.onReceived(RobotMessage.CommandEnd) is SessionEvent.Ignored)
        assertTrue(session.onReceived(RobotMessage.FramesDone) is SessionEvent.Ignored)
        assertTrue(session.onReceived(RobotMessage.StopRequested) is SessionEvent.Ignored)
        session.onReceived(RobotMessage.CommandStart)
        assertTrue(session.onReceived(RobotMessage.CommandStart) is SessionEvent.Ignored)
        assertEquals(SessionState.Command, session.state)
    }

    @Test
    fun errorReturnsToIdle() {
        session.onReceived(RobotMessage.CommandStart)
        session.onSent(PhoneMessage.Error("boom"))
        assertEquals(SessionState.Idle, session.state)
    }
}
