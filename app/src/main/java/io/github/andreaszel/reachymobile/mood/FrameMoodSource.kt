package io.github.andreaszel.reachymobile.mood

import io.github.andreaszel.reachymobile.server.RobotLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// Captures frames from the robot and estimates the mood; failures give neutral
class FrameMoodSource(private val estimator: MoodEstimator, private val frameCount: Int = FRAME_COUNT, private val timeout: Duration = TIMEOUT, private val onEstimate: (MoodEntry) -> Unit = {}, private val log: (String) -> Unit = {}, private val work: CoroutineContext = Dispatchers.Default) {
    suspend fun mood(robot: RobotLink): Mood = estimate { robot.captureFrames(frameCount, timeout) }.mood

    suspend fun estimate(capture: suspend () -> List<ByteArray>): MoodEstimate {
        val started = TimeSource.Monotonic.markNow()
        val estimate = try {
            val frames = capture()
            withContext(work) { estimator.estimate(frames) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MoodEstimate.neutral(0, 0, "Mood failed: ${e.message ?: e::class.simpleName}")
        }
        val entry = MoodEntry(System.currentTimeMillis(), started.elapsedNow().inWholeMilliseconds, estimate)
        log("Mood ${estimate.mood.wireName} in ${entry.tookMs} ms, ${estimate.faces}/${estimate.frames} faces, probabilities ${estimate.probabilities}" + estimate.fallback?.let { ", neutral because: $it" }.orEmpty())
        onEstimate(entry)
        return estimate
    }

    companion object {
        const val FRAME_COUNT = 5
        val TIMEOUT = 10.seconds
    }
}
