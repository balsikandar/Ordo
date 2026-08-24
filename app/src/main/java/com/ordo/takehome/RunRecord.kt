package com.ordo.takehome

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager
import android.os.Process

data class RunRecord(
    val wallIso: String,
    val condition: String,
    val model: String,
    val loadMs: Long?,
    val promptChars: Int,
    val promptTokensEst: Int,
    val outputTokens: Int,
    val ttftMs: Long?,
    val totalMs: Long,
    val prefillTpsEst: Double?,
    val decodeTps: Double?,
    val rssKb: Int,
    val pssKb: Int,
    val availRamMb: Long,
    val batteryPct: Int?,
    val chargeCounterUah: Long?,
    val outputPreview: String,
) {
    fun toTsv(): String = listOf(
        wallIso,
        condition,
        model,
        loadMs?.toString().orEmpty(),
        promptChars,
        promptTokensEst,
        outputTokens,
        ttftMs?.toString().orEmpty(),
        totalMs,
        prefillTpsEst?.let { "%.2f".format(it) }.orEmpty(),
        decodeTps?.let { "%.2f".format(it) }.orEmpty(),
        rssKb,
        pssKb,
        availRamMb,
        batteryPct?.toString().orEmpty(),
        chargeCounterUah?.toString().orEmpty(),
        outputPreview.replace('\t', ' ').replace('\n', ' '),
    ).joinToString("\t")

    fun toReadable(): String = buildString {
        appendLine("[$wallIso] $condition")
        appendLine("  model=$model  loadMs=${loadMs ?: "-"}")
        appendLine("  promptChars=$promptChars  promptTokEst=$promptTokensEst  outTokens=$outputTokens")
        appendLine("  TTFT=${ttftMs ?: "-"} ms  total=$totalMs ms")
        appendLine("  prefill≈${prefillTpsEst?.let { "%.1f".format(it) } ?: "-"} tok/s  decode≈${decodeTps?.let { "%.1f".format(it) } ?: "-"} tok/s")
        appendLine("  RSS=${rssKb}KB  PSS=${pssKb}KB  availRAM=${availRamMb}MB  battery=${batteryPct ?: "-"}%")
        appendLine("  preview=${outputPreview.take(180)}")
        appendLine()
    }

    companion object {
        const val TSV_HEADER =
            "wall_iso\tcondition\tmodel\tload_ms\tprompt_chars\tprompt_tok_est\tout_tokens\tttft_ms\ttotal_ms\tprefill_tps_est\tdecode_tps\trss_kb\tpss_kb\tavail_ram_mb\tbattery_pct\tcharge_uah\tpreview"
    }
}

object ProcessMetrics {
    fun snapshot(context: Context): Triple<Int, Int, Long> {
        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val sys = ActivityManager.MemoryInfo()
        am.getMemoryInfo(sys)
        val pidMem = am.getProcessMemoryInfo(intArrayOf(Process.myPid())).firstOrNull()
        val rss = pidMem?.totalPss ?: memInfo.totalPss
        return Triple(memInfo.totalPrivateDirty + memInfo.totalSharedDirty, rss, sys.availMem / (1024 * 1024))
    }

    fun batteryPct(context: Context): Int? {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct.takeIf { it in 0..100 }
    }

    fun chargeCounterUah(context: Context): Long? {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val n = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        return n.toLong().takeIf { it > 0 }
    }

    fun isCharging(context: Context): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    fun powerSave(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isPowerSaveMode
    }

    fun snapshotLine(context: Context): String {
        val (rss, pss, avail) = snapshot(context)
        val pct = batteryPct(context)
        val uah = chargeCounterUah(context)
        return "battery=${pct ?: "-"}% charging=${isCharging(context)} uAh=${uah ?: "-"} " +
            "powerSave=${powerSave(context)} PSS=${pss}KB availRAM=${avail}MB RSS=${rss}KB"
    }
}
