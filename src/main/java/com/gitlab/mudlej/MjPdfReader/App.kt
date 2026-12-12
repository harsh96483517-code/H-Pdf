// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader

import android.app.Application
import android.content.Context
import android.os.StrictMode
import android.os.Trace
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.core.crash.CrashReporting
import com.gitlab.mudlej.MjPdfReader.core.process.AppProcess
import com.gitlab.mudlej.MjPdfReader.core.ui.ColorThemes
import com.gitlab.mudlej.MjPdfReader.core.ui.ImmersiveBars
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.AutoBackupScheduler
import com.gitlab.mudlej.MjPdfReader.data.OnlineDocumentStore
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.PrintController
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.PdfThemeController
import com.shockwave.pdfium.PdfiumCore
import org.acra.ACRA
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() {
        Trace.beginSection(ON_CREATE_TRACE_SECTION)
        try {
            super.onCreate()
            startUp()
        } finally {
            Trace.endSection()
        }
    }

    private fun startUp() {
        if (AppProcess.isPdfMetadata(this)) {
            return
        }
        if (!ACRA.isACRASenderServiceProcess()) {
            installDebugThreadPolicy()
            val preferences = Preferences(PreferenceManager.getDefaultSharedPreferences(this))
            AppCompatDelegate.setDefaultNightMode(PdfThemeController.interfaceNightMode(preferences))
            ColorThemes.install(this)
            ImmersiveBars.install(this)
            if (preferences.getAutoBackupEnabled()) {
                AutoBackupScheduler.ensureScheduled(this, preferences.getAutoBackupHour(), preferences.getAutoBackupMinute())
            }
            OnlineDocumentStore.sweepIncognito(this)
            PrintController.sweepStaging(this)
            warmUpInBackground()
        }
    }

    private fun warmUpInBackground() {
        thread(name = "AppWarmUp") {
            Class.forName(PdfiumCore::class.java.name, true, PdfiumCore::class.java.classLoader)
            AppDatabase.getInstance(this)
        }
    }

    private fun installDebugThreadPolicy() {
        if (!BuildConfig.DEBUG) {
            return
        }
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .penaltyLog()
                .build()
        )
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (AppProcess.isPdfMetadata(base)) {
            return
        }

        ACRA.init(this, CrashReporting.configuration(this, getString(R.string.CRASH_REPORT_API_URI)))
    }
}

private const val ON_CREATE_TRACE_SECTION = "App.onCreate"
