package io.github.andreaszel.reachymobile.mood

enum class Mood(val wireName: String) {
    POSITIVE("positive"),
    NEUTRAL("neutral"),
    NEGATIVE("negative");

    companion object {
        fun fromWire(value: String): Mood? = entries.firstOrNull { it.wireName == value }
    }
}
