package com.ordo.takehome

import android.content.Context
import java.io.File

object A11yDump {
    fun dir(context: Context): File = File(context.filesDir, "results").also { it.mkdirs() }

    fun format(context: Context): String {
        val dir = dir(context)
        return buildString {
            appendLine("In plain English")
            appendLine("Each block below is a snapshot of what was on screen. Every line is one thing the helper could see or tap — a title, a button, a switch. Personal details that were visible (account name, Wi-Fi name, phone Bluetooth name) will appear here. That is expected, and why the permission is serious.")
            appendLine()
            val log = File(dir, "a11y-log.txt")
            if (log.exists()) {
                appendLine("=== step-by-step log ===")
                append(log.readText())
                appendLine()
            }
            fun add(title: String, explain: String, name: String) {
                val f = File(dir, name)
                if (!f.exists()) return
                appendLine("=== $title ===")
                appendLine(explain)
                appendLine(f.readText())
            }
            add(
                "Bluetooth page (what we wanted)",
                "This should say Bluetooth at the top. “Available devices” = searching for headphones. The switch is On or Off.",
                "a11y-tree-bluetooth.txt",
            )
            add(
                "Right after the tap",
                "Sometimes Samsung shows a tip popup first. If this looks like “Check Bluetooth tips,” that is the popup, not the real page.",
                "a11y-tree-after-tap.txt",
            )
            add(
                "Connections",
                "The page under Settings. Wi-Fi / Bluetooth / NFC rows. We tap the Bluetooth row, not the tiny switch.",
                "a11y-tree-connections.txt",
            )
            add(
                "Settings home",
                "The first Settings page. Bluetooth is usually not here on a Galaxy. The top row may be your Samsung account name.",
                "a11y-tree-settings.txt",
            )
            if (!contains("===")) append("No dump yet. Run the Part B demo first.")
        }
    }

    fun hasDump(context: Context): Boolean {
        val dir = dir(context)
        return File(dir, "a11y-tree-bluetooth.txt").exists() ||
            File(dir, "a11y-tree-settings.txt").exists()
    }
}
