package com.ordo.takehome

data class BenchModel(
    val id: String,
    val family: String,
    val quant: String,
    val title: String,
    val subtitle: String,
    val filename: String,
    val bytes: Long,
    val expectedPss: String,
    val shortDuration: String,
    val longDuration: String,
    val bench20Duration: String,
    val description: String,
    val whatThisTestDoes: String,
) {
    fun sizeLabel(): String {
        val mib = bytes / (1024 * 1024)
        return "%,d bytes  (%d MiB)".format(bytes, mib)
    }
}

object BenchModels {
    const val QWEN_Q4 = "qwen_q4"
    const val QWEN_Q8 = "qwen_q8"
    const val LLAMA_Q4 = "llama_q4"
    const val LLAMA_Q8 = "llama_q8"

    val qwenQ4 = BenchModel(
        id = QWEN_Q4,
        family = "Qwen 2.5 0.5B Instruct",
        quant = "Q4_K_M",
        title = "Qwen 0.5B  ·  Q4",
        subtitle = "Smallest file. Official 20-run ~11 min. Peak RAM ~0.75 GB.",
        filename = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
        bytes = 491_400_032L,
        expectedPss = "~721–769 MB",
        shortDuration = "about 1–3 seconds once loaded",
        longDuration = "about 13–22 seconds (long prompt)",
        bench20Duration = "about 11 minutes",
        description = "Qwen 2.5 0.5B at 4-bit. Smallest of the four files. Good for a first smoke test.",
        whatThisTestDoes = "Loads this GGUF into llama.cpp on the phone, then generates. Short generate is a sanity check (TTFT + decode). Long prompt is the assignment’s 500+ token prefill. 20-run is the sustained / thermal bench.",
    )

    val qwenQ8 = BenchModel(
        id = QWEN_Q8,
        family = "Qwen 2.5 0.5B Instruct",
        quant = "Q8_0",
        title = "Qwen 0.5B  ·  Q8",
        subtitle = "Same model, 8-bit. Official 20-run ~6.4 min. Peak RAM ~1.1 GB.",
        filename = "Qwen2.5-0.5B-Instruct-Q8_0.gguf",
        bytes = 531_068_480L,
        expectedPss = "~1.09–1.15 GB",
        shortDuration = "about 1–2 seconds once loaded",
        longDuration = "about 6–7 seconds (long prompt)",
        bench20Duration = "about 6–7 minutes",
        description = "Same Qwen 0.5B at 8-bit. Bigger than Q4, uses more RAM, but long-prompt TTFT was faster on this S24.",
        whatThisTestDoes = "Same prompts as Q4 so the interesting comparison is Q4 vs Q8, not a different model. Expect slower load and higher PSS; do not assume slower inference.",
    )

    val llamaQ4 = BenchModel(
        id = LLAMA_Q4,
        family = "Llama 3.2 1B Instruct",
        quant = "Q4_K_M",
        title = "Llama 3.2 1B  ·  Q4",
        subtitle = "Second family, 4-bit. Official 20-run ~12 min. Peak RAM ~1.27 GB.",
        filename = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
        bytes = 807_694_464L,
        expectedPss = "~1.26–1.29 GB",
        shortDuration = "about 2–4 seconds once loaded",
        longDuration = "about 19–33 seconds (long prompt)",
        bench20Duration = "about 12 minutes",
        description = "Llama 3.2 1B at 4-bit. Second model family the assignment asked for.",
        whatThisTestDoes = "Same short / long / 20-run protocol as Qwen. Compare this card to Llama Q8 and to Qwen Q4 (different size, same quant).",
    )

    val llamaQ8 = BenchModel(
        id = LLAMA_Q8,
        family = "Llama 3.2 1B Instruct",
        quant = "Q8_0",
        title = "Llama 3.2 1B  ·  Q8",
        subtitle = "Largest file. Official 20-run ~9.3 min. Peak RAM ~2.4 GB.",
        filename = "Llama-3.2-1B-Instruct-Q8_0.gguf",
        bytes = 1_321_083_008L,
        expectedPss = "~2.3–2.4 GB",
        shortDuration = "about 2–4 seconds once loaded",
        longDuration = "about 7–14 seconds (long prompt)",
        bench20Duration = "about 9 minutes",
        description = "Llama 3.2 1B at 8-bit. Heaviest RAM of the four. Long-prompt TTFT was still faster than Llama Q4.",
        whatThisTestDoes = "Q4 vs Q8 for the 1B family. Load is slow (~6 s). Make sure RAM Plus is not pretending this is extra RAM.",
    )

    val all = listOf(qwenQ4, qwenQ8, llamaQ4, llamaQ8)

    fun byId(id: String): BenchModel = all.first { it.id == id }
}
