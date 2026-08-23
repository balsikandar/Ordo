package com.ordo.takehome

object AssignmentCopy {
    const val HOME_INTRO =
        "Two parts. Assignment A: small AI models that run on this phone (no internet). Assignment B: a helper that can read the screen and tap for you — three demos (Settings/Bluetooth, Instagram/Reels, Calculator). Open a card to read what happens before you press anything."

    const val PART_A_INTRO =
        "Part A runs four GGUFs: Qwen 2.5 0.5B and Llama 3.2 1B, each at Q4 and Q8. One model in RAM at a time (the app cache is always files/models/chat.gguf). Open a card, read what the test does, then Load → type in the chat. Or use “Run all” on Home with one prompt. The official 20-run numbers are already on Results — you do not have to sit through 11 minutes unless you want to reproduce."

    const val VOCABULARY =
        """Q4 vs Q8
Quantization stores each model weight with fewer bits so the file fits in phone RAM. Q4_K_M is about 4 bits per weight (smaller file, extra work to unpack). Q8_0 is about 8 bits (bigger file, closer to the original). Halving bits does not automatically halve latency.

Prefill
Ingesting the whole prompt before the first new token. Reported as estimated tok/s from prompt length / TTFT. Noisy on tiny prompts; meaningful on the long (500+) prompt.

Decode
Generating one token at a time after the first. Reloads weights from DRAM each step. Often slower than prefill.

TTFT
Time to first token. Short prompts: hundreds of ms. Long prompts: several to tens of seconds on these CPUs.

PSS
Proportional set size — the RAM figure we treat as peak. RSS is shown in the log too. RAM Plus is swap; leave it off for honest numbers.

Load time
Milliseconds to load the GGUF into llama.cpp after the file is already in app storage. Copying from Download is separate and can take a minute for the 1.3 GB Q8.

Why Q8 can be faster
On this S24, Q8 loaded slower and used more RAM, but long-prompt TTFT/prefill was faster than Q4 on both families. Decode was almost a tie. The interesting result is not “Q4 is always quicker.”"""

    const val NUMBERS_MEAN =
        """TTFT — wait until the first token. Prefill tok/s — how fast the prompt was ingested (chars/4 estimate). Decode tok/s — tokens after the first. PSS — process RAM. Load ms — engine load, not the Download copy. Battery % while USB-plugged is not unplugged drain."""

    const val RUN_ALL_BLURB =
        "Type one question (or keep the suggestion). The app loads each GGUF from your phone Download folder — no file picker. First time only: allow Download access when Android asks. If a file is missing, we tell you exactly which filename to put there."

    const val PART_B_WHAT =
        """What this is
Android has a “helper” mode meant for people who cannot see the screen well (TalkBack is the famous one). An app that is turned on as a helper can:
• read every word and button currently on the screen
• tap those buttons as if a finger did it

This demo is a tiny helper named “Ordo Settings tapper.” We run three scripted demos: Settings → Bluetooth, Home → Instagram → Reels, and Calculator 100 + 102. The catch: Android does not let us promise “Settings only.” Once you turn it on, the same helper could read a banking app or a one-time password. That is why the phone shows a serious warning."""

    const val PART_B_PERMISSION =
        """What the phone will ask
1. Read the green “What you should see in Settings” card on this page — Accessibility does NOT open straight to our helper on Samsung / Android 16.
2. Tap “Enable helper — show me where” below. Accept the dialog, then Settings opens.
3. Scroll to Installed apps (Samsung One UI) → Ordo Settings tapper → turn Use service ON → Allow on the warning.
4. Press Back until you return here. Status must say the helper is ON before Run demo works.

Installing a new APK usually turns the helper OFF again — repeat these steps after each install."""

    const val PART_B_STEPS =
        """What happens when you press a demo button
Demo 1 — Settings → Bluetooth
1. Settings opens. The helper dumps the tree, taps Connections → Bluetooth (row, not the switch), dumps again, returns here.
2. Samsung may show a “Bluetooth tips” popup first — the helper presses Back and dumps the real page.

Demo 2 — Home → Instagram → Reels
1. The helper presses Home, launches Instagram, dumps the feed/home tab.
2. It taps Reels in the bottom bar and dumps Reels. Requires Instagram installed (usually logged in).

Demo 3 — Calculator 100 + 102
1. Opens Samsung or Google Calculator, dumps the keypad, taps 1 0 0 + 1 0 2 =, dumps the result (expect 202).

You can watch the phone move by itself. Each demo writes its own tree files."""

    const val PART_B_OUTPUT =
        """What you get at the end (the “dump”)
Not a photo. A written list of on-screen items, one per line, with screen positions on recent captures:

  TextView  click=true  bounds=[…]  Bluetooth

Bluetooth — four lists: Settings home, Connections, after tap, Bluetooth page.
Instagram — two lists: home tab, Reels tab.
Calculator — two lists: keypad, result (should show 202).

Tap the result card for log, wireframe layout, and detailed list. Why this matters: the permission is all-or-nothing — the helper can read whatever is on screen next."""

    const val PART_B_STATUS_OFF =
        "The helper is OFF. Use the green guide above, then Enable helper — you need Installed apps → Ordo Settings tapper → ON."

    const val PART_B_STATUS_ON =
        "The helper is ON. Pick a demo below. The phone will leave this app — do not force-close Ordo."
}
