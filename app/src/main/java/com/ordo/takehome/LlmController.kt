package com.ordo.takehome

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val metrics: String? = null,
    val streaming: Boolean = false,
)

data class LlmUiState(
    val engineReady: Boolean = false,
    val modelReady: Boolean = false,
    val busy: Boolean = false,
    val status: String = "Starting llama.cpp engine…",
    val identity: ModelIdentity? = null,
    val loadedInEngine: Boolean = false,
    val lastRecord: RunRecord? = null,
    val streamingOutput: String = "",
    val cachedBytes: Long = 0,
    val loadFailed: Boolean = false,
    val loadedModelId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
)

sealed class LoadOutcome {
    data object Ready : LoadOutcome()
    data object NeedsDownloadAccess : LoadOutcome()
    data class MissingFromDownload(val filename: String) : LoadOutcome()
}

data class SweepSlot(
    val modelId: String,
    val title: String,
    val phase: String,
    val shortRecord: RunRecord? = null,
    val longRecord: RunRecord? = null,
    val error: String? = null,
)

data class SweepUi(
    val running: Boolean = false,
    val prompt: String = "",
    val log: String = "",
    val current: String = "",
    val slots: List<SweepSlot> = emptyList(),
    val waitingForPicker: String? = null,
    val finished: Boolean = false,
    val summary: String = "",
    val steps: List<SweepStepUi> = emptyList(),
    val currentStepIndex: Int = 0,
    val totalSteps: Int = SweepPlan.TOTAL_STEPS,
    val sweepStartedAt: Long = 0L,
    val elapsedTotalMs: Long = 0L,
    val resultRows: List<SweepResultRow> = emptyList(),
)

class LlmController(private val context: Context) {

    private val _ui = MutableStateFlow(LlmUiState())
    val ui: StateFlow<LlmUiState> = _ui

    val runLog = RunLog(context)
    val labLog = LabLog(context)
    private val inferMutex = Mutex()
    private lateinit var engine: InferenceEngine
    private var loadedModelName = ""
    private var lastLoadMs: Long? = null
    private var loadedModelFile: File? = null
    private var identity: ModelIdentity? = null
    private var nextMessageId = 1L
    private var loadedModelId: String? = null
    private val _lab = MutableStateFlow(LabUi())
    val lab: StateFlow<LabUi> = _lab
    @Volatile private var labSessionActive = false
    @Volatile private var generatingForLab = false
    private val chatByModel = mutableMapOf<String, List<ChatMessage>>()

    fun chatFor(modelId: String): List<ChatMessage> {
        val state = _ui.value
        return if (state.loadedModelId == modelId) state.messages else chatByModel[modelId].orEmpty()
    }

    private fun saveCurrentChat() {
        val id = loadedModelId ?: return
        chatByModel[id] = _ui.value.messages
    }

    private fun modelForBytes(bytes: Long): BenchModel? =
        BenchModels.all.firstOrNull { it.bytes == bytes }

