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

                Our demo helper (“Ordo Settings tapper”) runs three scripted flows: Settings → Bluetooth, Home → Instagram → Reels, and Calculator 100 + 102. Each flow dumps UI trees (class, clickable?, label, bounds) — not screenshots. Preview shows a wireframe plus a readable list.

                On Samsung Galaxy S24, Bluetooth is under Connections, not Settings home. The helper taps the row, not the on/off switch. These flows are hard-coded today — not yet a free-form “do anything I ask” agent (see FAQs).
            """.trimIndent(),
        ),
        HelpSection(
            title = "FAQs — model size, device support, and agents",
            body = """
                Q: What is the maximum model size we can run on Android and iOS?

                There is no single “max” — it depends on RAM, quantization, context length, and how much memory the OS and your app already use.

                Practical rule: weights on disk (GGUF size) plus KV cache plus runtime overhead (often 0.5–1.5 GB for llama.cpp) must fit in available RAM. Do not assume the phone’s total RAM is free.

                Rough tiers (CPU inference, chat-style use, Q4_K_M-ish):
                • 4 GB RAM phones (many Android 11 budget devices): ~0.5–1 B parameters — tight; 1 B Q4 may work with short context if little else is loaded
                • 6 GB: ~1–2 B Q4 comfortably; 3 B Q4 is often too large unless context is tiny
                • 8 GB (this S24): ~1–3 B Q4; we run 0.5 B and 1 B here; 3 B Q4 is plausible with care; 7 B+ usually needs more RAM or GPU/NPU paths
                • iPhone 8 (2 GB RAM): not a realistic LLM target — sub-500 M quantized at best; not comparable to a modern Galaxy
                • iPhone XR / SE 2 (3 GB), iPhone 11 (4 GB): similar to low-end Android — small models only
                • iPhone 12+ (4–6 GB+): comparable to mid-range Android for on-device LLM; Apple’s Core ML / Neural Engine helps different stacks, not necessarily raw llama.cpp CPU

                Bigger is not always better on phone CPU: a 3 B model may load but decode slowly. Product “max” is usually the largest model that still meets latency and RAM on your target floor device.

                Q: Android 11+ for most devices, and iPhone 8/9 — should hardware be fine?

                Android 11 (API 30) is a software floor, not a hardware floor. Devices on Android 11 span 2–12 GB RAM and weak-to-flagship CPUs. Supporting “most” Android 11+ users means tiered models (e.g. 0.5 B on 4 GB, 1 B on 6 GB, optional 3 B on 8 GB+), not one global maximum.

                iPhone 8 / early “9-series” (XR, etc.) are not “similar hardware” to a Galaxy S24 or iPhone 15. iPhone 8’s 2 GB RAM is a hard ceiling. A sensible iOS floor for on-device LLM is closer to iPhone 11 or 12 (4 GB+), unless you ship a very small model and accept slow inference.

                Accessibility automation (Part B) is less RAM-heavy than the LLM, but still needs recent OS APIs and user-granted permission — same on Android 11+ and modern iOS (different APIs: AccessibilityService vs VoiceOver/UI automation patterns).

                Q: Can Ordo do whatever I ask end-to-end on this device (like TalkBack + AI)? Could we build an agent plan?

                Not in this build. Today Part B runs three fixed scripts. Part A chat does not drive the helper.

                Yes, you can design an agent architecture on this same device stack:

                1. User goal in natural language (“open Calculator and compute 100 × 250”)
                2. Observe — accessibility dumps a compressed UI tree (labels + bounds)
                3. Plan — LLM outputs a strict action (tap, back, launch app, type, done) as JSON
                4. Act — helper executes one step
                5. Repeat until done or step limit; log every tree for audit

                Will 0.5 B / 1 B models (what we benchmark here) do that reliably? Usually no for open-ended tasks. They are fine for chat and simple structured output; picking the right button from a noisy Settings or Instagram tree fails often. More realistic options:

                • Tier A — constrained domains without full AI: parse “100 × 250” into calculator key taps (no new code per sum, but not general NL)
                • Tier B — small model plans once, executor runs taps (works for Calculator + a few apps; fragile on Instagram)
                • Tier C — 3 B–7 B+ model or cloud planner + on-device executor; or a model fine-tuned for UI actions (research / product direction)

                Even with a strong model, expect allowlists (which apps), step caps, confirmations for destructive actions, and failure messages — full device control is a security risk, not just a UX problem.

                Summary: an Ordo-style agent (local LLM + accessibility hands) is architecturally sound on this phone; this take-home proves the pieces separately. End-to-end “do anything I ask” needs a generic agent loop (one engineering investment) and likely a larger or specialized model than the 0.5 B / 1 B GGUFs we measure in Part A.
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
                • Part B: enable helper, three scripted demos, log + wireframe/list preview of UI trees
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
                4. Assignment B → enable helper → run a demo → Preview captured UI
                5. Share log from Results if you need to attach evidence

                Use this drawer anytime you need context on what a screen is measuring and why.
            """.trimIndent(),
        ),
    )
}
