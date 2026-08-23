package com.ordo.takehome

data class HelpSection(
    val title: String,
    val body: String,
)

object HelpGuide {
    val intro =
        "This app is the Ordo take-home on a Galaxy S24. It has two assignments: run small language models entirely on the phone (Part A), and demonstrate what an AccessibilityService can see and tap (Part B). Everything below is plain-language context for reviewers and for you."

    val sections: List<HelpSection> = listOf(
        HelpSection(
            title = "What we are trying to do",
            body = """
                Part A answers: how fast can four quantized models run on one real phone, using llama.cpp on the CPU, with honest RAM and latency numbers?

                Part B answers: what does Android actually expose to an accessibility helper, and why is that permission scary even for a harmless demo?

                This app is both the measurement tool and the write-up surface: load models, chat, run sweeps, save history, chart Q4 vs Q8, and capture Settings UI trees.
            """.trimIndent(),
        ),
        HelpSection(
            title = "Assignment A — on-device LLM",
            body = """
                Models (one in RAM at a time):
                • Qwen 2.5 0.5B Instruct — Q4_K_M and Q8_0
                • Llama 3.2 1B Instruct — Q4_K_M and Q8_0

                Files live in your Download folder. The app loads them into llama.cpp (Arm AI Chat 0.1.0). No cloud inference.

                Tests per model:
                1. Load GGUF into engine (time + RAM)
                2. Your short prompt (TTFT, prefill estimate, decode tok/s)
                3. Long ~500+ token assignment prompt (prefill stress test)
                4. Optional 20-run thermal bench on each model card (official numbers already on Results)

                “Run all models” on Home runs all ${SweepPlan.TOTAL_STEPS} steps sequentially (see “The ${SweepPlan.TOTAL_STEPS} sweep test cases” below).
            """.trimIndent(),
        ),
        HelpSection(
            title = "The ${SweepPlan.TOTAL_STEPS} sweep test cases",
            body = SweepPlan.helpGuideBody(),
        ),
        HelpSection(
            title = "Assignment B — AccessibilityService",
            body = """
                Android lets apps register as accessibility “helpers” (TalkBack is the well-known one). Once enabled, the helper can:
                • read every visible label, switch, and text field on screen
                • perform taps and navigation as if the user did

                Our demo helper (“Ordo Settings tapper”) only automates: open Settings → Connections → tap Bluetooth row → dump the UI tree. It does not send data off the phone.

                On Samsung Galaxy S24, Bluetooth is not on Settings home — it is under Connections. The helper must tap the row, not the on/off switch. Samsung may show a “Bluetooth tips” popup first; we dismiss it and dump the real page.

                The dump is a text tree (class, clickable?, label) — not a screenshot. Tap “Preview captured UI” to see a simplified visual reconstruction.
            """.trimIndent(),
        ),
        HelpSection(
            title = "What this app implements",
            body = """
                • Home hub with Assignment A, B, Results, and Run-all sweep
                • Per-model chat with explained CTAs and sequential 12-step sweep progress
                • Results table + bar charts + Q4 vs Q8 grouped comparison + trend across saved runs
                • Last 10 sweep runs stored in app private storage (files/results/sweep-history.json)
                • Bench log (TSV + readable) for every generation
                • Download-folder access prompt on first launch (Android 11+ all-files access)
                • Part B: enable helper, run demo, view log or visual preview of captured UI trees
                • Navigation drawer (this guide) on the home screen
            """.trimIndent(),
        ),
        HelpSection(
            title = "Key learnings (measurement)",
            body = AssignmentCopy.VOCABULARY + "\n\n" + OfficialResults.SURPRISE,
        ),
        HelpSection(
            title = "How to read the numbers",
            body = AssignmentCopy.NUMBERS_MEAN + """

                Official frozen 20-run table on Results is from this same S24 (USB plugged in). Your live runs may differ slightly with thermal state and background apps.

                Prefill on short prompts is estimated (prompt tokens ÷ TTFT) and noisier than on the long prompt. The assignment cares most about long-prompt prefill and decode.
            """.trimIndent(),
        ),
        HelpSection(
            title = "Privacy & data on this phone",
            body = """
                • Model GGUFs are read from Download; copies may land in app storage (files/models/chat.gguf)
                • Sweep history and bench logs stay in app private storage unless you tap Share
                • Accessibility dumps may contain personal text visible on Settings (account name, Wi-Fi SSID, phone Bluetooth name) — that is intentional evidence for Part B
                • No analytics SDK, no server upload in this demo build
            """.trimIndent(),
        ),
        HelpSection(
            title = "Sources & tools (no article links)",
            body = """
                • llama.cpp — on-device inference engine (GGUF format)
                • Arm AI Chat 0.1.0 — JNI wrapper used here
                • Qwen 2.5 0.5B Instruct and Llama 3.2 1B Instruct — model families under test
                • GGUF quantization: Q4_K_M (~4-bit), Q8_0 (~8-bit)
                • Android AccessibilityService API — Settings.Secure enabled services list
                • Device: Galaxy S24 (SM-S921E), Android 16, Snapdragon 8 Gen 3, ~8 GB RAM
                • Measurement: TTFT, estimated prefill/decode tok/s, PSS RAM, load ms, optional 20-run sustained bench
            """.trimIndent(),
        ),
        HelpSection(
            title = "Suggested walkthrough",
            body = """
                1. Allow Download access if prompted; put four GGUF files in Download (filenames shown on each model card)
                2. Home → Run all models (or open one model card and chat)
                3. Results → per-run tables, winners by test (model + Q4/Q8), charts averaged across runs
                4. Assignment B → enable helper → Run demo → Preview captured UI
                5. Share log from Results if you need to attach evidence

                Use this drawer anytime you need context on what a screen is measuring and why.
            """.trimIndent(),
        ),
    )
}
