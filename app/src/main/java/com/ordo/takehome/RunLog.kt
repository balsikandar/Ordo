package com.ordo.takehome

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class RunLog(context: Context) {

    private val dir = File(context.filesDir, "results").also { it.mkdirs() }
    val file: File = File(dir, "bench-log.txt")
    val readableFile: File = File(dir, "bench-log-readable.txt")

    @Synchronized
    fun append(record: RunRecord) {
        if (!file.exists()) {
            file.writeText(RunRecord.TSV_HEADER + "\n")
        }
        file.appendText(record.toTsv() + "\n")
        readableFile.appendText(record.toReadable())
    }

    fun shareText(): String {
        val tsv = if (file.exists()) file.readText() else ""
        val readable = if (readableFile.exists()) readableFile.readText() else "(no runs yet)\n"
        return buildString {
            appendLine("Ordo on-device LLM bench log")
            appendLine("written=${isoNow()}")
            appendLine()
            appendLine("=== readable ===")
            append(readable)
            appendLine("=== tsv ===")
            append(tsv)
        }
    }

    companion object {
        fun isoNow(): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)
            fmt.timeZone = TimeZone.getDefault()
            return fmt.format(Date())
        }
    }
}
