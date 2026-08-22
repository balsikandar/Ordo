# Ordo take-home

On-device LLM + AccessibilityService, built as a native Android app.

**Device:** Galaxy S24 `SM-S921E`, Android 16, Snapdragon 8 Gen 3 (`SM8650`), ~7 GB reported RAM.

## Step 1 (done)

Empty Kotlin app installed and showed device info. Confirmed a real app process on the phone.

## Step 2 (in progress)

llama.cpp runs **inside the app** via Arm AI Chat (`com.arm:ai-chat:0.1.0`). Pick a `.gguf`, it is copied to app storage and loaded **off the main thread**, then Generate streams tokens.

A first model is on the phone:

`/sdcard/Download/qwen2.5-0.5b-instruct-q4_k_m.gguf` (Qwen 2.5 0.5B Instruct Q4_K_M, ~469 MB)

On the phone: **Pick GGUF** → that file → wait for "Model ready" → **Generate**.

First load copies ~469 MB into app storage; that can take a minute. Later we will add Llama 3.2 1B Q4 vs Q8 and proper prefill/decode benches.

```bash
cd /Users/bali/Desktop/Ordo
./gradlew installDebug
```
