package com.ordo.takehome

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.ordo.takehome.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var engine: InferenceEngine
    private lateinit var runLog: RunLog

    private var modelReady = false
    private var generating = false
    private var loadedModelName = ""
    private var lastLoadMs: Long? = null
    private var loadedModelFile: File? = null
    private var identity: ModelIdentity? = null
    private val inferMutex = Mutex()

    private val importModel = registerForActivityResult(OpenGgufDocument()) { uri ->
        uri?.let { importAndLoad(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        runLog = RunLog(this)

        binding.pickModelButton.setOnClickListener {
            importModel.launch(arrayOf("*/*"))
        }
        binding.retryLoadButton.setOnClickListener {
            lifecycleScope.launch { retryCached() }
        }
        binding.generateButton.setOnClickListener {
            lifecycleScope.launch { runOnce("manual") }
        }
        binding.bench20Button.setOnClickListener {
            lifecycleScope.launch { runSustained20() }
        }
        binding.shareButton.setOnClickListener { shareLog() }
        binding.longPromptButton.setOnClickListener {
            binding.promptInput.setText(BenchPrompts.long500)
        }
        binding.a11yButton.setOnClickListener { startPart2A11y() }

        refreshBanner(loaded = false)
        lifecycleScope.launch {
            try {
                engine = withContext(Dispatchers.Default) {
                    AiChat.getInferenceEngine(applicationContext)
                }
                binding.pickModelButton.isEnabled = true
                val existing = ModelCatalog.file(this@MainActivity)
                if (existing.exists() && existing.length() > 1_000_000L) {
                    loadFromFile(existing, source = "app cache on launch")
                } else {
                    binding.statusText.text =
                        "Engine ready.\n${deviceLine()}\nPick a GGUF from Download (☰ → Internal storage → Download)."
                }
                handleLaunchExtras(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "engine init failed", t)
                binding.statusText.text = "Engine failed: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (intent?.getBooleanExtra(EXTRA_SHOW_A11Y, false) == true) {
            showA11yDump()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchExtras(intent)
        if (intent.getBooleanExtra(EXTRA_SHOW_A11Y, false)) {
            showA11yDump()
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) {
            engine.destroy()
        }
        super.onDestroy()
    }

    private fun handleLaunchExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_RUN_BENCH20, false) == true && modelReady) {
            lifecycleScope.launch { runSustained20() }
        }
    }

    private fun importAndLoad(uri: Uri) {
        val pickerName = displayName(uri)
        binding.statusText.text = "Unloading previous model, then copying $pickerName…"
        lifecycleScope.launch {
            try {
                unloadCurrent()
                val copied = copyToPrivateFile(uri, pickerName)
                loadFromFile(copied, source = "just picked", pickerOverride = pickerName)
            } catch (t: Throwable) {
                Log.e(TAG, "load failed", t)
                modelReady = false
                refreshBanner(loaded = false)
                setBusy(false)
                binding.statusText.text = buildString {
                    appendLine("Load failed: ${t.message ?: t.javaClass.simpleName}")
                    appendLine("Picked: $pickerName")
                    appendLine("If the file already copied, tap Retry load — do not pick again.")
                    append(t.stackTraceToString().lineSequence().take(6).joinToString("\n"))
                }
                Toast.makeText(this@MainActivity, "Model load failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun retryCached() {
        val existing = ModelCatalog.file(this)
        if (!existing.exists()) {
            binding.statusText.text = "No cached GGUF to retry."
            return
        }
        try {
            unloadCurrent()
            loadFromFile(existing, source = "retry cached file")
        } catch (t: Throwable) {
            Log.e(TAG, "retry load failed", t)
            modelReady = false
            refreshBanner(loaded = false)
            setBusy(false)
            binding.statusText.text =
                "Retry failed: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    private suspend fun unloadCurrent() {
        if (!::engine.isInitialized) return
        modelReady = false
        withContext(Dispatchers.IO) {
            try {
                engine.cleanUp()
            } catch (t: Throwable) {
                Log.w(TAG, "cleanUp before load", t)
            }
        }
    }

    private suspend fun loadFromFile(file: File, source: String, pickerOverride: String? = null) {
        val id = ModelCatalog.identify(this, file, source, pickerOverride)
        identity = id
        loadedModelName = id.logName()
        refreshBanner(loaded = false)
        setBusy(true)
        binding.statusText.text = "Loading ${id.logName()} into llama.cpp…"
        val loadStarted = SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO) {
            engine.loadModel(file.absolutePath)
        }
        lastLoadMs = SystemClock.elapsedRealtime() - loadStarted
        loadedModelFile = file
        modelReady = true
        refreshBanner(loaded = true)
        setBusy(false)
        binding.statusText.text =
            "Engine load ${lastLoadMs} ms.\n${deviceLine()}\nPrompt box below is a question, not the model name."
    }

    private fun refreshBanner(loaded: Boolean) {
        val file = ModelCatalog.file(this)
        if (!file.exists() || file.length() < 1_000_000L) {
            binding.modelBanner.text = getString(R.string.model_unknown)
            binding.retryLoadButton.visibility = View.GONE
            return
        }
        val id = identity ?: ModelCatalog.identify(this, file, "app cache")
        identity = id
        binding.modelBanner.text = id.bannerText(loaded)
        binding.retryLoadButton.visibility = if (loaded) View.GONE else View.VISIBLE
        binding.retryLoadButton.isEnabled = !loaded
    }

    private suspend fun runSustained20() {
        if (!modelReady) return
        if (inferMutex.isLocked) return
        val batteryStart = ProcessMetrics.batteryPct(this)
        val chargeStart = ProcessMetrics.chargeCounterUah(this)
        withContext(Dispatchers.Main) {
            binding.promptInput.setText(BenchPrompts.long500)
        }
        repeat(20) { i ->
            runOnce("sustained_${i + 1}/20")
            val file = loadedModelFile
            if (file != null && i < 19) {
                engine.cleanUp()
                engine.loadModel(file.absolutePath)
            }
        }
        val batteryEnd = ProcessMetrics.batteryPct(this)
        val chargeEnd = ProcessMetrics.chargeCounterUah(this)
        withContext(Dispatchers.Main) {
            binding.statusText.text =
                "20-run bench done. battery $batteryStart% → $batteryEnd%  uAh $chargeStart → $chargeEnd"
        }
    }

    private suspend fun runOnce(condition: String) {
        val prompt = withContext(Dispatchers.Main) {
            binding.promptInput.text?.toString()?.trim().orEmpty()
        }
        if (!modelReady || prompt.isEmpty()) return

        inferMutex.withLock {
            generating = true
            withContext(Dispatchers.Main) {
                setBusy(true)
                binding.outputText.text = ""
                binding.statusText.text = "Generating ($condition)…"
            }
            try {
                val promptTokEst = (prompt.length / 4).coerceAtLeast(1)
                val record = collectGeneration(prompt, condition, promptTokEst)
                runLog.append(record)
                Log.i(TAG, record.toReadable())
                withContext(Dispatchers.Main) {
                    binding.statusText.text = buildString {
                        append("Logged $condition. tokens=${record.outputTokens}")
                        append("  TTFT=${record.ttftMs ?: "-"} ms")
                        append("  total=${record.totalMs} ms")
                        append("  prefill≈${record.prefillTpsEst?.let { "%.1f".format(it) } ?: "-"} tok/s")
                        append("  decode≈${record.decodeTps?.let { "%.1f".format(it) } ?: "-"} tok/s")
                    }
                    binding.outputText.text = record.outputPreview
                }
            } catch (t: Throwable) {
                Log.e(TAG, "generate failed", t)
                withContext(Dispatchers.Main) {
                    binding.statusText.text = "Generate failed: ${t.message ?: t.javaClass.simpleName}"
                }
            } finally {
                generating = false
                withContext(Dispatchers.Main) { setBusy(false) }
            }
        }
    }

    private suspend fun collectGeneration(
        prompt: String,
        condition: String,
        promptTokEst: Int,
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
            withContext(Dispatchers.Main) {
                binding.outputText.text = out.toString()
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
        val (rss, pss, avail) = ProcessMetrics.snapshot(this@MainActivity)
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
            batteryPct = ProcessMetrics.batteryPct(this@MainActivity),
            chargeCounterUah = ProcessMetrics.chargeCounterUah(this@MainActivity),
            outputPreview = out.toString(),
        )
    }

    private fun shareLog() {
        val bundle = File(runLog.file.parentFile, "ordo-bench-share.txt")
        bundle.writeText(runLog.shareText())
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", bundle)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Ordo LLM bench log")
            putExtra(Intent.EXTRA_TEXT, runLog.shareText())
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_log)))
    }

    private fun setBusy(busy: Boolean) {
        val cached = ModelCatalog.file(this).exists()
        val enable = !busy && modelReady
        binding.generateButton.isEnabled = enable
        binding.bench20Button.isEnabled = enable
        binding.pickModelButton.isEnabled = !busy
        binding.retryLoadButton.isEnabled = !busy && cached && !modelReady
        binding.promptInput.isEnabled = modelReady && !busy
        binding.longPromptButton.isEnabled = !busy
        binding.shareButton.isEnabled = true
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment ?: "model.gguf"
    }

    private fun declaredSize(uri: Uri): Long? {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val size = cursor.getLong(idx)
                    if (size > 0) return size
                }
            }
        return null
    }

    private suspend fun copyToPrivateFile(uri: Uri, pickerName: String): File = withContext(Dispatchers.IO) {
        val dir = File(filesDir, "models").also { it.mkdirs() }
        val target = File(dir, "chat.gguf")
        val tmp = File(dir, "chat.gguf.tmp")
        if (tmp.exists()) tmp.delete()
        val expected = declaredSize(uri)
        val input = contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected GGUF")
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
                        val total = expected?.let { " / ${it / (1024 * 1024)} MiB" }.orEmpty()
                        withContext(Dispatchers.Main) {
                            binding.statusText.text = "Copying $pickerName… $mb MiB$total"
                        }
                    }
                }
            }
        }
        if (expected != null && tmp.length() != expected) {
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
        ModelCatalog.rememberPicker(this@MainActivity, pickerName, target.length())
        target
    }

    private fun startPart2A11y() {
        if (!OrdoA11yService.isEnabled(this)) {
            binding.statusText.text =
                "Part 2: enable “Ordo Settings tapper” in Accessibility, then tap this button again."
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        File(filesDir, "results/a11y-log.txt").delete()
        OrdoA11yService.requestSettingsBluetooth()
        binding.statusText.text = "Part 2: opening Settings, dumping the tree, tapping Bluetooth…"
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    private fun showA11yDump() {
        val dir = File(filesDir, "results")
        val log = File(dir, "a11y-log.txt")
        val bluetooth = File(dir, "a11y-tree-bluetooth.txt")
        val after = File(dir, "a11y-tree-after-tap.txt")
        val connections = File(dir, "a11y-tree-connections.txt")
        val settings = File(dir, "a11y-tree-settings.txt")
        binding.statusText.text = OrdoA11yService.lastResult.ifBlank { "Part 2 finished. See dump below." }
        binding.outputText.text = buildString {
            if (log.exists()) {
                appendLine("=== a11y log ===")
                append(log.readText())
                appendLine()
            }
            fun add(title: String, f: File) {
                if (!f.exists()) return
                appendLine("=== $title ===")
                appendLine(f.readText())
            }
            add("Bluetooth page", bluetooth)
            add("right after tap (may be a Samsung tip overlay)", after)
            add("Connections", connections)
            add("Settings home", settings)
        }
    }

    private fun deviceLine(): String {
        return "${Build.MODEL}  Android ${Build.VERSION.RELEASE}  ${Build.SOC_MODEL}"
    }

    companion object {
        private const val TAG = "OrdoLlm"
        private const val PREDICT_LEN = 128
        const val EXTRA_RUN_BENCH20 = "run_bench20"
        const val EXTRA_SHOW_A11Y = "show_a11y"
    }
}

private class OpenGgufDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return super.createIntent(context, input).apply {
            val downloads = Uri.parse(
                "content://com.android.externalstorage.documents/document/primary%3ADownload",
            )
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloads)
        }
    }
}
