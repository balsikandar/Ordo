package com.ordo.takehome

data class OfficialRow(
    val model: String,
    val quant: String,
    val prefill: String,
    val decode: String,
    val ttft: String,
    val pss: String,
    val load: String,
)

object OfficialResults {
    val device =
        "Galaxy S24 SM-S921E, Android 16, Snapdragon 8 Gen 3 (SM8650), ~8 GB RAM. llama.cpp CPU (Arm AI Chat 0.1.0). Long prompt ~7,210 chars / ~1,800 tok est. Battery % is USB-plugged — not a valid unplugged drain."

    val rows = listOf(
        OfficialRow(
            model = "Qwen 2.5 0.5B Instruct",
            quant = "Q4_K_M",
            prefill = "140 → 83 tok/s (run1 → run20)",
            decode = "56 → 34 (median ~36)",
            ttft = "short 177 ms; long 12.9 s → 21.6 s",
            pss = "~721 → 769 MB",
            load = "1.1 s",
        ),
        OfficialRow(
            model = "Qwen 2.5 0.5B Instruct",
            quant = "Q8_0",
            prefill = "328 → 256 tok/s",
            decode = "56 → 43 (median 42)",
            ttft = "short 75 ms; long 5.5 s → 7.0 s",
            pss = "~1,090 → 1,146 MB",
            load = "2.8 s",
        ),
        OfficialRow(
            model = "Llama 3.2 1B Instruct",
            quant = "Q4_K_M",
            prefill = "95 → 55 tok/s",
            decode = "28 → 21 (median 21.5)",
            ttft = "short ~300 ms; long 18.9 s → 32.6 s",
            pss = "~1,265 → 1,285 MB",
            load = "0.73 s this session (2.8 s earlier)",
        ),
        OfficialRow(
            model = "Llama 3.2 1B Instruct",
            quant = "Q8_0",
            prefill = "245 → 128 tok/s",
            decode = "30 → 20 (median 22.7)",
            ttft = "short 221 ms; long 7.3 s → 14.0 s",
            pss = "~2,415 MB peak",
            load = "6.3 s",
        ),
    )

    const val SURPRISE =
        "Same pattern on both families: Q8 is the bigger file and uses more RAM, but long-prompt TTFT / prefill was faster on Q8 than Q4. Decode barely moved. Likely Q4_K_M dequant cost during a huge prefill — not “bigger = slower.” Load time went the expected way (Q8 slower to load)."
}
