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

    fun helpGuideBody(): String = buildString {
        append(
            """
            When you tap RUN ON QWEN + LLAMA… on Home, the app runs exactly $TOTAL_STEPS sequential tests — not in parallel, with only one model loaded in RAM at a time.
            """.trimIndent(),
        )
        append("\n\n")
        append(
            """
            Why $TOTAL_STEPS and not more?
            • 4 models × 3 tests each = $TOTAL_STEPS. That is the minimum matrix the assignment asks for: every required GGUF, plus load time, a short generate, and the long prefill prompt.
            • The 20-run thermal bench is excluded from the sweep. Adding it for all four models would mean 80 extra back-to-back generations (~45+ minutes, heavy throttling). Those official numbers are frozen on Results and available per model card if you want to rerun one.
            • Assignment B (accessibility demo) is a separate flow — not part of these $TOTAL_STEPS.
            • You can still run individual loads/generates from each model card; the sweep is just the full scripted pass in one sitting.
            """.trimIndent(),
        )
        append("\n\nThe $TOTAL_STEPS test cases:\n")
        buildSteps().forEach { step ->
            val model = BenchModels.byId(step.modelId)
            val line = when (step.phase) {
                "load" ->
                    "Test ${step.index} — Load ${model.title}: copy GGUF from Download into llama.cpp; measure load ms (generation comes next)."
                "short" ->
                    "Test ${step.index} — Short prompt on ${model.title}: your question (or default); measures TTFT, estimated prefill tok/s, decode tok/s, peak PSS."
                "long" ->
                    "Test ${step.index} — Long prompt on ${model.title}: ~500+ token assignment briefing; stress-tests batched prefill before decode."
                else -> "Test ${step.index} — ${step.label}"
            }
            append("• ")
            appendLine(line)
        }
        append("\n")
        append(
            "On the sweep screen, tap any step row to see what it does, its input, and expected output — same definitions as above.\n\n" +
                "Results lists a winner (model + Q4 or Q8) for each measurable outcome — load, short/long TTFT, prefill, decode, peak RAM. Different tests can crown different quants.",
        )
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
