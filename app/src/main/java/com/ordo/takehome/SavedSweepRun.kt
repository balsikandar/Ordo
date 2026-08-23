package com.ordo.takehome

import org.json.JSONArray
import org.json.JSONObject

data class SavedSweepSlot(
    val modelId: String,
    val modelFamily: String,
    val quant: String,
    val title: String,
    val shortTtftMs: Long?,
    val shortDecodeTps: Double?,
    val shortPrefillTps: Double?,
    val shortPssKb: Int?,
    val shortTotalMs: Long?,
    val longTtftMs: Long?,
    val longPrefillTps: Double?,
    val longDecodeTps: Double?,
    val longPssKb: Int?,
    val longTotalMs: Long?,
    val loadMs: Long?,
    val error: String?,
)

data class SavedSweepRun(
    val id: String,
    val wallIso: String,
    val prompt: String,
    val elapsedTotalMs: Long,
    val deviceLine: String,
    val slots: List<SavedSweepSlot>,
) {
    fun shortDecodeByModelId(): Map<String, Double> =
        slots.mapNotNull { s -> s.shortDecodeTps?.let { s.modelId to it } }.toMap()

    fun longTtftSecByModelId(): Map<String, Double> =
        slots.mapNotNull { s -> s.longTtftMs?.let { s.modelId to it / 1000.0 } }.toMap()
}

object SweepHistoryStore {
    private const val MAX_RUNS = 10

    private fun file(context: android.content.Context): java.io.File =
        java.io.File(context.filesDir, "results/sweep-history.json").also {
            it.parentFile?.mkdirs()
        }

    fun save(context: android.content.Context, run: SavedSweepRun) {
        val list = load(context).toMutableList()
        list.add(0, run)
        while (list.size > MAX_RUNS) {
            list.removeAt(list.lastIndex)
        }
        file(context).writeText(encode(list))
    }

    fun load(context: android.content.Context): List<SavedSweepRun> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        return runCatching { decode(f.readText()) }.getOrElse { emptyList() }
    }

    fun fromSweepUi(prompt: String, elapsedMs: Long, deviceLine: String, slots: List<SweepSlot>): SavedSweepRun {
        return SavedSweepRun(
            id = System.currentTimeMillis().toString(),
            wallIso = RunLog.isoNow(),
            prompt = prompt,
            elapsedTotalMs = elapsedMs,
            deviceLine = deviceLine,
            slots = slots.map { slot ->
                val model = runCatching { BenchModels.byId(slot.modelId) }.getOrNull()
                SavedSweepSlot(
                    modelId = slot.modelId,
                    modelFamily = model?.family ?: slot.title,
                    quant = model?.quant ?: "",
                    title = slot.title,
                    shortTtftMs = slot.shortRecord?.ttftMs,
                    shortPrefillTps = slot.shortRecord?.prefillTpsEst,
                    shortDecodeTps = slot.shortRecord?.decodeTps,
                    shortPssKb = slot.shortRecord?.pssKb,
                    shortTotalMs = slot.shortRecord?.totalMs,
                    longTtftMs = slot.longRecord?.ttftMs,
                    longPrefillTps = slot.longRecord?.prefillTpsEst,
                    longDecodeTps = slot.longRecord?.decodeTps,
                    longPssKb = slot.longRecord?.pssKb,
                    longTotalMs = slot.longRecord?.totalMs,
                    loadMs = slot.shortRecord?.loadMs ?: slot.longRecord?.loadMs,
                    error = slot.error,
                )
            },
        )
    }

    private fun encode(runs: List<SavedSweepRun>): String {
        val root = JSONArray()
        for (run in runs) {
            root.put(
                JSONObject().apply {
                    put("id", run.id)
                    put("wallIso", run.wallIso)
                    put("prompt", run.prompt)
                    put("elapsedTotalMs", run.elapsedTotalMs)
                    put("deviceLine", run.deviceLine)
                    put("slots", JSONArray().apply {
                        for (s in run.slots) {
                            put(
                                JSONObject().apply {
                                    put("modelId", s.modelId)
                                    put("modelFamily", s.modelFamily)
                                    put("quant", s.quant)
                                    put("title", s.title)
                                    s.shortTtftMs?.let { put("shortTtftMs", it) }
                                    s.shortPrefillTps?.let { put("shortPrefillTps", it) }
                                    s.shortDecodeTps?.let { put("shortDecodeTps", it) }
                                    s.shortPssKb?.let { put("shortPssKb", it) }
                                    s.shortTotalMs?.let { put("shortTotalMs", it) }
                                    s.longTtftMs?.let { put("longTtftMs", it) }
                                    s.longPrefillTps?.let { put("longPrefillTps", it) }
                                    s.longDecodeTps?.let { put("longDecodeTps", it) }
                                    s.longPssKb?.let { put("longPssKb", it) }
                                    s.longTotalMs?.let { put("longTotalMs", it) }
                                    s.loadMs?.let { put("loadMs", it) }
                                    if (s.error != null) put("error", s.error)
                                },
                            )
                        }
                    })
                },
            )
        }
        return root.toString(2)
    }

    private fun decode(json: String): List<SavedSweepRun> {
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val slotsArr = o.getJSONArray("slots")
                val slots = buildList {
                    for (j in 0 until slotsArr.length()) {
                        val s = slotsArr.getJSONObject(j)
                        add(
                            SavedSweepSlot(
                                modelId = s.getString("modelId"),
                                modelFamily = s.getString("modelFamily"),
                                quant = s.getString("quant"),
                                title = s.getString("title"),
                                shortTtftMs = s.optLongOrNull("shortTtftMs"),
                                shortPrefillTps = s.optDoubleOrNull("shortPrefillTps"),
                                shortDecodeTps = s.optDoubleOrNull("shortDecodeTps"),
                                shortPssKb = s.optIntOrNull("shortPssKb"),
                                shortTotalMs = s.optLongOrNull("shortTotalMs"),
                                longTtftMs = s.optLongOrNull("longTtftMs"),
                                longPrefillTps = s.optDoubleOrNull("longPrefillTps"),
                                longDecodeTps = s.optDoubleOrNull("longDecodeTps"),
                                longPssKb = s.optIntOrNull("longPssKb"),
                                longTotalMs = s.optLongOrNull("longTotalMs"),
                                loadMs = s.optLongOrNull("loadMs"),
                                error = s.optString("error").takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                }
                add(
                    SavedSweepRun(
                        id = o.getString("id"),
                        wallIso = o.getString("wallIso"),
                        prompt = o.getString("prompt"),
                        elapsedTotalMs = o.getLong("elapsedTotalMs"),
                        deviceLine = o.optString("deviceLine"),
                        slots = slots,
                    ),
                )
            }
        }
    }

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key) else null

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null
}
