package com.ordo.takehome

enum class LabScenario(
    val id: String,
    val title: String,
    val generations: Int,
    val usesLongPrompt: Boolean,
) {
    DRAIN20("drain20", "Battery drain · 20-run (unplug USB)", 20, true),
    SAVER("saver", "Battery saver ON · 3 long gens", 3, true),
    PRESSURE("pressure", "Memory pressure · 3 long gens", 3, true),
    BACKGROUND("background", "Backgrounded mid-generation", 1, true),
    COLD("cold", "Cold phone · 1 long gen", 1, true),
    HOT("hot", "Hot phone · 1 long gen after load", 1, true),
}

data class LabUi(
    val running: Boolean = false,
    val scenarioId: String = "",
    val status: String = "",
)
