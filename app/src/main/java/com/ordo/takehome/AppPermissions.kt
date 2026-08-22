package com.ordo.takehome

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object AppPermissions {
    fun hasDownloadAccess(): Boolean = DownloadModels.canReadSharedStorage()

    fun openDownloadAccessSettings(context: Context) {
        context.startActivity(DownloadModels.requestAccessIntent(context))
    }

    fun showStorageRationale(
        activity: AppCompatActivity,
        onOpeningSettings: () -> Unit = {},
        onLater: () -> Unit = {},
    ) {
        if (hasDownloadAccess()) return
        AlertDialog.Builder(activity)
            .setTitle(R.string.storage_permission_title)
            .setMessage(R.string.storage_permission_body)
            .setPositiveButton(R.string.storage_permission_allow) { _, _ ->
                onOpeningSettings()
                openDownloadAccessSettings(activity)
            }
            .setNegativeButton(R.string.storage_permission_later) { _, _ -> onLater() }
            .show()
    }
}
