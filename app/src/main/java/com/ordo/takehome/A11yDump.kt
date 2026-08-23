package com.ordo.takehome

import android.content.Context
import java.io.File

data class A11yScreenMeta(
    val id: String,
    val shortTitle: String,
    val filename: String,
    val explain: String,
)

object A11yDump {
    const val SCREEN_SETTINGS = "settings"
    const val SCREEN_CONNECTIONS = "connections"
    const val SCREEN_AFTER_TAP = "after_tap"
    const val SCREEN_BLUETOOTH = "bluetooth"

    private val allScreens = listOf(
        A11yScreenMeta(
            id = SCREEN_BLUETOOTH,
            shortTitle = "Bluetooth",
            filename = "a11y-tree-bluetooth.txt",
            explain = "Target page. Should show Bluetooth title, switch, and Available devices.",
        ),
        A11yScreenMeta(
            id = SCREEN_CONNECTIONS,
            shortTitle = "Connections",
            filename = "a11y-tree-connections.txt",
            explain = "One UI Connections page. Wi-Fi / Bluetooth rows — we tap the Bluetooth row, not the tiny switch.",
        ),
        A11yScreenMeta(
            id = SCREEN_SETTINGS,
            shortTitle = "Settings",
            filename = "a11y-tree-settings.txt",
            explain = "Settings home. On Galaxy, Bluetooth is usually under Connections, not here.",
        ),
        A11yScreenMeta(
            id = SCREEN_AFTER_TAP,
            shortTitle = "After tap",
            filename = "a11y-tree-after-tap.txt",
            explain = "First snapshot after tapping Bluetooth. May be a Samsung tip popup instead of the real page.",
        ),
    )

    fun dir(context: Context): File = File(context.filesDir, "results").also { it.mkdirs() }

    fun availableScreens(context: Context): List<A11yScreenMeta> {
        val d = dir(context)
        return allScreens.filter { File(d, it.filename).exists() }
    }

    fun readScreen(context: Context, filename: String): String? {
        val f = File(dir(context), filename)
        return f.takeIf { it.exists() }?.readText()
    }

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
            for (screen in allScreens) {
                val f = File(dir, screen.filename)
                if (!f.exists()) continue
                appendLine("=== ${screen.shortTitle} ===")
                appendLine(screen.explain)
                appendLine(f.readText())
            }
            if (!contains("===")) append("No dump yet. Run the Part B demo first.")
        }
    }

    fun hasDump(context: Context): Boolean = availableScreens(context).isNotEmpty()
}
