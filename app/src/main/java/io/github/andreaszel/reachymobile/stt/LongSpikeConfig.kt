package io.github.andreaszel.reachymobile.stt

enum class LongSpikeMode(val label: String) {
    SEGMENTED("Segmented"),
    RESTART_LIVE("Restart, live"),
    RESTART_BUFFERED("Restart, buffered")
}

// speed 0 writes a backlog as fast as the pipe takes it
enum class CatchUp(val label: String, val speed: Int) {
    PACED("1x", 1),
    DOUBLE("2x", 2),
    BURST("max", 0)
}

data class LongSpikeConfig(val language: String = "el-GR", val mode: LongSpikeMode = LongSpikeMode.SEGMENTED, val onDevice: Boolean = true, val overlapMs: Int = 500, val catchUp: CatchUp = CatchUp.PACED, val wordTiming: Boolean = true)
