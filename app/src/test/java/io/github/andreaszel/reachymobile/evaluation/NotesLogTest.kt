package io.github.andreaszel.reachymobile.evaluation

import io.github.andreaszel.reachymobile.stt.AudioSpan
import io.github.andreaszel.reachymobile.stt.StreamConfig
import io.github.andreaszel.reachymobile.stt.StreamSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotesLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val summary = StreamSummary(620_000, 14, 52, 1, true, listOf(AudioSpan(61_000, 61_400), AudioSpan(125_000, 127_300)))
    private val heard = NotesRun(0, "notes-2026-12-06_10-00-00.md", "el-GR", StreamConfig(), 0, summary, null)
    private val failed = NotesRun(0, "notes-2026-12-06_11-00-00.md", "en-US", StreamConfig(), 1_500, null, "3 recognizer errors in a row at 00:12, last: SERVER (4)")

    @Test
    fun writesCoverageAndFailures() {
        val file = File(folder.root, "evaluation/notes.csv")
        val log = NotesLog(file)
        log.append(heard)
        log.append(failed)
        val lines = file.readLines(Charsets.UTF_8)
        assertEquals(3, lines.size)
        assertEquals(NotesLog.HEADER, lines[0])
        assertTrue(lines[1], lines[1].endsWith(",notes-2026-12-06_10-00-00.md,el-GR,SEGMENTED,1000,620000,0,14,52,1,true,2700,2,2300,01:01+400 02:05+2300,"))
        assertTrue(lines[2], lines[2].endsWith(",notes-2026-12-06_11-00-00.md,en-US,SEGMENTED,1000,,1500,,,,,,,,,\"3 recognizer errors in a row at 00:12, last: SERVER (4)\""))
    }

    @Test
    fun fullCoverageHasZeroGap() {
        val row = NotesLog.row(heard.copy(summary = summary.copy(uncovered = emptyList())))
        assertTrue(row, row.endsWith(",0,0,0,,"))
    }
}
