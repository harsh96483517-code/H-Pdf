// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import android.content.Context
import android.os.Bundle
import org.acra.config.CoreConfiguration
import org.acra.data.CrashReportData
import org.acra.sender.ReportSender
import org.acra.sender.ReportSenderFactory

class ConsentReportSender(private val delegate: ReportSender) : ReportSender {

    override fun send(context: Context, errorContent: CrashReportData) {
        if (CrashConsent.userApproved(errorContent)) {
            delegate.send(context, errorContent)
        }
    }

    override fun send(context: Context, errorContent: CrashReportData, extras: Bundle) {
        if (CrashConsent.userApproved(errorContent)) {
            delegate.send(context, errorContent, extras)
        }
    }

    override fun requiresForeground(): Boolean = delegate.requiresForeground()
}

class ConsentReportSenderFactory(private val delegate: ReportSenderFactory) : ReportSenderFactory {

    override fun create(context: Context, config: CoreConfiguration): ReportSender =
        ConsentReportSender(delegate.create(context, config))

    override fun enabled(config: CoreConfiguration): Boolean = delegate.enabled(config)
}
