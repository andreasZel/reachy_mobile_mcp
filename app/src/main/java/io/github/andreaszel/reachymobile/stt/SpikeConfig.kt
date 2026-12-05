package io.github.andreaszel.reachymobile.stt

data class SpikeConfig(val language: String = "el-GR", val onDevice: Boolean = true, val preferOffline: Boolean = false, val formatExtras: Boolean = true, val realTime: Boolean = true, val trailingSilence: Boolean = true, val segmented: Boolean = false)