    suspend fun initEngine() {
        try {
            engine = withContext(Dispatchers.Default) {
                AiChat.getInferenceEngine(context.applicationContext)
            }
            val existing = ModelCatalog.file(context)
            val cached = existing.exists() && existing.length() > 1_000_000L
            if (cached) {
                identity = ModelCatalog.identify(context, existing, "app cache on launch")
            }
            _ui.update {
                it.copy(
                    engineReady = true,
                    identity = identity,
                    cachedBytes = if (cached) existing.length() else 0L,
                    status = if (cached) {
                        "Engine ready. Cached GGUF is on disk but not in RAM until you Load.\n${deviceLine()}"
                    } else {
                        "Engine ready.\n${deviceLine()}\nModels load from the phone Download folder. Tap Load on a test, or Run all on Home."
                    },
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "engine init failed", t)
            _ui.update {
                it.copy(status = "Engine failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    fun destroy() {
        if (::engine.isInitialized) {
            engine.destroy()
        }
    }

    fun isCacheMatching(model: BenchModel): Boolean {
        val file = ModelCatalog.file(context)
        return file.exists() && file.length() == model.bytes
    }

    fun isLoadedMatching(model: BenchModel): Boolean {
        return _ui.value.modelReady && loadedModelId == model.id
    }

    suspend fun ensureModel(model: BenchModel): LoadOutcome = inferMutex.withLock {
        if (_ui.value.modelReady && loadedModelId == model.id) {
            _ui.update {
                it.copy(
                    status = "Already loaded: ${model.title}",
                    loadFailed = false,
                    loadedModelId = model.id,
                    cachedBytes = model.bytes,
                )
            }
            saveCurrentChat()
            return@withLock LoadOutcome.Ready
        }

        val target = DownloadModels.find(model)
            ?: ModelCatalog.file(context).takeIf { it.exists() && it.length() == model.bytes }

        if (target == null) {
            if (!DownloadModels.canReadSharedStorage() || DownloadModels.presentButUnreadable(model)) {
                _ui.update {
                    it.copy(status = DownloadModels.accessMessage(), loadFailed = false)
                }
                return@withLock LoadOutcome.NeedsDownloadAccess
            }
            val msg = DownloadModels.missingMessage(model)
            _ui.update { it.copy(status = msg, loadFailed = true) }
            return@withLock LoadOutcome.MissingFromDownload(model.filename)
        }

        saveCurrentChat()
        unloadCurrent()
        try {
            loadFromFile(
                target,
                model,
                source = if (target.parentFile?.name.equals("Download", true) ||
                    target.absolutePath.contains("/Download/")
                ) {
                    "Download/${target.name}"
                } else {
                    "app cache (${model.filename})"
                },
            )
            LoadOutcome.Ready
        } catch (t: Throwable) {
            Log.e(TAG, "ensureModel load failed", t)
            _ui.update {
                it.copy(
                    modelReady = false,
                    loadedInEngine = false,
                    busy = false,
                    loadFailed = true,
                    status = "Load failed: ${t.message ?: t.javaClass.simpleName}",
                )
            }
            LoadOutcome.MissingFromDownload(model.filename)
        }
    }

    suspend fun importPicked(uri: Uri, expected: BenchModel?) {
        val pickerName = displayName(uri)
        _ui.update { it.copy(status = "Unloading previous model, then copying $pickerName…", loadFailed = false) }
        try {
            unloadCurrent()
            val copied = copyUriToCache(uri, pickerName)
            if (expected != null && copied.length() != expected.bytes) {
                val got = copied.length()
                _ui.update {
                    it.copy(
                        modelReady = false,
                        loadedInEngine = false,
                        loadFailed = true,
                        status = "Picked $pickerName (${"%,d".format(got)} bytes) but this card wants ${expected.filename} (${"%,d".format(expected.bytes)} bytes). Pick the file named ${expected.filename}.",
                    )
                }
                return
            }
            val model = expected ?: modelForBytes(copied.length())
            if (model == null) {
                _ui.update {
                    it.copy(
                        modelReady = false,
                        loadedInEngine = false,
                        loadFailed = true,
                        status = "Picked file size does not match any known model.",
                    )
                }
                return
            }
            loadFromFile(copied, model, source = "just picked")
        } catch (t: Throwable) {
            Log.e(TAG, "load failed", t)
            _ui.update {
                it.copy(
                    modelReady = false,
                    loadedInEngine = false,
                    busy = false,
                    loadFailed = true,
                    status = buildString {
                        appendLine("Load failed: ${t.message ?: t.javaClass.simpleName}")
                        appendLine("Picked: $pickerName")
                        appendLine("If the file already copied, open this card again and tap Load — do not pick again.")
                        append(t.stackTraceToString().lineSequence().take(6).joinToString("\n"))
                    },
                )
            }
        }
    }

    suspend fun retryCached() {
        val existing = ModelCatalog.file(context)
        if (!existing.exists()) {
            _ui.update { it.copy(status = "No cached GGUF to retry.") }
            return
        }
        try {
            unloadCurrent()
            val model = modelForBytes(existing.length())
            if (model == null) {
                _ui.update { it.copy(status = "Cached file size does not match any known model.") }
                return
            }
            loadFromFile(existing, model, source = "retry cached file")
        } catch (t: Throwable) {
            Log.e(TAG, "retry load failed", t)
            _ui.update {
                it.copy(
                    modelReady = false,
                    loadedInEngine = false,
                    busy = false,
                    loadFailed = true,
                    status = "Retry failed: ${t.message ?: t.javaClass.simpleName}",
                )
            }
        }
    }

    suspend fun runShort() = runOnce(BenchPrompts.SHORT, "manual_short", addToChat = true)

    suspend fun runLong() = runOnce(BenchPrompts.long500, "manual_long", addToChat = true)

    suspend fun runPrompt(prompt: String, condition: String = "chat") =
        runOnce(prompt, condition, addToChat = true)

    private val _sweep = MutableStateFlow(SweepUi())
    val sweep: StateFlow<SweepUi> = _sweep
    private var pickerGate: CompletableDeferred<Boolean>? = null

    fun notifyPickerFinished(ok: Boolean) {
        val gate = pickerGate ?: return
        pickerGate = null
        if (!gate.isCompleted) gate.complete(ok)
        _sweep.update { it.copy(waitingForPicker = null) }
    }

    suspend fun runSweep(prompt: String) {
        if (_sweep.value.running) return
        val p = prompt.trim().ifBlank { BenchPrompts.SHORT }
        val startedAt = SystemClock.elapsedRealtime()
        val planSteps = SweepPlan.buildSteps()
        _sweep.value = SweepUi(
            running = true,
            prompt = p,
            sweepStartedAt = startedAt,
            totalSteps = SweepPlan.TOTAL_STEPS,
            steps = planSteps,
            log = buildString {
                appendLine(SweepPlan.intro)
                appendLine()
                appendLine("Your prompt: $p")
                appendLine()
                append("Starting Test 1 of ${SweepPlan.TOTAL_STEPS}…")
                appendLine()
            },
            slots = BenchModels.all.map { SweepSlot(it.id, it.title, "waiting") },
        )
        try {
            for ((index, model) in BenchModels.all.withIndex()) {
                val loadStep = SweepPlan.stepIndex(index, "load")
                beginSweepStep(loadStep, "Loading ${model.title} (${model.quant})")
                patchSlot(model.id) { it.copy(phase = "loading") }
                appendSweep("Test $loadStep/${SweepPlan.TOTAL_STEPS}: Loading ${model.title}…")
                if (!loadForSweep(model)) {
                    finishSweepStep(loadStep, "skipped")
                    patchSlot(model.id) {
                        it.copy(
                            phase = "failed",
                            error = "Not in Download: ${model.filename}. Put that file in the phone Download folder, then run again.",
                        )
                    }
                    finishSweepStep(SweepPlan.stepIndex(index, "short"), "skipped")
                    finishSweepStep(SweepPlan.stepIndex(index, "long"), "skipped")
                    appendSweep("Skipped ${model.title}.")
                    continue
                }
                finishSweepStep(loadStep, "done", lastLoadMs)

                val shortStep = SweepPlan.stepIndex(index, "short")
                beginSweepStep(shortStep, "${model.title} · your prompt")
                patchSlot(model.id) { it.copy(phase = "your prompt") }
                appendSweep("Test $shortStep/${SweepPlan.TOTAL_STEPS}: Your prompt on ${model.title}…")
                val shortStarted = SystemClock.elapsedRealtime()
                val short = runOnce(p, "sweep_short_${model.id}", addToChat = false)
                finishSweepStep(shortStep, if (short != null) "done" else "failed", SystemClock.elapsedRealtime() - shortStarted)
                patchSlot(model.id) { it.copy(shortRecord = short, phase = "long prompt") }

                val longStep = SweepPlan.stepIndex(index, "long")
                beginSweepStep(longStep, "${model.title} · long prompt (500+ tokens)")
                appendSweep("Test $longStep/${SweepPlan.TOTAL_STEPS}: Long assignment prompt on ${model.title}…")
                val longStarted = SystemClock.elapsedRealtime()
                val long = runOnce(BenchPrompts.long500, "sweep_long_${model.id}", addToChat = false)
                finishSweepStep(longStep, if (long != null) "done" else "failed", SystemClock.elapsedRealtime() - longStarted)
                val ok = short != null && long != null
                patchSlot(model.id) {
                    it.copy(
                        longRecord = long,
                        phase = if (ok) "done" else "failed",
                        error = if (ok) null else "A generate failed",
                    )
                }
                appendSweep("Finished ${model.title} (${formatElapsed(SystemClock.elapsedRealtime() - startedAt)} total so far).")
                _sweep.update { it.copy(resultRows = buildSweepResultRows()) }
            }
            val summary = buildSweepSummary()
            val rows = buildSweepResultRows()
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            val saved = SweepHistoryStore.fromSweepUi(p, elapsed, deviceLine(), _sweep.value.slots)
            SweepHistoryStore.save(context, saved)
            _sweep.update {
                it.copy(
                    running = false,
                    finished = true,
                    summary = summary,
                    resultRows = rows,
                    current = "All ${SweepPlan.TOTAL_STEPS} tests finished",
                    currentStepIndex = SweepPlan.TOTAL_STEPS,
                    elapsedTotalMs = elapsed,
                )
            }
            appendSweep("Done in ${formatElapsed(elapsed)}. Saved to device (last ${SweepHistoryStore.load(context).size} runs kept).")
        } catch (t: Throwable) {
            Log.e(TAG, "sweep failed", t)
            _sweep.update {
                it.copy(
                    running = false,
                    current = "Stopped: ${t.message ?: t.javaClass.simpleName}",
                    elapsedTotalMs = SystemClock.elapsedRealtime() - startedAt,
                )
            }
            appendSweep("Stopped: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun beginSweepStep(stepIndex: Int, headline: String) {
        _sweep.update { s ->
            s.copy(
                currentStepIndex = stepIndex,
                current = "Test $stepIndex of ${SweepPlan.TOTAL_STEPS}: $headline",
                elapsedTotalMs = if (s.sweepStartedAt > 0) SystemClock.elapsedRealtime() - s.sweepStartedAt else 0L,
                steps = s.steps.map { step ->
                    if (step.index == stepIndex) step.copy(status = "running", elapsedMs = null) else step
                },
            )
        }
    }

    private fun finishSweepStep(stepIndex: Int, status: String, elapsedMs: Long? = null) {
        _sweep.update { s ->
            s.copy(
                elapsedTotalMs = if (s.sweepStartedAt > 0) SystemClock.elapsedRealtime() - s.sweepStartedAt else 0L,
                steps = s.steps.map { step ->
                    if (step.index == stepIndex) step.copy(status = status, elapsedMs = elapsedMs) else step
                },
            )
        }
    }

    private fun buildSweepResultRows(): List<SweepResultRow> {
        val rows = mutableListOf<SweepResultRow>()
        for (slot in _sweep.value.slots) {
            val model = BenchModels.byId(slot.modelId)
            slot.shortRecord?.let { rec ->
                rows.add(
                    SweepResultRow(
                        model = model.family,
                        quant = model.quant,
                        test = "Your prompt",
                        ttft = rec.ttftMs?.let { "${it} ms" } ?: "—",
                        prefill = rec.prefillTpsEst?.let { "%.1f tok/s".format(it) } ?: "—",
                        decode = rec.decodeTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        pss = "${rec.pssKb / 1024} MB",
                        totalMs = "${rec.totalMs} ms",
                    ),
                )
            }
            slot.longRecord?.let { rec ->
                rows.add(
                    SweepResultRow(
                        model = model.family,
                        quant = model.quant,
                        test = "Long prompt",
                        ttft = rec.ttftMs?.let { "${it} ms" } ?: "—",
                        prefill = rec.prefillTpsEst?.let { "%.1f tok/s".format(it) } ?: "—",
                        decode = rec.decodeTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        pss = "${rec.pssKb / 1024} MB",
                        totalMs = "${rec.totalMs} ms",
                    ),
                )
            }
        }
        return rows
    }

    private fun formatElapsed(ms: Long): String {
        val sec = ms / 1000
        val min = sec / 60
        return if (min > 0) "${min}m ${sec % 60}s" else "${sec}s"
    }

    private suspend fun loadForSweep(model: BenchModel): Boolean {
        while (true) {
            when (val outcome = ensureModel(model)) {
                LoadOutcome.Ready -> return true
                is LoadOutcome.MissingFromDownload -> {
                    _sweep.update { it.copy(waitingForPicker = null) }
                    appendSweep(DownloadModels.missingMessage(model))
                    return false
                }
                LoadOutcome.NeedsDownloadAccess -> {
                    _sweep.update {
                        it.copy(
                            waitingForPicker = model.id,
                            current = "Allow access to the Download folder",
                        )
                    }
                    appendSweep(DownloadModels.accessMessage())
                    val gate = CompletableDeferred<Boolean>()
                    pickerGate = gate
                    val granted = gate.await()
                    if (!granted) return false
                }
            }
        }
    }

    private fun appendSweep(line: String) {
        _sweep.update { it.copy(log = it.log + line + "\n") }
    }

    private fun patchSlot(id: String, transform: (SweepSlot) -> SweepSlot) {
        _sweep.update { s -> s.copy(slots = s.slots.map { if (it.modelId == id) transform(it) else it }) }
    }

    private fun buildSweepSummary(): String {
        val prompt = _sweep.value.prompt
        return buildString {
            appendLine("Assignment A — same prompt on every model / quant")
            appendLine("Device: ${deviceLine()}")
            appendLine("Your prompt: $prompt")
            appendLine("Long prompt: assignment 500+ token briefing (prefill / TTFT).")
            appendLine()
            for (slot in _sweep.value.slots) {
                appendLine("— ${slot.title} —")
                if (slot.error != null) appendLine("  ${slot.error}")
                slot.shortRecord?.let { rec ->
                    appendLine("  Your prompt:  TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB  load ${rec.loadMs ?: "—"} ms")
                    appendLine("  Reply: ${rec.outputPreview.take(280).replace('\n', ' ')}")
                }
                slot.longRecord?.let { rec ->
                    appendLine("  Long prompt: TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB")
                    appendLine("  Reply: ${rec.outputPreview.take(180).replace('\n', ' ')}")
                }
                appendLine()
            }
            appendLine("How to read this: TTFT is wait until the first word. Prefill is prompt ingestion speed (estimated as prompt tokens ÷ TTFT). Decode is tokens after the first. PSS is RAM.")
            appendLine("20 consecutive runs (thermal) are on the Results page from the official benches, not re-run here.")
        }
    }

    suspend fun newChat() {
        val id = loadedModelId ?: return
        val file = loadedModelFile ?: return
        if (!_ui.value.modelReady) return
        val model = runCatching { BenchModels.byId(id) }.getOrNull() ?: return
        chatByModel[id] = emptyList()
        saveCurrentChat()
        unloadCurrent()
        loadFromFile(file, model, source = "new chat")
        _ui.update { it.copy(messages = emptyList(), lastRecord = null, streamingOutput = "") }
    }

    suspend fun runSustained20() {
        runSustained20Internal(logAsLab = false)
    }

    private suspend fun runSustained20Internal(logAsLab: Boolean) {
        if (!_ui.value.modelReady) {
            if (logAsLab) labLog.line("FAIL 20-run: model not ready")
            return
        }
        val wallStart = SystemClock.elapsedRealtime()
        val batteryStart = ProcessMetrics.batteryPct(context)
        val chargeStart = ProcessMetrics.chargeCounterUah(context)
        val chargingStart = ProcessMetrics.isCharging(context)
        labLog.line(
            "20-run START battery=$batteryStart% charging=$chargingStart uAh=$chargeStart " +
                ProcessMetrics.snapshotLine(context),
        )
        if (chargingStart) {
            labLog.line("WARN charging=true — % drain is not a valid unplugged number")
        }
        repeat(20) { i ->
            labLog.line("20-run ${i + 1}/20 start")
            val rec = runOnce(BenchPrompts.long500, "sustained_${i + 1}/20", addToChat = false)
            labLog.line(
                "20-run ${i + 1}/20 ttft=${rec?.ttftMs} decode=${rec?.decodeTps} pss=${rec?.pssKb} " +
                    "battery=${rec?.batteryPct}%",
            )
            val file = loadedModelFile
            if (file != null && i < 19) {
                engine.cleanUp()
                engine.loadModel(file.absolutePath)
            }
        }
        val batteryEnd = ProcessMetrics.batteryPct(context)
        val chargeEnd = ProcessMetrics.chargeCounterUah(context)
        val chargingEnd = ProcessMetrics.isCharging(context)
        val elapsedMin = (SystemClock.elapsedRealtime() - wallStart) / 60000.0
        val deltaPct = if (batteryStart != null && batteryEnd != null) batteryEnd - batteryStart else null
        val summary =
            "20-run DONE in ${"%.1f".format(elapsedMin)} min. " +
                "battery $batteryStart% → $batteryEnd% (Δ ${deltaPct ?: "—"}) " +
                "charging $chargingStart → $chargingEnd uAh $chargeStart → $chargeEnd"
        labLog.line(summary)
        if (chargingStart || chargingEnd) {
            labLog.line("INVALID drain for assignment table because USB/wireless charging was on.")
        }
        _ui.update { it.copy(status = summary) }
        _lab.update { it.copy(status = summary) }
    }

    suspend fun runLab(scenario: LabScenario) {
        if (_lab.value.running || inferMutex.isLocked) {
            labLog.line("SKIP ${scenario.id}: already running or engine busy")
            _lab.update { it.copy(status = "Busy — wait for the current run to finish.") }
            return
        }
        _lab.update { it.copy(running = true, scenarioId = scenario.id, status = "Starting ${scenario.title}…") }
        labSessionActive = true
        labLog.section(scenario.title)
        labLog.line("device=${deviceLine()}")
        labLog.line("model=${BenchModels.qwenQ4.title} file=${BenchModels.qwenQ4.filename}")
        labLog.line("snapshot ${ProcessMetrics.snapshotLine(context)}")
        if (scenario == LabScenario.DRAIN20 && ProcessMetrics.isCharging(context)) {
            labLog.line("WARN still charging — drain % will be INVALID. Unplug USB, then re-run.")
            _lab.update {
                it.copy(
                    running = false,
                    status = "Unplug USB (and wireless charging) first. Drain % is invalid while plugged.",
                )
            }
            labSessionActive = false
            return
        }
        if (scenario == LabScenario.SAVER && !ProcessMetrics.powerSave(context)) {
            labLog.line("WARN powerSave=false — turn on Battery saver in Settings, then re-run.")
            _lab.update {
                it.copy(
                    running = false,
                    status = "Turn on Battery saver (Power saving), then tap this card again.",
                )
            }
            labSessionActive = false
            return
        }
        try {
            when (val outcome = ensureModel(BenchModels.qwenQ4)) {
                LoadOutcome.Ready -> Unit
                LoadOutcome.NeedsDownloadAccess -> {
                    labLog.line("FAIL needs Download access")
                    _lab.update { it.copy(running = false, status = "Allow Download access, then retry.") }
                    return
                }
                is LoadOutcome.MissingFromDownload -> {
                    labLog.line("FAIL missing ${outcome.filename}")
                    _lab.update { it.copy(running = false, status = "Put ${outcome.filename} in Download, then retry.") }
                    return
                }
            }
            labLog.line("model loaded loadMs=$lastLoadMs")
            labLog.line("snapshot ${ProcessMetrics.snapshotLine(context)}")
            when (scenario) {
                LabScenario.DRAIN20 -> runSustained20Internal(logAsLab = true)
                LabScenario.SAVER, LabScenario.PRESSURE, LabScenario.COLD, LabScenario.HOT -> {
                    repeat(scenario.generations) { i ->
                        labLog.line("gen ${i + 1}/${scenario.generations} start ${ProcessMetrics.snapshotLine(context)}")
                        val rec = runOnce(BenchPrompts.long500, "${scenario.id}_${i + 1}", addToChat = false)
                        labLog.line("gen ${i + 1} result ${rec?.toReadable()?.replace('\n', ' ') ?: "NULL"}")
                    }
                }
                LabScenario.BACKGROUND -> {
                    labLog.line("BACKGROUND: generation starting — press Home within 1s")
                    _lab.update { it.copy(status = "Generating — press Home now, then return.") }
                    val rec = runOnce(BenchPrompts.long500, "background_mid_gen", addToChat = false)
                    labLog.line("BACKGROUND result ${rec?.toReadable()?.replace('\n', ' ') ?: "NULL"}")
                }
            }
            val summary = "Done ${scenario.title}. ${ProcessMetrics.snapshotLine(context)}"
            labLog.line(summary)
            _lab.update { it.copy(running = false, status = summary) }
            _ui.update { it.copy(status = summary) }
        } catch (t: Throwable) {
            labLog.line("FAIL ${t.javaClass.simpleName}: ${t.message}")
            _lab.update { it.copy(running = false, status = "Failed: ${t.message ?: t.javaClass.simpleName}") }
        } finally {
            generatingForLab = false
            labSessionActive = false
        }
    }

    fun onAppMovedToBackground() {
        if (!labSessionActive && !generatingForLab) return
        labLog.line("lifecycle ON_STOP (app backgrounded) generating=$generatingForLab ${_ui.value.status}")
        labLog.line("snapshot ${ProcessMetrics.snapshotLine(context)}")
    }

    fun onAppMovedToForeground() {
        if (!labSessionActive && !generatingForLab) return
        labLog.line("lifecycle ON_START (app foreground) generating=$generatingForLab ${_ui.value.status}")
        labLog.line("snapshot ${ProcessMetrics.snapshotLine(context)}")
    }

    fun shareLabIntent(): Intent {
        val bundle = File(labLog.file.parentFile, "ordo-lab-share.txt")
        bundle.writeText(
            buildString {
                appendLine("=== assignment lab log ===")
                append(labLog.readAll())
                appendLine()
                appendLine("=== bench readable ===")
                append(runLog.shareText())
            },
        )
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            bundle,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            clipData = android.content.ClipData.newRawUri("lab log", uri)
            putExtra(Intent.EXTRA_SUBJECT, "Ordo assignment lab log")
            putExtra(Intent.EXTRA_TEXT, "Ordo assignment lab log attached (assignment-lab-log + bench).")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun sweepHistory(): List<SavedSweepRun> = SweepHistoryStore.load(context)

    fun shareIntent(): Intent {
        val bundle = File(runLog.file.parentFile, "ordo-bench-share.txt")
        bundle.writeText(runLog.shareText())
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            bundle,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Ordo LLM bench log")
            putExtra(Intent.EXTRA_TEXT, runLog.shareText())
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun lastResultSheetBody(): String {
        val rec = _ui.value.lastRecord
        val msgs = _ui.value.messages
        if (msgs.isNotEmpty()) {
            return buildString {
                if (rec != null) {
                    appendLine(rec.toReadable())
                    appendLine("=== chat ===")
                }
                for (msg in msgs) {
                    appendLine(if (msg.fromUser) "You:" else "Model:")
                    appendLine(msg.text.ifBlank { "(empty)" })
                    msg.metrics?.let { appendLine(it) }
                    appendLine()
                }
            }
        }
        val stream = _ui.value.streamingOutput
        if (rec == null && stream.isBlank()) return "No generation yet."
        return buildString {
            if (rec != null) {
                appendLine(rec.toReadable())
                appendLine("=== full output ===")
                append(rec.outputPreview.ifBlank { stream })
            } else {
                append(stream)
            }
        }
    }

    private suspend fun unloadCurrent() {
        if (!::engine.isInitialized) return
        _ui.update { it.copy(modelReady = false, loadedInEngine = false) }
        withContext(Dispatchers.IO) {
            try {
                engine.cleanUp()
            } catch (t: Throwable) {
                Log.w(TAG, "cleanUp before load", t)
            }
        }
    }

    private suspend fun loadFromFile(file: File, model: BenchModel, source: String) {
        val id = ModelCatalog.identify(context, file, source, model.filename)
        identity = id
        loadedModelName = id.logName()
        loadedModelId = model.id
        val restored = chatByModel[model.id].orEmpty()
        _ui.update {
            it.copy(
                identity = id,
                cachedBytes = model.bytes,
                loadedModelId = model.id,
                loadedInEngine = false,
                modelReady = false,
                busy = true,
                loadFailed = false,
                messages = restored,
                lastRecord = null,
                streamingOutput = "",
                status = "Unloading previous model, loading ${model.title}…",
            )
        }
        val loadStarted = SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO) {
            try {
                engine.cleanUp()
            } catch (t: Throwable) {
                Log.w(TAG, "cleanUp before load", t)
            }
            engine.loadModel(file.absolutePath)
        }
        lastLoadMs = SystemClock.elapsedRealtime() - loadStarted
        loadedModelFile = file
        _ui.update {
            it.copy(
                modelReady = true,
                loadedInEngine = true,
                busy = false,
                identity = id,
                cachedBytes = model.bytes,
                loadedModelId = model.id,
                messages = restored,
                status = "Loaded ${model.title} in ${lastLoadMs} ms. Type a prompt below.\n${deviceLine()}",
            )
        }
    }

    private suspend fun runOnce(prompt: String, condition: String, addToChat: Boolean): RunRecord? {
        if (!_ui.value.modelReady || prompt.isBlank()) return null
        return inferMutex.withLock {
            val userId = nextMessageId++
            val assistantId = nextMessageId++
            val userText = displayPrompt(prompt)
            _ui.update {
                val start = if (addToChat) {
                    it.messages + ChatMessage(userId, true, userText) +
                        ChatMessage(assistantId, false, "", streaming = true)
                } else {
                    it.messages
                }
                it.copy(
                    busy = true,
                    streamingOutput = "",
                    messages = start,
                    status = "Generating ($condition)…",
                )
            }
            generatingForLab = labSessionActive
            try {
                val promptTokEst = (prompt.length / 4).coerceAtLeast(1)
                val record = collectGeneration(prompt, condition, promptTokEst, assistantId.takeIf { addToChat })
                runLog.append(record)
                Log.i(TAG, record.toReadable())
                val metrics = "TTFT ${record.ttftMs ?: "—"} ms · prefill ≈ ${record.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s · decode ≈ ${record.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s · PSS ${record.pssKb / 1024} MB"
                _ui.update { state ->
                    state.copy(
                        lastRecord = record,
                        streamingOutput = record.outputPreview,
                        messages = if (addToChat) {
                            state.messages.map { msg ->
                                if (msg.id == assistantId) {
                                    msg.copy(text = record.outputPreview, metrics = metrics, streaming = false)
                                } else {
                                    msg
                                }
                            }
                        } else {
                            state.messages
                        },
                        status = buildString {
                            append("Logged $condition. tokens=${record.outputTokens}")
                            append("  TTFT=${record.ttftMs ?: "-"} ms")
                            append("  total=${record.totalMs} ms")
                            append("  prefill≈${record.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "-"} tok/s")
                            append("  decode≈${record.decodeTps?.let { v -> "%.1f".format(v) } ?: "-"} tok/s")
                        },
                    )
                }
                saveCurrentChat()
                record
            } catch (t: Throwable) {
                Log.e(TAG, "generate failed", t)
                _ui.update { state ->
                    state.copy(
                        status = "Generate failed: ${t.message ?: t.javaClass.simpleName}",
                        messages = state.messages.map { msg ->
                            if (msg.id == assistantId && msg.streaming) {
                                msg.copy(text = "Generate failed: ${t.message ?: t.javaClass.simpleName}", streaming = false)
                            } else {
                                msg
                            }
                        },
                    )
                }
                saveCurrentChat()
                null
            } finally {
                generatingForLab = false
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    private fun displayPrompt(prompt: String): String {
        if (prompt.length <= 360) return prompt
        return "(Long prompt, ${prompt.length} chars / ~${prompt.length / 4} tok)\n${prompt.take(160)}…"
    }

    private suspend fun collectGeneration(
        prompt: String,
        condition: String,
        promptTokEst: Int,
        streamingAssistantId: Long?,
    ): RunRecord = withContext(Dispatchers.Default) {
        val started = SystemClock.elapsedRealtime()
        var ttftMs: Long? = null
        var tokenCount = 0
        val out = StringBuilder()
        engine.sendUserPrompt(prompt, predictLength = PREDICT_LEN).collect { token ->
            tokenCount++
            if (ttftMs == null) {
                ttftMs = SystemClock.elapsedRealtime() - started
            }
            out.append(token)
            val snapshot = out.toString()
            _ui.update { state ->
                val msgs = if (streamingAssistantId != null) {
                    state.messages.map { msg ->
                        if (msg.id == streamingAssistantId) msg.copy(text = snapshot, streaming = true) else msg
                    }
                } else {
                    state.messages
                }
                state.copy(streamingOutput = snapshot, messages = msgs)
            }
        }
        val totalMs = SystemClock.elapsedRealtime() - started
        val firstTokenMs = ttftMs
        val decodeTps = if (tokenCount > 1 && firstTokenMs != null && totalMs > firstTokenMs) {
            (tokenCount - 1) * 1000.0 / (totalMs - firstTokenMs).coerceAtLeast(1)
        } else {
            null
        }
        val prefillTps = if (firstTokenMs != null && firstTokenMs > 0) {
            promptTokEst * 1000.0 / firstTokenMs
        } else {
            null
        }
        val (rss, pss, avail) = ProcessMetrics.snapshot(context)
        RunRecord(
            wallIso = RunLog.isoNow(),
            condition = condition,
            model = loadedModelName,
            loadMs = lastLoadMs,
            promptChars = prompt.length,
            promptTokensEst = promptTokEst,
            outputTokens = tokenCount,
            ttftMs = firstTokenMs,
            totalMs = totalMs,
            prefillTpsEst = prefillTps,
            decodeTps = decodeTps,
            rssKb = rss,
            pssKb = pss,
            availRamMb = avail,
            batteryPct = ProcessMetrics.batteryPct(context),
            chargeCounterUah = ProcessMetrics.chargeCounterUah(context),
            outputPreview = out.toString(),
        )
    }

    private suspend fun copyUriToCache(uri: Uri, pickerName: String): File = withContext(Dispatchers.IO) {
        val expected = declaredSize(uri) ?: 0L
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected GGUF")
        copyStreamToCache(input, expected, pickerName)
    }

    private suspend fun copyStreamToCache(
        input: java.io.InputStream,
        expected: Long,
        pickerName: String,
    ): File {
        val dir = File(context.filesDir, "models").also { it.mkdirs() }
        val target = File(dir, "chat.gguf")
        val tmp = File(dir, "chat.gguf.tmp")
        if (tmp.exists()) tmp.delete()
        input.use { stream ->
            tmp.outputStream().use { output ->
                val buf = ByteArray(1024 * 1024)
                var copied = 0L
                var lastUi = 0L
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    copied += n
                    if (copied - lastUi >= 32L * 1024 * 1024) {
                        lastUi = copied
                        val mb = copied / (1024 * 1024)
                        val total = if (expected > 0) " / ${expected / (1024 * 1024)} MiB" else ""
                        _ui.update { it.copy(status = "Copying $pickerName… $mb MiB$total") }
                    }
                }
            }
        }
        if (expected > 0 && tmp.length() != expected) {
            tmp.delete()
            throw IOException("Copy truncated: got ${tmp.length()} bytes, expected $expected")
        }
        if (tmp.length() < 1_000_000L) {
            tmp.delete()
            throw IOException("Copy too small: ${tmp.length()} bytes")
        }
        if (target.exists() && !target.delete()) {
            tmp.delete()
            throw IOException("Could not replace previous cached GGUF")
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        ModelCatalog.rememberPicker(context, pickerName, target.length())
        return target
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment ?: "model.gguf"
    }

    private fun declaredSize(uri: Uri): Long? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val size = cursor.getLong(idx)
                    if (size > 0) return size
                }
            }
        return null
    }

    companion object {
        private const val TAG = "OrdoLlm"
        private const val PREDICT_LEN = 128

        fun deviceLine(): String {
            return "${Build.MODEL}  Android ${Build.VERSION.RELEASE}  ${Build.SOC_MODEL}"
        }
    }
}
