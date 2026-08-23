package com.ordo.takehome

enum class A11yDemoFlow(
    val cmd: String,
    val title: String,
    val startingStatus: String,
) {
    SETTINGS_BT(
        cmd = "settings_bt",
        title = "Settings → Bluetooth",
        startingStatus = "Opening Settings. Watch the screen move, then this app will come back with the lists.",
    ),
    INSTAGRAM_REELS(
        cmd = "instagram_reels",
        title = "Home → Instagram → Reels",
        startingStatus = "Going Home, opening Instagram, tapping Reels. Do not force-close this app.",
    ),
    CALCULATOR_SUM(
        cmd = "calculator_sum",
        title = "Calculator 100 + 102",
        startingStatus = "Opening Calculator and typing 100 + 102 =. Result should be 202.",
    ),
    ;

    companion object {
        fun fromCmd(cmd: String): A11yDemoFlow? = entries.firstOrNull { it.cmd == cmd }

        fun screens(flow: A11yDemoFlow): List<A11yScreenMeta> = when (flow) {
            SETTINGS_BT -> listOf(
                A11yScreenMeta(
                    id = A11yDump.SCREEN_BLUETOOTH,
                    flowId = flow.cmd,
                    shortTitle = "Bluetooth",
                    filename = "a11y-tree-bluetooth.txt",
                    explain = "Target page. Bluetooth title, switch, Available devices.",
                ),
                A11yScreenMeta(
                    id = A11yDump.SCREEN_CONNECTIONS,
                    flowId = flow.cmd,
                    shortTitle = "Connections",
                    filename = "a11y-tree-connections.txt",
                    explain = "One UI Connections. Wi-Fi / Bluetooth rows — we tap the row, not the switch.",
                ),
                A11yScreenMeta(
                    id = A11yDump.SCREEN_SETTINGS,
                    flowId = flow.cmd,
                    shortTitle = "Settings",
                    filename = "a11y-tree-settings.txt",
                    explain = "Settings home before navigating to Connections.",
                ),
                A11yScreenMeta(
                    id = A11yDump.SCREEN_AFTER_TAP,
                    flowId = flow.cmd,
                    shortTitle = "After tap",
                    filename = "a11y-tree-after-tap.txt",
                    explain = "Right after tapping Bluetooth — may be a Samsung tip popup.",
                ),
            )
            INSTAGRAM_REELS -> listOf(
                A11yScreenMeta(
                    id = A11yDump.SCREEN_IG_HOME,
                    flowId = flow.cmd,
                    shortTitle = "Instagram home",
                    filename = "a11y-tree-ig-home.txt",
                    explain = "Instagram feed / main tab after launch from Home.",
                ),
                A11yScreenMeta(
                    id = A11yDump.SCREEN_IG_REELS,
                    flowId = flow.cmd,
                    shortTitle = "Reels",
                    filename = "a11y-tree-ig-reels.txt",
                    explain = "Reels tab after the helper taps the bottom-nav Reels icon.",
                ),
            )
            CALCULATOR_SUM -> listOf(
                A11yScreenMeta(
                    id = A11yDump.SCREEN_CALC_OPEN,
                    flowId = flow.cmd,
                    shortTitle = "Calculator",
                    filename = "a11y-tree-calc-open.txt",
                    explain = "Calculator keypad before typing.",
                ),
                A11yScreenMeta(
                    id = A11yDump.SCREEN_CALC_RESULT,
                    flowId = flow.cmd,
                    shortTitle = "Result 202",
                    filename = "a11y-tree-calc-result.txt",
                    explain = "After 100 + 102 = — display should show 202.",
                ),
            )
        }
    }
}
