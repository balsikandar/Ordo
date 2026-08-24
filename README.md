# Ordo take-home — send-back

**Author device:** Samsung Galaxy S24 (`SM-S921E`), Android 16, Snapdragon 8 Gen 3 (`SM8650`), ~8 GB RAM.  
**Runtime:** llama.cpp **CPU only** inside a real Android app (`com.ordo.takehome`), via Arm AI Chat `0.1.0`. Not Termux.  
**Repo:** this tree. Frozen benches: `results/01`–`04`. Lab stress/battery log: `results/08-lab-complete-s24-2026-08-24/assignment-lab-log.txt`. Part 2 trees: `results/06-a11y-bluetooth-page-2026-08-22/`.

---

## 1. Setup — what we ran, on what, how to reproduce

### Models (why these)

Two families in the assignment band (0.5B–3B), both with public GGUF Q4_K_M and Q8_0 so the **interesting comparison is quantization, not architecture**:

| File in phone `Download/` | Role |
|---|---|
| `qwen2.5-0.5b-instruct-q4_k_m.gguf` (~469 MB) | Small Q4 |
| `Qwen2.5-0.5B-Instruct-Q8_0.gguf` (~506 MB) | Same model, Q8 |
| `Llama-3.2-1B-Instruct-Q4_K_M.gguf` (~770 MB) | Second family, Q4 |
| `Llama-3.2-1B-Instruct-Q8_0.gguf` (~1.26 GB) | Same model, Q8 |

### Build / install

```bash
cd /Users/bali/Desktop/Ordo   # or your clone
./gradlew installDebug
# or install: Downloads/ordo-takehome-lab.apk
```

Allow **all-files / Download access** on first launch. Put the four GGUFs in `Download/`. One model in RAM at a time (`files/models/chat.gguf` cache).

### Part 1 protocol

- Short prompt + long assignment prompt (~7,210 chars / ~1,800 tok est., 500+ required).
- Prefill tok/s reported as **estimate**: `promptTokensEst ÷ TTFT` (chars/4). Decode from tokens after first.
- Official 20-run thermal: model card → **20-run bench** (or Home → Lab → drain for battery). Context reload between runs.
- Home **Lab scenarios** (Qwen 0.5B Q4): unplugged drain, battery saver, memory pressure, background, cold, hot. Everything appends to `files/results/assignment-lab-log.txt` → **Share lab log**.

### Part 2 protocol

Enable **Ordo Settings tapper** (Accessibility → Installed apps on One UI). Assignment B → Settings → Bluetooth demo. On this Galaxy, Bluetooth is under **Connections**; tap the **row**, not the Switch.

---

## 2. Results

### Main table (official 20-run, long prompt)

| Model | Quant | Runtime | Prefill tok/s | Decode tok/s | TTFT | Peak RAM (PSS) | Load time |
|---|---|---|---|---|---|---|---|
| Qwen 2.5 0.5B Instruct | Q4_K_M | llama.cpp CPU | 140 → 83 | 56 → 34 (med ~36) | short 177 ms; long 12.9 → 21.6 s | ~721 → 769 MB | 1.1 s |
| Qwen 2.5 0.5B Instruct | Q8_0 | llama.cpp CPU | 328 → 256 | 56 → 43 (med 42) | short 75 ms; long 5.5 → 7.0 s | ~1,090 → 1,146 MB | 2.8 s |
| Llama 3.2 1B Instruct | Q4_K_M | llama.cpp CPU | 95 → 55 | 28 → 21 (med 21.5) | short ~300 ms; long 18.9 → 32.6 s | ~1,265 → 1,285 MB | 0.73–2.8 s |
| Llama 3.2 1B Instruct | Q8_0 | llama.cpp CPU | 245 → 128 | 30 → 20 (med 22.7) | short 221 ms; long 7.3 → 14.0 s | ~2,415 MB peak | 6.3 s |

Ignore `results/03-…-PARTIAL` (overnight pause). Use folder `03-llama32-1b-q8-s24-2026-08-22` without `-PARTIAL`.

### Battery drain (unplugged 20-run, Qwen 0.5B Q4)

