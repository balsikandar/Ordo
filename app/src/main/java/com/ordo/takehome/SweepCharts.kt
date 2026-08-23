package com.ordo.takehome

import androidx.core.content.ContextCompat

object SweepCharts {
    fun barColor(context: android.content.Context, modelId: String): Int {
        val colorRes = when (modelId) {
            BenchModels.QWEN_Q4 -> R.color.chart_qwen_q4
            BenchModels.QWEN_Q8 -> R.color.chart_qwen_q8
            BenchModels.LLAMA_Q4 -> R.color.chart_llama_q4
            BenchModels.LLAMA_Q8 -> R.color.chart_llama_q8
            else -> R.color.green
        }
        return ContextCompat.getColor(context, colorRes)
    }

    fun decodeBars(context: android.content.Context, run: SavedSweepRun): List<BarEntry> {
        return run.slots.mapNotNull { slot ->
            slot.shortDecodeTps?.toFloat()?.let { value ->
                BarEntry(
                    label = slot.title.replace("  ·  ", "\n"),
                    value = value,
                    color = barColor(context, slot.modelId),
                )
            }
        }
    }

    fun longTtftBars(context: android.content.Context, run: SavedSweepRun): List<BarEntry> {
        return run.slots.mapNotNull { slot ->
            slot.longTtftMs?.let { ms ->
                BarEntry(
                    label = slot.title.replace("  ·  ", "\n"),
                    value = (ms / 1000f),
                    color = barColor(context, slot.modelId),
                )
            }
        }
    }

    fun decodeTrend(context: android.content.Context, history: List<SavedSweepRun>): List<TrendSeries> {
        val ordered = history.asReversed()
        return BenchModels.all.map { model ->
            TrendSeries(
                label = model.title,
                color = barColor(context, model.id),
                values = ordered.mapNotNull { run ->
                    run.slots.firstOrNull { it.modelId == model.id }?.shortDecodeTps?.toFloat()
                },
            )
        }.filter { it.values.size >= 2 }
    }

    fun avgDecodeBars(context: android.content.Context, history: List<SavedSweepRun>): List<BarEntry> =
        avgBars(context, history) { it.shortDecodeTps?.toFloat() }

    fun avgLongTtftBars(context: android.content.Context, history: List<SavedSweepRun>): List<BarEntry> =
        avgBars(context, history) { it.longTtftMs?.div(1000f)?.toFloat() }

    fun avgDecodeComparison(context: android.content.Context, history: List<SavedSweepRun>): List<BarGroup> =
        avgComparison(context, history) { it.shortDecodeTps?.toFloat() }

    fun avgLongTtftComparison(context: android.content.Context, history: List<SavedSweepRun>): List<BarGroup> =
        avgComparison(context, history) { it.longTtftMs?.div(1000f)?.toFloat() }

    fun avgLongPrefillComparison(context: android.content.Context, history: List<SavedSweepRun>): List<BarGroup> =
        avgComparison(context, history) { it.longPrefillTps?.toFloat() }

    private fun avgBars(
        context: android.content.Context,
        history: List<SavedSweepRun>,
        value: (SavedSweepSlot) -> Float?,
    ): List<BarEntry> {
        return BenchModels.all.mapNotNull { model ->
            val values = history.mapNotNull { run ->
                run.slots.firstOrNull { it.modelId == model.id }?.let(value)
            }
            if (values.isEmpty()) return@mapNotNull null
            BarEntry(
                label = model.title.replace("  ·  ", "\n"),
                value = values.average().toFloat(),
                color = barColor(context, model.id),
            )
        }
    }

    private fun avgComparison(
        context: android.content.Context,
        history: List<SavedSweepRun>,
        value: (SavedSweepSlot) -> Float?,
    ): List<BarGroup> {
        fun avgFor(modelId: String): Float? {
            val values = history.mapNotNull { run ->
                run.slots.firstOrNull { it.modelId == modelId }?.let(value)
            }
            return if (values.isEmpty()) null else values.average().toFloat()
        }
        return comparisonGroups(
            context,
            avgFor(BenchModels.QWEN_Q4),
            avgFor(BenchModels.QWEN_Q8),
            avgFor(BenchModels.LLAMA_Q4),
            avgFor(BenchModels.LLAMA_Q8),
        )
    }

