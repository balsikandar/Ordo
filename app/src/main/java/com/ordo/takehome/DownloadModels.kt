package com.ordo.takehome

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import java.io.File

object DownloadModels {
    fun canReadSharedStorage(): Boolean = Environment.isExternalStorageManager()

    fun requestAccessIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    fun missingMessage(model: BenchModel): String {
        return """This file is not in your Download folder.

Download this model and place it here:

  Phone → Download / Downloads
  ${model.filename}
  ${model.sizeLabel()}

Then tap Load again. The app will find it by itself — you do not pick it from a file menu."""
    }

    fun accessMessage(): String {
        return "To load models from Download, Android needs “All files access” for this app (one-time). Tap Allow Download access, turn it on, then come back and tap Load."
    }

    fun find(model: BenchModel): File? {
        for (dir in dirs()) {
            val exact = File(dir, model.filename)
            if (usable(exact, model)) return exact
            val listed = dir.listFiles() ?: continue
            listed.firstOrNull { it.isFile && it.length() == model.bytes }?.let { return it }
            listed.firstOrNull { it.isFile && it.name.equals(model.filename, ignoreCase = true) }
                ?.let { return it }
        }
        return null
    }

    fun presentButUnreadable(model: BenchModel): Boolean {
        for (dir in dirs()) {
            val exact = File(dir, model.filename)
            if (exact.exists() && exact.length() == model.bytes && !exact.canRead()) return true
        }
        return false
    }

    private fun usable(file: File, model: BenchModel): Boolean {
        return try {
            file.exists() && file.canRead() && file.length() == model.bytes
        } catch (_: SecurityException) {
            false
        }
    }

    private fun dirs(): List<File> {
        return listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            File("/sdcard/Download"),
            File("/storage/emulated/0/Download"),
        ).distinctBy { it.absolutePath }
    }
}
