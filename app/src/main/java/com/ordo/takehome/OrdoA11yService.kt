package com.ordo.takehome

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/**
 * Part 2: dump Settings, tap Bluetooth (via Connections on One UI), dump the page.
 * Enable this service in system Accessibility settings first.
 */
class OrdoA11yService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 50
        } ?: serviceInfo
        instance = this
        Log.i(TAG, "service connected")
        maybeRunPending()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        maybeRunPending()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun maybeRunPending() {
        val cmd = pending.get() ?: return
        if (running) return
        running = true
        main.postDelayed({ runCommand(cmd) }, 900)
    }

    private fun runCommand(cmd: String) {
        try {
            when (cmd) {
                CMD_SETTINGS_BT -> dumpSettingsThenTap()
                else -> Log.w(TAG, "unknown cmd $cmd")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "a11y cmd failed", t)
            finish("FAILED: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun dumpSettingsThenTap() {
        val root = rootInActiveWindow
        if (root == null) {
            running = false
            lastResult = "no active window yet"
            return
        }
        val dump = dumpTree(root)
        writeDump("a11y-tree-settings.txt", dump)
        logStep("dumped Settings (${dump.lineSequence().count()} lines)")

        val btRow = findRowNotSwitch(root, "Bluetooth")
        if (btRow != null) {
            click(btRow)
            logStep("tapped Bluetooth on Settings home")
            main.postDelayed({ afterBluetoothTap() }, 1400)
            return
        }
        val connections = findRowNotSwitch(root, "Connections")
            ?: findRowNotSwitch(root, "Connected devices")
        if (connections != null) {
            click(connections)
            logStep("Bluetooth not on Settings home; tapped Connections")
            main.postDelayed({ dumpConnectionsThenTapBt() }, 1400)
            return
        }
        finish("neither Bluetooth nor Connections visible — see a11y-tree-settings.txt")
    }

    private fun dumpConnectionsThenTapBt() {
        val root = rootInActiveWindow ?: return finish("lost window after Connections")
        writeDump("a11y-tree-connections.txt", dumpTree(root))
        logStep("dumped Connections")
        val bluetooth = findRowNotSwitch(root, "Bluetooth")
        if (bluetooth == null) {
            finish("Connections opened but Bluetooth row not found")
            return
        }
        click(bluetooth)
        logStep("tapped Bluetooth row (not the switch)")
        main.postDelayed({ afterBluetoothTap() }, 1400)
    }

    private fun afterBluetoothTap() {
        var root = rootInActiveWindow ?: return finish("lost window after Bluetooth tap")
        val first = dumpTree(root)
        writeDump("a11y-tree-after-tap.txt", first)
        if (first.contains("sem_tip_popup") || first.contains("Check Bluetooth tips")) {
            logStep("Samsung tip overlay stole the window; BACK to dismiss")
            performGlobalAction(GLOBAL_ACTION_BACK)
            main.postDelayed({ dumpBluetoothPage() }, 900)
            return
        }
        writeDump("a11y-tree-bluetooth.txt", first)
        logStep("dumped Bluetooth page")
        finish("TAPPED Bluetooth. Trees written under files/results/a11y-*.txt")
    }

    private fun dumpBluetoothPage() {
        val root = rootInActiveWindow ?: return finish("lost window after dismissing tip")
        writeDump("a11y-tree-bluetooth.txt", dumpTree(root))
        logStep("dumped Bluetooth page after dismissing tip")
        finish("TAPPED Bluetooth (dismissed Samsung tip). Trees in files/results/a11y-*.txt")
    }

    private fun finish(message: String) {
        lastResult = message
        logStep(message)
        pending.set(null)
        running = false
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(MainActivity.EXTRA_SHOW_A11Y, true)
        }
        startActivity(launch)
    }

    private fun writeDump(name: String, text: String) {
        File(resultsDir(), name).writeText(text)
    }

    private fun logStep(msg: String) {
        Log.i(TAG, msg)
        val line = "${isoNow()}  $msg\n"
        File(resultsDir(), "a11y-log.txt").appendText(line)
    }

    private fun resultsDir(): File = File(filesDir, "results").also { it.mkdirs() }

    companion object {
        private const val TAG = "OrdoA11y"
        const val CMD_SETTINGS_BT = "settings_bt"
        private val pending = AtomicReference<String?>(null)
        @Volatile var instance: OrdoA11yService? = null
            private set
        @Volatile var lastResult: String = ""
            private set
        @Volatile private var running = false

        fun isEnabled(context: Context): Boolean {
            if (Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0,
                ) != 1
            ) {
                return false
            }
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val cn = ComponentName(context, OrdoA11yService::class.java)
            val flat = cn.flattenToString()
            val short = cn.flattenToShortString()
            return enabled.split(':').any { entry ->
                entry.equals(flat, ignoreCase = true) ||
                    entry.equals(short, ignoreCase = true) ||
                    entry.contains(context.packageName, ignoreCase = true) &&
                    entry.contains("OrdoA11yService", ignoreCase = true)
            }
        }

        fun requestSettingsBluetooth() {
            pending.set(CMD_SETTINGS_BT)
            running = false
            instance?.maybeRunPending()
        }

        fun dumpTree(node: AccessibilityNodeInfo?, depth: Int = 0): String {
            val sb = StringBuilder()
            walk(node, depth, sb)
            return sb.toString()
        }

        private fun isoNow(): String {
            val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
            return fmt.format(Date())
        }

        private fun walk(node: AccessibilityNodeInfo?, depth: Int, sb: StringBuilder) {
            if (node == null) return
            val label = listOfNotNull(
                node.text?.toString()?.takeIf { it.isNotBlank() },
                node.contentDescription?.toString()?.takeIf { it.isNotBlank() },
                node.viewIdResourceName,
            ).joinToString(" | ").ifBlank { "-" }
            sb.append("  ".repeat(depth))
                .append(node.className?.toString()?.substringAfterLast('.'))
                .append("  click=").append(node.isClickable)
                .append("  ").append(label)
                .append('\n')
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1, sb)
            }
        }

        /** Prefer the settings *row*, not the Bluetooth on/off Switch. */
        private fun findRowNotSwitch(root: AccessibilityNodeInfo, needle: String): AccessibilityNodeInfo? {
            val matches = root.findAccessibilityNodeInfosByText(needle) ?: return null
            val rows = mutableListOf<AccessibilityNodeInfo>()
            val switches = mutableListOf<AccessibilityNodeInfo>()
            for (n in matches) {
                val clickable = clickableAncestor(n) ?: continue
                val cls = clickable.className?.toString().orEmpty()
                if (cls.contains("Switch", ignoreCase = true)) switches += clickable
                else rows += clickable
            }
            return rows.firstOrNull() ?: switches.firstOrNull()
        }

        private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            var cur: AccessibilityNodeInfo? = node
            repeat(8) {
                val n = cur ?: return null
                if (n.isClickable) return n
                cur = n.parent
            }
            return null
        }

        private fun click(node: AccessibilityNodeInfo): Boolean {
            var cur: AccessibilityNodeInfo? = node
            repeat(8) {
                val n = cur ?: return false
                if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                cur = n.parent
            }
            return false
        }
    }
}
