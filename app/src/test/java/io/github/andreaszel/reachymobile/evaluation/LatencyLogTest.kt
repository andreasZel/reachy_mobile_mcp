package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.mood.Mood
import io.github.andreaszel.reachymobile.router.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LatencyLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val music = CommandTiming(0, 2000, "el-GR", "πρότεινέ μου ένα \"καλό\", τραγούδι", Route.PLAY_MUSIC, Mood.POSITIVE, 3100, 1, 850, 40, 4000, null)
    private val failed = CommandTiming(0, 1000, null, null, null, null, 5200, null, null, null, 5210, "el-GR: no speech recognized")

    @Test
    fun writesHeaderOnceAndQuotesText() {
        val file = File(folder.root, "evaluation/latency.csv")
        val log = LatencyLog(file)
        log.append(music)
        log.append(failed)
        val lines = file.readLines(Charsets.UTF_8)
        assertEquals(3, lines.size)
        assertEquals(LatencyLog.HEADER, lines[0])
        assertTrue(lines[1], lines[1].endsWith(",2000,el-GR,\"πρότεινέ μου ένα \"\"καλό\"\", τραγούδι\",PLAY_MUSIC,positive,3100,1,850,40,4000,"))
        assertTrue(lines[2], lines[2].endsWith(",1000,,,,,5200,,,,5210,el-GR: no speech recognized"))
    }
}
