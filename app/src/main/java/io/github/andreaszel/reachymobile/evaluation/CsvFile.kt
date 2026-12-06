package io.github.andreaszel.reachymobile.evaluation

import java.io.File

// Appends UTF-8 CSV rows, writing the header to a new or empty file
class CsvFile(private val file: File, private val header: String) {
    @Synchronized
    fun append(values: List<Any?>) {
        file.parentFile?.mkdirs()
        if (!file.exists() || file.length() == 0L) file.writeText(header + "\n", Charsets.UTF_8)
        file.appendText(row(values) + "\n", Charsets.UTF_8)
    }

    companion object {
        fun row(values: List<Any?>): String = values.joinToString(",") { quote(it?.toString().orEmpty()) }

        private fun quote(value: String): String = if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }
}
