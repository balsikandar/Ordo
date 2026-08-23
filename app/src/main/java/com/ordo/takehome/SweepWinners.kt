package com.ordo.takehome

data class MetricWinner(
    val testLabel: String,
    val modelLabel: String,
    val quant: String,
    val valueText: String,
    val direction: WinnerDirection,
)

enum class WinnerDirection {
    HigherIsBetter,
    LowerIsBetter,
}

object SweepWinners {
    fun fromHistory(history: List<SavedSweepRun>): List<MetricWinner> {
        if (history.isEmpty()) return emptyList()
        return pickAll(modelAverages(history))
    }

    fun fromRun(run: SavedSweepRun): List<MetricWinner> =
        pickAll(modelAveragesFromSlots(run.slots))

    fun formatSummary(history: List<SavedSweepRun>): String {
        val winners = fromHistory(history)
        if (winners.isEmpty()) return ""
        return buildString {
            appendLine(getIntro(history.size))
            appendLine()
            append(formatWinnerLines(winners, suffix = " avg"))
            appendLine()
            append("Different tests crown different models — Q4 is not always slowest, Q8 not always fastest.")
        }.trimEnd()
    }

    fun formatRunSummary(run: SavedSweepRun): String {
        val winners = fromRun(run)
        if (winners.isEmpty()) return ""
        return buildString {
            appendLine("Winners this run:")
            append(formatWinnerLines(winners))
        }.trimEnd()
    }

    fun getIntro(runCount: Int): String =
        "Winners across your last $runCount saved sweep${if (runCount == 1) "" else "s"} (values averaged per model+quant):"

    private fun formatWinnerLines(winners: List<MetricWinner>, suffix: String = ""): String =
        buildString {
            for (winner in winners) {
                append("• ")
                append(winner.testLabel)
                append(": ")
                append(winner.modelLabel)
                append(" (")
                append(winner.quant)
                append(") — ")
                append(winner.valueText)
                append(suffix)
                appendLine()
            }
        }.trimEnd()

    private fun pickAll(avgs: List<ModelAverages>): List<MetricWinner> = buildList {
        pickLower(avgs, "Load into engine", { it.loadMs }) { "${it.toLong()} ms" }?.let(::add)
        pickLower(avgs, "Short prompt · TTFT", { it.shortTtftMs }) { "${it.toLong()} ms" }?.let(::add)
        pickHigher(avgs, "Short prompt · prefill", { it.shortPrefillTps }) { "%.1f tok/s".format(it) }?.let(::add)
        pickHigher(avgs, "Short prompt · decode", { it.shortDecodeTps }) { "%.1f tok/s".format(it) }?.let(::add)
        pickLower(avgs, "Short prompt · peak RAM", { it.shortPssKb }) { "${it.toLong()} MB" }?.let(::add)
        pickLower(avgs, "Long prompt · TTFT", { it.longTtftMs }) {
            if (it >= 1000) "%.2f s".format(it / 1000.0) else "${it.toLong()} ms"
        }?.let(::add)
        pickHigher(avgs, "Long prompt · prefill", { it.longPrefillTps }) { "%.1f tok/s".format(it) }?.let(::add)
        pickHigher(avgs, "Long prompt · decode", { it.longDecodeTps }) { "%.1f tok/s".format(it) }?.let(::add)
    }

    private data class ModelAverages(
        val modelId: String,
        val modelLabel: String,
        val quant: String,
        val loadMs: Double?,
        val shortTtftMs: Double?,
        val shortPrefillTps: Double?,
        val shortDecodeTps: Double?,
        val shortPssKb: Double?,
        val longTtftMs: Double?,
        val longPrefillTps: Double?,
        val longDecodeTps: Double?,
    )

    private fun modelAveragesFromSlots(slots: List<SavedSweepSlot>): List<ModelAverages> =
        slots.map { slot ->
            ModelAverages(
                modelId = slot.modelId,
                modelLabel = slot.title.replace("  ·  ", " · "),
                quant = slot.quant,
                loadMs = slot.loadMs?.toDouble(),
                shortTtftMs = slot.shortTtftMs?.toDouble(),
                shortPrefillTps = slot.shortPrefillTps,
                shortDecodeTps = slot.shortDecodeTps,
                shortPssKb = slot.shortPssKb?.div(1024)?.toDouble(),
                longTtftMs = slot.longTtftMs?.toDouble(),
                longPrefillTps = slot.longPrefillTps,
                longDecodeTps = slot.longDecodeTps,
            )
        }

    private fun modelAverages(history: List<SavedSweepRun>): List<ModelAverages> {
        return BenchModels.all.map { model ->
            val slots = history.mapNotNull { run ->
                run.slots.firstOrNull { it.modelId == model.id }
            }
            ModelAverages(
                modelId = model.id,
                modelLabel = model.title.replace("  ·  ", " · "),
                quant = model.quant,
                loadMs = average(slots) { it.loadMs?.toDouble() },
                shortTtftMs = average(slots) { it.shortTtftMs?.toDouble() },
                shortPrefillTps = average(slots) { it.shortPrefillTps },
                shortDecodeTps = average(slots) { it.shortDecodeTps },
                shortPssKb = average(slots) { it.shortPssKb?.div(1024)?.toDouble() },
                longTtftMs = average(slots) { it.longTtftMs?.toDouble() },
                longPrefillTps = average(slots) { it.longPrefillTps },
                longDecodeTps = average(slots) { it.longDecodeTps },
            )
        }
    }

    private fun average(slots: List<SavedSweepSlot>, pick: (SavedSweepSlot) -> Double?): Double? {
        val values = slots.mapNotNull(pick)
        return if (values.isEmpty()) null else values.average()
    }

    private fun pickHigher(
        avgs: List<ModelAverages>,
        testLabel: String,
        pick: (ModelAverages) -> Double?,
        format: (Double) -> String,
    ): MetricWinner? = pickBest(avgs, testLabel, higherBetter = true, pick, format)

    private fun pickLower(
        avgs: List<ModelAverages>,
        testLabel: String,
        pick: (ModelAverages) -> Double?,
        format: (Double) -> String,
    ): MetricWinner? = pickBest(avgs, testLabel, higherBetter = false, pick, format)

    private fun pickBest(
        avgs: List<ModelAverages>,
        testLabel: String,
        higherBetter: Boolean,
        pick: (ModelAverages) -> Double?,
        format: (Double) -> String,
    ): MetricWinner? {
        val ranked = avgs.mapNotNull { avg ->
            pick(avg)?.let { value -> avg to value }
        }
        if (ranked.isEmpty()) return null
        val best = ranked.maxByOrNull { (_, value) -> if (higherBetter) value else -value } ?: return null
        return MetricWinner(
            testLabel = testLabel,
            modelLabel = best.first.modelLabel,
            quant = best.first.quant,
            valueText = format(best.second),
            direction = if (higherBetter) WinnerDirection.HigherIsBetter else WinnerDirection.LowerIsBetter,
        )
    }
}
