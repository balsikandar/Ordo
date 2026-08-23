package com.ordo.takehome

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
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
 * Part 2: accessibility demos — Settings/Bluetooth, Instagram/Reels, Calculator sum.
 */
class OrdoA11yService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private var activeFlow: A11yDemoFlow? = null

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
        activeFlow = A11yDemoFlow.fromCmd(cmd)
        main.postDelayed({ runCommand(cmd) }, 900)
    }

    private fun runCommand(cmd: String) {
        try {
            when (cmd) {
                A11yDemoFlow.SETTINGS_BT.cmd -> dumpSettingsThenTap()
                A11yDemoFlow.INSTAGRAM_REELS.cmd -> runInstagramReels()
                A11yDemoFlow.CALCULATOR_SUM.cmd -> runCalculatorSum()
                else -> finish("unknown demo $cmd")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "a11y cmd failed", t)
            finish("FAILED: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun postStep(delayMs: Long, block: () -> Unit) {
        main.postDelayed(block, delayMs)
    }

    // --- Settings → Bluetooth (original demo) ---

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
            postStep(1400) { afterBluetoothTap() }
            return
        }
        val connections = findRowNotSwitch(root, "Connections")
            ?: findRowNotSwitch(root, "Connected devices")
        if (connections != null) {
            click(connections)
            logStep("Bluetooth not on Settings home; tapped Connections")
            postStep(1400) { dumpConnectionsThenTapBt() }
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
        postStep(1400) { afterBluetoothTap() }
    }

    private fun afterBluetoothTap() {
        val root = rootInActiveWindow ?: return finish("lost window after Bluetooth tap")
        val first = dumpTree(root)
        writeDump("a11y-tree-after-tap.txt", first)
        if (first.contains("sem_tip_popup") || first.contains("Check Bluetooth tips")) {
            logStep("Samsung tip overlay stole the window; BACK to dismiss")
            performGlobalAction(GLOBAL_ACTION_BACK)
            postStep(900) { dumpBluetoothPage() }
            return
        }
        writeDump("a11y-tree-bluetooth.txt", first)
        logStep("dumped Bluetooth page")
        finish("Settings → Bluetooth done. Trees in files/results/a11y-tree-*.txt")
    }

    private fun dumpBluetoothPage() {
        val root = rootInActiveWindow ?: return finish("lost window after dismissing tip")
        writeDump("a11y-tree-bluetooth.txt", dumpTree(root))
        logStep("dumped Bluetooth page after dismissing tip")
        finish("Settings → Bluetooth done (dismissed Samsung tip).")
    }

    // --- Home → Instagram → Reels ---

    private fun runInstagramReels() {
        logStep("pressing Home")
        performGlobalAction(GLOBAL_ACTION_HOME)
        postStep(900) {
            if (!launchApp(PKG_INSTAGRAM)) {
                finish("Instagram ($PKG_INSTAGRAM) is not installed on this phone.")
                return@postStep
            }
            logStep("launched Instagram")
            postStep(2200) { onInstagramHome() }
        }
    }

    private fun onInstagramHome() {
        val root = rootInActiveWindow ?: return finish("lost window after launching Instagram")
        writeDump("a11y-tree-ig-home.txt", dumpTree(root))
        logStep("dumped Instagram home")
        dismissOverlay(root, listOf("Not now", "Not Now", "Skip", "Cancel"))
        val reels = findClickableByLabels(root, listOf("Reels", "Reel"))
            ?: findNodeContainingId(root, "reels")
        if (reels == null) {
            finish("Reels tab not found — see a11y-tree-ig-home.txt (logged out?)")
            return
        }
        click(reels)
        logStep("tapped Reels tab")
        postStep(1800) { onInstagramReels() }
    }

    private fun onInstagramReels() {
        val root = rootInActiveWindow ?: return finish("lost window on Reels")
        writeDump("a11y-tree-ig-reels.txt", dumpTree(root))
        logStep("dumped Instagram Reels")
        finish("Instagram Reels open. Trees in files/results/a11y-tree-ig-*.txt")
    }

    // --- Calculator 100 + 102 ---

    private fun runCalculatorSum() {
        val pkg = CALC_PACKAGES.firstOrNull { launchApp(it) }
        if (pkg == null) {
            finish("No calculator app found (tried Samsung + Google).")
            return
        }
        logStep("launched calculator ($pkg)")
        postStep(1200) {
            val root = rootInActiveWindow ?: return@postStep finish("calculator window missing")
            writeDump("a11y-tree-calc-open.txt", dumpTree(root))
            logStep("dumped calculator keypad")
            tapCalcSequence(0)
        }
    }

    private val calcKeyLabels = listOf(
        listOf("1"),
        listOf("0"),
        listOf("0"),
        listOf("+", "Plus", "Add"),
        listOf("1"),
        listOf("0"),
        listOf("2"),
        listOf("=", "Equals"),
    )

    private fun tapCalcSequence(index: Int) {
        if (index >= calcKeyLabels.size) {
            postStep(500) {
                val root = rootInActiveWindow ?: return@postStep finish("lost calculator after =")
                val dump = dumpTree(root)
                writeDump("a11y-tree-calc-result.txt", dump)
                val ok = dump.contains("202")
                logStep("dumped result; 202 visible=$ok")
                finish(
                    if (ok) "Calculator: 100 + 102 = 202. Trees in files/results/a11y-tree-calc-*.txt"
                    else "Calculator finished but 202 not found in tree — see a11y-tree-calc-result.txt",
                )
            }
            return
        }
        val root = rootInActiveWindow ?: return finish("lost calculator mid-sequence")
        val labels = calcKeyLabels[index]
        val key = findClickableByLabels(root, labels)
        if (key == null) {
            finish("Calculator key ${labels.first()} not found at step ${index + 1}")
            return
        }
        click(key)
        logStep("tapped ${labels.first()}")
        postStep(380) { tapCalcSequence(index + 1) }
    }

    // --- Shared helpers ---

    private fun finish(message: String) {
        lastResult = message
        logStep(message)
        pending.set(null)
        running = false
        activeFlow = null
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
        File(resultsDir(), "a11y-log.txt").appendText("${isoNow()}  $msg\n")
    }

    private fun resultsDir(): File = File(filesDir, "results").also { it.mkdirs() }

    private fun launchApp(packageName: String): Boolean {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(launch)
        return true
    }

    private fun dismissOverlay(root: AccessibilityNodeInfo, labels: List<String>) {
        for (label in labels) {
            findClickableByLabels(root, listOf(label))?.let {
                click(it)
                logStep("dismissed overlay: $label")
                return
            }
        }
    }

    private fun findClickableByLabels(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            findClickableByLabel(root, label)?.let { return it }
        }
        return null
    }

    private fun findClickableByLabel(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        val matches = root.findAccessibilityNodeInfosByText(label) ?: emptyList()
        for (n in matches) {
            val text = n.text?.toString().orEmpty()
            val desc = n.contentDescription?.toString().orEmpty()
            if (!text.equals(label, ignoreCase = true) && !desc.equals(label, ignoreCase = true)) continue
            clickableAncestor(n)?.let { return it }
        }
        return walkForContentDescription(root, label)
    }

    private fun walkForContentDescription(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString().orEmpty()
        if (desc.equals(label, ignoreCase = true)) {
            clickableAncestor(node)?.let { return it }
            if (node.isClickable) return node
        }
        for (i in 0 until node.childCount) {
            walkForContentDescription(node.getChild(i), label)?.let { return it }
        }
        return null
    }

    private fun findNodeContainingId(root: AccessibilityNodeInfo, needle: String): AccessibilityNodeInfo? {
        return walkForViewId(root, needle)
    }

    private fun walkForViewId(node: AccessibilityNodeInfo?, needle: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val id = node.viewIdResourceName.orEmpty()
        if (id.contains(needle, ignoreCase = true)) {
            if (node.isClickable) return node
            clickableAncestor(node)?.let { return it }
        }
        for (i in 0 until node.childCount) {
            walkForViewId(node.getChild(i), needle)?.let { return it }
        }
        return null
    }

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

    companion object {
        private const val TAG = "OrdoA11y"
        private const val PKG_INSTAGRAM = "com.instagram.android"
        private val CALC_PACKAGES = listOf(
            "com.sec.android.app.popupcalculator",
            "com.samsung.android.calculator",
            "com.google.android.calculator",
        )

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

        fun request(flow: A11yDemoFlow) {
            pending.set(flow.cmd)
            running = false
            instance?.maybeRunPending()
        }

        @Deprecated("Use request(A11yDemoFlow.SETTINGS_BT)", ReplaceWith("request(A11yDemoFlow.SETTINGS_BT)"))
        fun requestSettingsBluetooth() = request(A11yDemoFlow.SETTINGS_BT)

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
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            sb.append("  ".repeat(depth))
                .append(node.className?.toString()?.substringAfterLast('.'))
                .append("  click=").append(node.isClickable)
                .append("  bounds=[")
                .append(bounds.left).append(',').append(bounds.top).append(',')
                .append(bounds.right).append(',').append(bounds.bottom)
                .append("]  ")
                .append(label)
                .append('\n')
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1, sb)
            }
        }
    }
}
