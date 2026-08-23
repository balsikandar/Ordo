package com.ordo.takehome

data class SweepStepUi(
    val index: Int,
    val label: String,
    val modelId: String,
    val modelTitle: String,
    val quant: String,
    val phase: String,
    val status: String = "pending",
    val elapsedMs: Long? = null,
)

data class SweepStepDetail(
    val what: String,
    val input: String,
    val output: String,
)

data class SweepResultRow(
    val model: String,
    val quant: String,
    val test: String,
    val ttft: String,
    val prefill: String,
    val decode: String,
    val pss: String,
    val totalMs: String,
)

object SweepPlan {
    const val TOTAL_STEPS = 12

    val intro = """
        Runs one model at a time (not parallel). For each of the four GGUF files — Qwen Q4, Qwen Q8, Llama Q4, Llama Q8 — the app loads the file, runs your prompt, then runs the long assignment prompt (~500+ tokens). 20-run thermal benches are skipped here (see Results).
    """.trimIndent()

    fun buildSteps(): List<SweepStepUi> = buildList {
        BenchModels.all.forEachIndexed { modelIndex, model ->
            val base = modelIndex * 3
            add(
                SweepStepUi(
                    index = base + 1,
                    label = "Test ${base + 1}: Load ${model.title} into llama.cpp",
                    modelId = model.id,
                    modelTitle = model.title,
                    quant = model.quant,
                    phase = "load",
                ),
            )
            add(
                SweepStepUi(
                    index = base + 2,
                    label = "Test ${base + 2}: Your prompt on ${model.title} (${model.quant})",
                    modelId = model.id,
                    modelTitle = model.title,
                    quant = model.quant,
                    phase = "short",
                ),
            )
            add(
                SweepStepUi(
                    index = base + 3,
                    label = "Test ${base + 3}: Long assignment prompt on ${model.title} (${model.quant})",
                    modelId = model.id,
                    modelTitle = model.title,
                    quant = model.quant,
                    phase = "long",
                ),
            )
        }
    }

    fun stepIndex(modelIndex: Int, phase: String): Int = when (phase) {
        "load" -> modelIndex * 3 + 1
        "short" -> modelIndex * 3 + 2
        "long" -> modelIndex * 3 + 3
        else -> 0
    }

    fun stepDetail(step: SweepStepUi, userPrompt: String): SweepStepDetail {
        val model = BenchModels.byId(step.modelId)
        return when (step.phase) {
            "load" -> SweepStepDetail(
                what = "Unloads any previous model, then loads ${model.title} (${model.quant}) into llama.cpp on the phone CPU. Nothing is generated yet — this only prepares the engine.",
                input = "GGUF file in Download:\n${model.filename}\n${model.sizeLabel()}",
                output = "Model ready flag + load time (ms). Peak RAM (PSS) is sampled on the next generate step.",
            )
            "short" -> SweepStepDetail(
                what = "Runs your short prompt on the loaded model. Measures TTFT (wait until first token), estimated prefill speed (prompt tokens ÷ TTFT), decode speed (tokens after the first), and peak RAM.",
                input = userPrompt.ifBlank { BenchPrompts.SHORT },
                output = "Assistant reply text plus metrics: TTFT, prefill tok/s (est.), decode tok/s, PSS, total ms.",
            )
            "long" -> SweepStepDetail(
                what = "Runs the assignment ~500+ token briefing. Stress-tests prefill — the model ingests a long prompt in one batched pass before decode begins. Same metrics as the short test.",
                input = buildString {
                    append("Long assignment prompt (~")
                    append(BenchPrompts.long500.length)
                    append(" chars / ~")
                    append(BenchPrompts.long500.length / 4)
                    appendLine(" tok est.)")
                    append(BenchPrompts.long500.take(240))
                    append("…")
                },
                output = "Reply plus TTFT, prefill tok/s, decode tok/s, PSS, total ms.",
            )
            else -> SweepStepDetail(
                what = step.label,
                input = "—",
                output = "—",
            )
        }
    }
}