From `assignment-lab-log.txt` (2026-08-24):

| | |
|---|---|
| Wall clock | **9.6 min** |
| Battery | **53% → 48% (Δ −5)** |
| Charging | **false → false** (valid drain) |
| Charge counter | 2,071,920 → 1,897,320 µAh (**≈ −174 mAh**) |
| Power save | false |

USB-plugged % in older benches is **not** drain; this unplugged run is the assignment battery number.

### Under stress (Qwen 0.5B Q4, lab log)

| Condition | What happened |
|---|---|
| **Sustained (official 01–04)** | TTFT/decode worsen then flatten (thermal). Prefill stays above decode. |
| **Unplugged 20-run + background** | Runs 16–19: app `ON_STOP` mid-gen. Decode **~42 → ~16 tok/s**; TTFT spiked (~31 s on run 17). Gen **continued** in background; throughput suffered. |
| **Battery saver ON** | 3 long gens with `powerSave=true`. TTFT **13.7 → 23.6 → 31.4 s**; decode **54 → 37 → 31**. Saver + back-to-back heat compounds. |
| **Memory pressure** | Opened other apps; avail RAM ~1.5 GB. Gen1 TTFT **46.5 s**, decode **~24**; gen2 similar; gen3 **0 tokens / 21 ms** (engine unhappy). Still had saver ON from previous card. |
| **Background mid-gen** | Covered by drain runs 16–19 and pressure gen1 lifecycle lines (dedicated card not needed for the story). |
| **Cold / hot cards** | Logged `gen result NULL` after the failed pressure gen — engine left in `ProcessingUserPrompt`; later drain retries hit `Cannot unload model in ProcessingUserPrompt`. See §5. |

---

## 3. What surprised you

1. **Q8 long-prompt TTFT/prefill was faster than Q4 on both families**, despite a bigger file and more RAM. Decode barely moved. Load time went the expected way (Q8 slower). The interesting story is not “half the bits ⇒ half the latency.”
2. **Backgrounding mid-generation** did not kill the job, but decode collapsed (~42 → ~16 tok/s). Product UX: “still running” ≠ “still fast.”
3. **Samsung Settings IA:** Bluetooth is under Connections, not Settings home. Same label on a **row** and a **Switch** — tapping the wrong one toggles radio. A tip overlay can steal `rootInActiveWindow` after a “successful” tap.
4. **Accessibility dumps contain PII** on screen (Samsung account name, Wi-Fi SSID, Bluetooth device name). The permission is not “buttons only.”

---

## 4. Explanation — why the numbers land where they do

**Prefill vs decode.** Prefill is a large batched matmul over the whole prompt (high arithmetic intensity). Decode is sequential: one token, reload weights from DRAM, grow KV. Less arithmetic per token, but **bandwidth- and latency-bound**, so decode tok/s is lower even when prefill looks healthy.

**Q4 vs Q8.** Halving bits halves file size and usually RAM, not wall-clock. On this S24 CPU path, **Q4_K_M dequant/unpack during a ~1.8k-token prefill** appears expensive enough that Q8 wins TTFT/prefill. Decode is closer to a tie (memory-bound either way). Load tracks file size.

**Sustained / thermal.** Back-to-back long gens heat the SoC; clocks fall; TTFT and decode flatten below run-1. Battery saver adds another throttle layer (lab: TTFT more than doubled by gen 3).

**Battery.** Unplugged 20 long gens on 0.5B Q4 cost ~5% / ~174 mAh in ~10 minutes on this phone — order-of-magnitude useful for product budgeting; not a lab-grade coulomb counter study.

**GPU / NPU.** None of this used an accelerator. llama.cpp here is CPU. Using Hexagon / GPU would need a different export path (e.g. QNN, vendor OpenCL, or a runtime that actually offloads), different packaging, and validation that the graph fits — not a checkbox on this stack.

**Two-second spoken SLO.** What matters most: **short-prompt TTFT with the model already warm in RAM** (we saw ~75–300 ms). What barely matters for that moment: long-prompt prefill, 20-run thermal shape, and cold load of a 1 GB GGUF (those matter for first open and long chat context, not “user just spoke”).

