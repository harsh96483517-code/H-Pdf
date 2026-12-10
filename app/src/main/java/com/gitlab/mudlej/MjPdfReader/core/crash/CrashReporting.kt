// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import org.acra.ReportField
import org.acra.config.CoreConfigurationBuilder
import org.acra.config.dialog
import org.acra.config.httpSender
import org.acra.data.StringFormat

object CrashReporting {

    fun configuration(context: Context, endpoint: String): CoreConfigurationBuilder =
        CoreConfigurationBuilder().apply {
            buildConfigClass = BuildConfig::class.java
            reportFormat = StringFormat.JSON
            pluginLoader = ConsentPluginLoader()
            reportContent = listOf(
                ReportField.STACK_TRACE,
                ReportField.APP_VERSION_CODE,
                ReportField.APP_VERSION_NAME,
                ReportField.USER_CRASH_DATE,
                ReportField.PACKAGE_NAME,
                ReportField.ANDROID_VERSION,
                ReportField.PHONE_MODEL,
                ReportField.LOGCAT,
                ReportField.AVAILABLE_MEM_SIZE,
            )
            httpSender {
                uri = endpoint
                httpHeaders = mapOf(
                    "X-Parse-Application-Id" to context.getString(R.string.CRASH_REPORT_APP_ID),
                    "X-Parse-REST-API-Key" to context.getString(R.string.CRASH_REPORT_API_KEY)
                )
            }
            dialog {
                title = context.getString(R.string.send_crash_report_title)
                text = "${context.getString(R.string.send_crash_report_title)}\n\n${context.getString(R.string.send_crash_report_message)}"
                positiveButtonText = context.getString(R.string.send)
                negativeButtonText = context.getString(R.string.no)
            }
        }
}
