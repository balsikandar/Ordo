package com.ordo.takehome

import android.content.Context
import java.io.File

data class ModelIdentity(
    val pickerName: String?,
    val gguf: GgufInfo?,
    val bytes: Long,
    val source: String,
) {
    fun bannerText(loaded: Boolean): String {
        val known = knownBySize(bytes)
        val title = gguf?.displayTitle()
            ?: known
            ?: pickerName
            ?: "cached chat.gguf (name unknown)"
        val picker = pickerName?.takeIf { it.isNotBlank() && it != title }
        val arch = gguf?.architecture
        val status = if (loaded) "LOADED IN ENGINE" else "ON DISK — not in engine yet"
        return buildString {
            appendLine(status)
            appendLine(title)
            if (picker != null) appendLine("File picked: $picker")
            if (arch != null) appendLine("Architecture: $arch")
            appendLine("Size: ${"%,d".format(bytes)} bytes  (${bytes / (1024 * 1024)} MiB)")
            appendLine("App copy: files/models/chat.gguf")
            append("Source: $source")
        }
    }

    fun logName(): String {
        val title = gguf?.displayTitle()
        val picker = pickerName
        val known = knownBySize(bytes)
        return listOfNotNull(title, picker, known).firstOrNull { !it.isNullOrBlank() }
            ?: "chat.gguf"
    }
}

object ModelCatalog {
    const val MODEL_RELPATH = "models/chat.gguf"
    private const val PREFS = "ordo_model"
    private const val KEY_PICKER = "picker_name"
    private const val KEY_BYTES = "bytes"

    private val BYTES_TO_NAME = mapOf(
        491_400_032L to "Qwen2.5 0.5B Instruct Q4_K_M  (qwen2.5-0.5b-instruct-q4_k_m.gguf)",
        531_068_480L to "Qwen2.5 0.5B Instruct Q8_0  (Qwen2.5-0.5B-Instruct-Q8_0.gguf)",
        807_694_464L to "Llama 3.2 1B Instruct Q4_K_M  (Llama-3.2-1B-Instruct-Q4_K_M.gguf)",
        1_321_083_008L to "Llama 3.2 1B Instruct Q8_0  (Llama-3.2-1B-Instruct-Q8_0.gguf)",
    )
    private val BYTES_TO_FILE = mapOf(
        491_400_032L to "qwen2.5-0.5b-instruct-q4_k_m.gguf",
        531_068_480L to "Qwen2.5-0.5B-Instruct-Q8_0.gguf",
        807_694_464L to "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
        1_321_083_008L to "Llama-3.2-1B-Instruct-Q8_0.gguf",
    )

    fun file(context: Context): File = File(context.filesDir, MODEL_RELPATH)

    fun identify(context: Context, file: File, source: String, pickerOverride: String? = null): ModelIdentity {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val picker = pickerOverride
            ?: prefs.getString(KEY_PICKER, null)?.takeIf { prefs.getLong(KEY_BYTES, -1) == file.length() }
            ?: BYTES_TO_FILE[file.length()]
        if (pickerOverride == null && picker != null && prefs.getString(KEY_PICKER, null) == null) {
            rememberPicker(context, picker, file.length())
        }
        return ModelIdentity(
            pickerName = picker,
            gguf = GgufHeader.read(file),
            bytes = file.length(),
            source = source,
        )
    }

    fun rememberPicker(context: Context, pickerName: String, bytes: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PICKER, pickerName)
            .putLong(KEY_BYTES, bytes)
            .apply()
    }

    fun knownBySize(bytes: Long): String? = BYTES_TO_NAME[bytes]
}

fun knownBySize(bytes: Long): String? = ModelCatalog.knownBySize(bytes)
