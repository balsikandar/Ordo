package com.ordo.takehome

object AssignmentCopy {
    const val HOME_INTRO =
        "Two parts. Assignment A: small AI models that run on this phone (no internet). Assignment B: a helper that can see Settings and tap Bluetooth — like TalkBack, used only for a demo. Open a card to read what happens before you press anything."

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

This demo is a tiny helper named “Ordo Settings tapper.” It only opens Settings and taps Bluetooth. The catch: Android does not let us promise “Settings only.” Once you turn it on, the same helper could read a banking app or a one-time password. That is why the phone shows a serious warning."""

    const val PART_B_PERMISSION =
        """What the phone will ask
1. Read the green “What you should see in Settings” card on this page — Accessibility does NOT open straight to our helper on Samsung / Android 16.
2. Tap “Enable helper — show me where” below. Accept the dialog, then Settings opens.
3. Scroll to Installed apps (Samsung One UI) → Ordo Settings tapper → turn Use service ON → Allow on the warning.
4. Press Back until you return here. Status must say the helper is ON before Run demo works.

Installing a new APK usually turns the helper OFF again — repeat these steps after each install."""

    const val PART_B_STEPS =
        """What happens when you press Run demo
1. The phone leaves this app and opens the normal Settings app. You did not type that — the helper asked for it.
2. The helper writes down a list of everything visible (the “tree”). That list is Settings’ first page: Connections, Battery, and so on. The first row is often your Samsung account name. That is personal information sitting on screen, so it appears in the list.
3. Bluetooth is not on that first page on this Galaxy. The helper taps Connections instead.
4. It writes down that page too. You will see Wi-Fi, Bluetooth, NFC. Bluetooth has two tappable things with the same name: a switch (on/off) and a row (opens the page). We tap the row so we do not accidentally turn Bluetooth off.
5. It writes down the Bluetooth page. If Samsung pops up “Check Bluetooth tips,” that popup is what the helper sees first — it presses Back and copies the real page.
6. This app comes back to the front and shows those lists.

You can watch Settings move by itself. That is the point of the demo."""

    const val PART_B_OUTPUT =
        """What you get at the end (the “dump”)
Not a photo. A written list of on-screen items, one per line, like:

  TextView  click=true  Bluetooth

That means: a piece of text (or a button) labelled Bluetooth, and yes it can be tapped.

Four lists:
• Settings home — the first Settings page. May include your account name.
• Connections — Wi-Fi, Bluetooth, NFC. May include your Wi-Fi network name.
• Right after tap — sometimes a Samsung tip, not the real page.
• Bluetooth page — the screen we wanted. “Available devices” means it is looking for headphones. The phone’s Bluetooth name is in the sentence about being visible to nearby devices.

Tap the result card to scroll the full lists. That is the same evidence we would send with the assignment.

Why this matters even if the demo is harmless: a helper that can read Settings can also read whatever is on screen next. The permission is all-or-nothing. Samsung also hides Bluetooth one level down, so an app that assumes “tap Bluetooth on the first page” would fail on this phone."""

    const val PART_B_STATUS_OFF =
        "The helper is OFF. Use the green guide above, then Enable helper — you need Installed apps → Ordo Settings tapper → ON."

    const val PART_B_STATUS_ON =
        "The helper is ON. Press Run demo. Settings will open by itself, then this app will return with the lists."
}
