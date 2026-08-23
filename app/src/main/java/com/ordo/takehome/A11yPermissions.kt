package com.ordo.takehome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object A11yPermissions {
    private const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS =
        "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"

    fun serviceComponent(context: Context): ComponentName =
        ComponentName(context, OrdoA11yService::class.java)

    fun openAccessibilitySettings(activity: AppCompatActivity) {
        val component = serviceComponent(activity)
        val details = Intent(ACTION_ACCESSIBILITY_DETAILS_SETTINGS).apply {
            putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
        }
        if (tryStart(activity, details)) return

        val samsungInstalled = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(
                ":settings:show_fragment",
                "com.samsung.android.settings.accessibility.AccessibilityInstalledServiceFragment",
            )
        }
        if (tryStart(activity, samsungInstalled)) return

        val generic = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        if (tryStart(activity, generic)) return

        Toast.makeText(activity, R.string.a11y_settings_unavailable, Toast.LENGTH_LONG).show()
    }

    private fun tryStart(activity: AppCompatActivity, intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(activity.packageManager) == null) return false
            activity.startActivity(intent)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun showEnableRationale(
        activity: AppCompatActivity,
        onOpeningSettings: () -> Unit = {},
    ) {
        if (OrdoA11yService.isEnabled(activity)) return
        val samsungNote = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
            activity.getString(R.string.a11y_enable_body_samsung)
        } else {
            ""
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.a11y_enable_title)
            .setMessage(
                buildString {
                    append(activity.getString(R.string.a11y_enable_body))
                    if (samsungNote.isNotBlank()) {
                        append("\n\n")
                        append(samsungNote)
                    }
                },
            )
            .setPositiveButton(R.string.a11y_enable_open) { _, _ ->
                onOpeningSettings()
                openAccessibilitySettings(activity)
            }
            .setNegativeButton(R.string.storage_permission_later, null)
            .show()
    }
}
