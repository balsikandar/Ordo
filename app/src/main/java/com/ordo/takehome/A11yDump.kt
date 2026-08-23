package com.ordo.takehome

import android.content.Context
import java.io.File

data class A11yScreenMeta(
    val id: String,
    val flowId: String,
    val shortTitle: String,
    val filename: String,
    val explain: String,
)

object A11yDump {
    const val SCREEN_SETTINGS = "settings"
    const val SCREEN_CONNECTIONS = "connections"
    const val SCREEN_AFTER_TAP = "after_tap"
    const val SCREEN_BLUETOOTH = "bluetooth"
    const val SCREEN_IG_HOME = "ig_home"
    const val SCREEN_IG_REELS = "ig_reels"
    const val SCREEN_CALC_OPEN = "calc_open"
    const val SCREEN_CALC_RESULT = "calc_result"

    private val catalog = A11yDemoFlow.entries.flatMap { A11yDemoFlow.screens(it) }

    fun dir(context: Context): File = File(context.filesDir, "results").also { it.mkdirs() }

    fun availableScreens(context: Context): List<A11yScreenMeta> {
        val d = dir(context)
        return catalog.filter { File(d, it.filename).exists() }
    }

    fun availableFlows(context: Context): List<A11yDemoFlow> {
        val ids = availableScreens(context).map { it.flowId }.toSet()
        return A11yDemoFlow.entries.filter { it.cmd in ids }
    }

    fun screensForFlow(context: Context, flow: A11yDemoFlow): List<A11yScreenMeta> {
        val d = dir(context)
        return A11yDemoFlow.screens(flow).filter { File(d, it.filename).exists() }
    }

    fun readScreen(context: Context, filename: String): String? {
        val f = File(dir(context), filename)
        return f.takeIf { it.exists() }?.readText()
    }

    fun clearFlow(context: Context, flow: A11yDemoFlow) {
        val d = dir(context)
        for (screen in A11yDemoFlow.screens(flow)) {
            File(d, screen.filename).delete()
        }
    }

    fun appendLogHeader(context: Context, flow: A11yDemoFlow) {
        val log = File(dir(context), "a11y-log.txt")
        log.appendText("\n=== ${flow.title} ===\n")
    }

    fun format(context: Context): String {
        val dir = dir(context)
        return buildString {
            appendLine("In plain English")
            appendLine("Each block below is a snapshot of what was on screen. Every line is one thing the helper could see or tap.")
            appendLine()
            val log = File(dir, "a11y-log.txt")
            if (log.exists()) {
                appendLine("=== step-by-step log ===")
                append(log.readText())
                appendLine()
            }
            for (flow in availableFlows(context)) {
                appendLine("=== Demo: ${flow.title} ===")
                for (screen in screensForFlow(context, flow)) {
                    appendLine("--- ${screen.shortTitle} ---")
                    appendLine(screen.explain)
                    appendLine(File(dir, screen.filename).readText())
                    appendLine()
                }
            }
            if (!contains("---")) append("No dump yet. Run a Part B demo first.")
        }
    }

    fun hasDump(context: Context): Boolean = availableScreens(context).isNotEmpty()
}