    fun decodeComparison(context: android.content.Context, run: SavedSweepRun): List<BarGroup> =
        comparisonGroups(context, run) { it.shortDecodeTps?.toFloat() }

    fun longTtftComparison(context: android.content.Context, run: SavedSweepRun): List<BarGroup> =
        comparisonGroups(context, run) { it.longTtftMs?.div(1000f)?.toFloat() }

    fun longPrefillComparison(context: android.content.Context, run: SavedSweepRun): List<BarGroup> =
        comparisonGroups(context, run) { it.longPrefillTps?.toFloat() }

    fun decodeComparisonFromSlots(context: android.content.Context, slots: List<SweepSlot>): List<BarGroup> =
        comparisonGroups(context, slots) { it.shortRecord?.decodeTps?.toFloat() }

    fun longTtftComparisonFromSlots(context: android.content.Context, slots: List<SweepSlot>): List<BarGroup> =
        comparisonGroups(context, slots) { it.longRecord?.ttftMs?.div(1000f)?.toFloat() }

    fun longPrefillComparisonFromSlots(context: android.content.Context, slots: List<SweepSlot>): List<BarGroup> =
        comparisonGroups(context, slots) { it.longRecord?.prefillTpsEst?.toFloat() }

    private fun comparisonGroups(
        context: android.content.Context,
        run: SavedSweepRun,
        value: (SavedSweepSlot) -> Float?,
    ): List<BarGroup> {
        return comparisonGroups(
            context,
            run.slots.firstOrNull { it.modelId == BenchModels.QWEN_Q4 }?.let(value),
            run.slots.firstOrNull { it.modelId == BenchModels.QWEN_Q8 }?.let(value),
            run.slots.firstOrNull { it.modelId == BenchModels.LLAMA_Q4 }?.let(value),
            run.slots.firstOrNull { it.modelId == BenchModels.LLAMA_Q8 }?.let(value),
        )
    }

    private fun comparisonGroups(
        context: android.content.Context,
        slots: List<SweepSlot>,
        value: (SweepSlot) -> Float?,
    ): List<BarGroup> {
        return comparisonGroups(
            context,
            slots.firstOrNull { it.modelId == BenchModels.QWEN_Q4 }?.let(value),
            slots.firstOrNull { it.modelId == BenchModels.QWEN_Q8 }?.let(value),
            slots.firstOrNull { it.modelId == BenchModels.LLAMA_Q4 }?.let(value),
            slots.firstOrNull { it.modelId == BenchModels.LLAMA_Q8 }?.let(value),
        )
    }

    private fun comparisonGroups(
        context: android.content.Context,
        qwenQ4: Float?,
        qwenQ8: Float?,
        llamaQ4: Float?,
        llamaQ8: Float?,
    ): List<BarGroup> {
        return listOf(
            BarGroup(
                label = "Qwen 0.5B",
                q4Value = qwenQ4,
                q8Value = qwenQ8,
                q4Color = barColor(context, BenchModels.QWEN_Q4),
                q8Color = barColor(context, BenchModels.QWEN_Q8),
            ),
            BarGroup(
                label = "Llama 3.2 1B",
                q4Value = llamaQ4,
                q8Value = llamaQ8,
                q4Color = barColor(context, BenchModels.LLAMA_Q4),
                q8Color = barColor(context, BenchModels.LLAMA_Q8),
            ),
        ).filter { it.q4Value != null || it.q8Value != null }
    }

    fun formatRunWhen(iso: String): String = iso.replace('T', ' ').take(16)

    fun formatElapsed(ms: Long): String {
        val sec = ms / 1000
        val min = sec / 60
        return if (min > 0) "${min}m ${sec % 60}s" else "${sec}s"
    }
}
