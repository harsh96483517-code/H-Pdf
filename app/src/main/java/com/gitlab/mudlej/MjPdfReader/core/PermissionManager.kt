// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.StorageAccessOverride
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class PermissionManager(
    private val activity: AppCompatActivity,
    private val onAccessChanged: (Boolean) -> Unit = {},
) {

    private var lastKnownAccess = hasFullAccess()
    private var legacyDeniedPermanently = false
    private val followUps = mutableMapOf<String, () -> Unit>()
    private var pendingFollowUp: String? =
        activity.savedStateRegistry.consumeRestoredStateForKey(SAVED_STATE_KEY)?.getString(PENDING_FOLLOW_UP_KEY)

    init {
        activity.savedStateRegistry.registerSavedStateProvider(SAVED_STATE_KEY) {
            bundleOf(PENDING_FOLLOW_UP_KEY to pendingFollowUp)
        }
    }

    fun registerFollowUp(key: String, action: () -> Unit) {
        followUps[key] = action
    }

    fun hasFullAccess(): Boolean = hasFullAccess(activity)

    fun recheck(): Boolean {
        val access = hasFullAccess()
        if (access == lastKnownAccess) {
            return false
        }
        lastKnownAccess = access
        onAccessChanged(access)
        return true
    }

    fun requestFullAccess(
        @StringRes messageRes: Int = R.string.storage_permission_rationale_message,
        followUpKey: String? = null,
    ) {
        if (hasFullAccess()) {
            recheck()
            followUpKey?.let { followUps[it] }?.invoke()
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.storage_permission_rationale_title)
            .setMessage(messageRes)
            .setPositiveButton(R.string.storage_permission_continue) { _, _ ->
                pendingFollowUp = followUpKey
                launchAccessRequest()
            }
            .setNegativeButton(R.string.storage_permission_not_now, null)
            .show()
    }

    fun requestFullAccessWithoutRationale() {
        if (hasFullAccess()) {
            recheck()
            return
        }
        pendingFollowUp = null
        launchAccessRequest()
    }

    private fun finishAccessRequest() {
        recheck()
        val pending = pendingFollowUp?.let { followUps[it] }
        pendingFollowUp = null
        if (pending != null && hasFullAccess()) {
            pending()
        }
    }

    private fun launchAccessRequest() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            launchFirstWorkingIntent(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${BuildConfig.APPLICATION_ID}")
                ),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                appDetailsSettingsIntent(),
            )
        } else if (legacyDeniedPermanently) {
            launchFirstWorkingIntent(appDetailsSettingsIntent())
        } else {
            legacyPermissionLauncher.launch(legacyStoragePermissions())
        }
    }

    private fun legacyStoragePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun appDetailsSettingsIntent() = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${BuildConfig.APPLICATION_ID}")
    )

    private fun launchFirstWorkingIntent(vararg intents: Intent) {
        for (intent in intents) {
            if (runCatching { settingsLauncher.launch(intent) }.isSuccess) {
                return
            }
        }
        pendingFollowUp = null
    }

    private val settingsLauncher =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            finishAccessRequest()
        }

    private val legacyPermissionLauncher =
        activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val readGranted = results[Manifest.permission.READ_EXTERNAL_STORAGE] == true
            if (!readGranted && !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity, Manifest.permission.READ_EXTERNAL_STORAGE
                )
            ) {
                legacyDeniedPermanently = true
            }
            finishAccessRequest()
        }

    companion object {

        private const val SAVED_STATE_KEY = "PermissionManager"
        private const val PENDING_FOLLOW_UP_KEY = "pendingFollowUp"

        fun hasFullAccess(context: Context): Boolean {
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
            if (BuildConfig.DEBUG) {
                return StorageAccessOverride.apply(granted)
            }
            return granted
        }
    }
}
