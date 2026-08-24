package com.ordo.takehome

import android.content.Context
import java.io.File

class LabLog(context: Context) {

    private val dir = File(context.filesDir, "results").also { it.mkdirs() }
    val file: File = File(dir, "assignment-lab-log.txt")

    @Synchronized
    fun line(message: String) {
        if (!file.exists()) {
            file.writeText("Ordo assignment lab log\nstarted=${RunLog.isoNow()}\n\n")
        }
        file.appendText("${RunLog.isoNow()}  $message\n")
    }

    @Synchronized
    fun section(title: String) {
        line("")
        line("======== $title ========")
    }

    fun readAll(): String = if (file.exists()) file.readText() else "(no lab log yet — run a Home lab card first)\n"
}
