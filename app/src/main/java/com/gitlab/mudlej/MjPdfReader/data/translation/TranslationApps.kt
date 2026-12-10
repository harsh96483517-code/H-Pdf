// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.translation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import java.text.Collator

data class TranslationApp(
    val component: String,
    val label: String,
    val activityInfo: ActivityInfo? = null,
)

sealed interface TranslationAppChoice {
    data object NoApp : TranslationAppChoice
    data object Ask : TranslationAppChoice
    data class Launch(val component: String) : TranslationAppChoice
}

object TranslationApps {

    fun processTextIntent(): Intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")

    fun installed(context: Context): List<TranslationApp> {
        val packageManager = context.packageManager
        val activities = packageManager
            .queryIntentActivities(processTextIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName }
        val handlers = activities.map { info ->
            Handler(
                component = ComponentName(info.packageName, info.name).flattenToString(),
                packageName = info.packageName,
                appLabel = info.applicationInfo.loadLabel(packageManager).toString(),
                activityLabel = info.loadLabel(packageManager).toString(),
            )
        }
        val byComponent = activities.associateBy { ComponentName(it.packageName, it.name).flattenToString() }
        return label(handlers).map { it.copy(activityInfo = byComponent[it.component]) }
    }

    fun label(handlers: List<Handler>, collator: Collator = Collator.getInstance()): List<TranslationApp> {
        val handlersPerPackage = handlers.groupingBy { it.packageName }.eachCount()
        return handlers
            .map { handler ->
                val shared = (handlersPerPackage[handler.packageName] ?: 0) > 1
                val label = if (shared && handler.activityLabel != handler.appLabel) {
                    "${handler.appLabel} (${handler.activityLabel})"
                } else {
                    handler.appLabel
                }
                TranslationApp(handler.component, label)
            }
            .sortedWith(compareBy(collator) { it.label })
    }

    fun choose(stored: String, installed: List<String>): TranslationAppChoice {
        return when {
            installed.isEmpty() -> TranslationAppChoice.NoApp
            stored in installed -> TranslationAppChoice.Launch(stored)
            installed.size == 1 -> TranslationAppChoice.Launch(installed.first())
            else -> TranslationAppChoice.Ask
        }
    }

    fun chosen(stored: String, installed: List<TranslationApp>): TranslationApp? {
        return installed.firstOrNull { it.component == stored }
    }

    data class Handler(
        val component: String,
        val packageName: String,
        val appLabel: String,
        val activityLabel: String,
    )
}