---

## 5. What we couldn’t get working / where we got stuck

- **Native llama.cpp prefill counters** — not exposed through Arm AI Chat; prefill is estimated.
- **NPU/GPU path** — not wired; all CPU.
- **Android 16 accessibility deep-link** to our service details — `SecurityException`; user must find Installed apps manually.
- **Cold/hot lab cards after a failed generation** — engine stuck (`Cannot unload model in ProcessingUserPrompt`); those cards logged NULL. Need a hard reset / process restart before retrying. Honest stuck point.
- **Memory-pressure gen3** produced 0 tokens — same fragile engine state under load.
- **0.5B answer quality** — often rambling; assignment is measurement, not product copy.
- **Cannot toggle Battery saver from the app** — no third-party API; user must flip Settings (we detect and refuse if off).

---

## 6. What we’d try next (another week)

- Recover cleanly when the inference engine is stuck (cancel / destroy / reload) so cold/hot cards always produce a row.
- Unplugged drain on Llama 1B Q4 once for a second data point.
- Memory pressure with saver **off**, and a dedicated background-only card without overlapping other stress.
- Explore a Qualcomm NPU or GPU backend for the same GGUFs (or an exported graph) and re-measure TTFT.
- Locale-safe accessibility matching (not English `"Bluetooth"` only); wait for window idle instead of fixed delays.
- Shipping: on-demand download with resume + checksum; one model in RAM; unload on `onTrimMemory`; never block UI on copy/load.

---

## Part 2 — AccessibilityService (required)

**What we built:** `OrdoA11yService` — permission → open Settings → dump tree → tap Bluetooth (via Connections on One UI) → dump again. Evidence: `results/06-…`.

**Surprised:** OEM nesting; row vs Switch; tip overlay; PII in trees; APK install disables the service.

**Worries for a product:** permission is all-or-nothing (Settings, banking, OTP); locale/OEM fragility; racy timing; scary system dialog (many users refuse); adb grant is not the field path.

---

## Shipping strategy (write-only, as asked)

- **How a 1–2 GB model gets on device:** not in the APK. On-demand download (Play asset pack or HTTPS) with resume, Wi-Fi preference, checksum; progress UI. Our demo used `Download/` + copy into app storage.
- **Off the main thread:** load and generate on background dispatchers; only streaming text posts to the UI thread (already done).
- **LMK / reclaim:** process can die mid-generation; no KV checkpoint. On next open, reload from disk; user sees “Loading model…” not a frozen UI. Unload on trim/background when product policy allows.
- **Load / unload:** load on first chat (or after download); keep **one** GGUF in RAM; unload when switching model or under memory pressure; spinner + cancel during copy/load.

---

## Worth thinking about (direct answers)

| Question | Answer from this work |
|---|---|
| Decode does less arithmetic — why slower? | Prefill is batched; decode is sequential and DRAM/KV bound. |
| Does Q4 half latency vs Q8? | **No.** Here Q8 was **faster** on long prefill/TTFT; decode ~tied; load slower for Q8. |
| GPU/NPU? | **All CPU.** Accelerator needs a different runtime/export and vendor path. |
| 2s after speaking — what matters? | **Warm short TTFT.** Load time and long prefill barely matter for that SLO. |

---

## Reproduce checklist for a reviewer

1. `./gradlew installDebug` on a physical Android device (S24 or similar).  
2. Four GGUFs in Download; grant storage access.  
3. Assignment A → each model: Load → short + long; optional 20-run. Or Home → Run all (12-step sweep).  
4. Home → Lab → unplug for drain; saver/pressure/etc. → Share lab log.  
5. Assignment B → enable helper → Settings→Bluetooth demo → Preview.  
6. Compare live numbers to `results/01`–`04` and this README; expect thermal variance.

**Primary evidence folders:** `results/01`–`04`, `results/06-a11y-bluetooth-page-2026-08-22/`, `results/08-lab-complete-s24-2026-08-24/assignment-lab-log.txt`.
