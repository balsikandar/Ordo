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
)

class LlmController(private val context: Context) {

    private val _ui = MutableStateFlow(LlmUiState())
    val ui: StateFlow<LlmUiState> = _ui

    val runLog = RunLog(context)
    private val inferMutex = Mutex()
    private lateinit var engine: InferenceEngine
    private var loadedModelName = ""
    private var lastLoadMs: Long? = null
    private var loadedModelFile: File? = null
    private var identity: ModelIdentity? = null
    private var nextMessageId = 1L
    private var loadedModelId: String? = null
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
        _sweep.value = SweepUi(
            running = true,
            prompt = p,
            log = "Starting the same tests on all four GGUFs.\nYour prompt, then the long assignment prompt, on Qwen Q4 / Qwen Q8 / Llama Q4 / Llama Q8.\n20-run is skipped here (already on Results; would take ~40 minutes).\n\n",
            slots = BenchModels.all.map { SweepSlot(it.id, it.title, "waiting") },
        )
        try {
            for ((index, model) in BenchModels.all.withIndex()) {
                patchSlot(model.id) { it.copy(phase = "loading") }
                appendSweep("(${index + 1}/4) Loading ${model.title}…")
                _sweep.update { it.copy(current = "Loading ${model.title}") }
                if (!loadForSweep(model)) {
                    patchSlot(model.id) {
                        it.copy(
                            phase = "failed",
                            error = "Not in Download: ${model.filename}. Put that file in the phone Download folder, then run again.",
                        )
                    }
                    appendSweep("Skipped ${model.title}.")
                    continue
                }
                patchSlot(model.id) { it.copy(phase = "your prompt") }
                appendSweep("Your prompt on ${model.title}…")
                _sweep.update { it.copy(current = "${model.title} · your prompt") }
                val short = runOnce(p, "sweep_short_${model.id}", addToChat = false)
                patchSlot(model.id) { it.copy(shortRecord = short, phase = "long prompt") }
                appendSweep("Long assignment prompt on ${model.title}…")
                _sweep.update { it.copy(current = "${model.title} · long prompt (500+ tokens)") }
                val long = runOnce(BenchPrompts.long500, "sweep_long_${model.id}", addToChat = false)
                val ok = short != null && long != null
                patchSlot(model.id) {
                    it.copy(
                        longRecord = long,
                        phase = if (ok) "done" else "failed",
                        error = if (ok) null else "A generate failed",
                    )
                }
                appendSweep("Finished ${model.title}.")
            }
            val summary = buildSweepSummary()
            _sweep.update {
                it.copy(running = false, finished = true, summary = summary, current = "Done")
            }
            appendSweep("All four finished. Scroll down for the assignment-style table.")
        } catch (t: Throwable) {
            Log.e(TAG, "sweep failed", t)
            _sweep.update {
                it.copy(running = false, current = "Stopped: ${t.message ?: t.javaClass.simpleName}")
            }
            appendSweep("Stopped: ${t.message ?: t.javaClass.simpleName}")
        }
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
                    appendLine("  Your prompt:  TTFT ${rec.ttftMs ?: "—"} ms  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB  load ${rec.loadMs ?: "—"} ms")
                    appendLine("  Reply: ${rec.outputPreview.take(280).replace('\n', ' ')}")
                }
                slot.longRecord?.let { rec ->
                    appendLine("  Long prompt: TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB")
                    appendLine("  Reply: ${rec.outputPreview.take(180).replace('\n', ' ')}")
                }
                appendLine()
            }
            appendLine("How to read this: TTFT is wait until the first word. Prefill is swallowing the long prompt. Decode is words after that. PSS is RAM. Q8 is the bigger file — on this phone it was often faster on the long prompt, not slower.")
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
        if (!_ui.value.modelReady) return
        if (inferMutex.isLocked) return
        val batteryStart = ProcessMetrics.batteryPct(context)
        val chargeStart = ProcessMetrics.chargeCounterUah(context)
        repeat(20) { i ->
            runOnce(BenchPrompts.long500, "sustained_${i + 1}/20", addToChat = false)
            val file = loadedModelFile
            if (file != null && i < 19) {
                engine.cleanUp()
                engine.loadModel(file.absolutePath)
            }
        }
        val batteryEnd = ProcessMetrics.batteryPct(context)
        val chargeEnd = ProcessMetrics.chargeCounterUah(context)
        _ui.update {
            it.copy(
                status = "20-run bench done. battery $batteryStart% → $batteryEnd%  uAh $chargeStart → $chargeEnd",
            )
        }
    }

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
