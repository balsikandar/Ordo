package com.ordo.takehome

object BenchPrompts {
    const val SHORT = "Explain 4-bit quantization in two sentences."

    val chips = listOf(
        "Assignment short" to SHORT,
        "Capital of Zambia" to "What is the capital of Zambia?",
        "Prefill vs decode" to "Why is decode often slower than prefill on a phone?",
        "Haiku" to "Write a 3-line haiku about on-device AI.",
    )

    val long500: String = buildString {
        append("You are a mobile-ML engineer. Read this briefing, then answer in 3 short bullets: why decode tok/s is often lower than prefill tok/s on a phone.\n\n")
        repeat(18) { i ->
            append("Paragraph ${i + 1}. Prefill ingests the whole prompt as a batched matrix multiply. ")
            append("Decode emits one token at a time and reloads model weights from DRAM each step. ")
            append("Quantization (Q4 vs Q8) shrinks the file but does not automatically halve latency because dequant work and cache effects intervene. ")
            append("Thermal throttling on sustained load drops clocks. Battery saver and memory pressure change scheduling. ")
        }
    }
}
