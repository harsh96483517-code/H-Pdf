// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import android.content.Context
import org.acra.builder.ReportBuilder
import org.acra.config.CoreConfiguration
import org.acra.config.ReportingAdministrator
import org.acra.data.CrashReportData
import org.acra.file.CrashReportPersister
import org.acra.interaction.ReportInteraction
import org.acra.startup.Report
import org.acra.startup.StartupProcessor

class CrashConsentGuard : ReportingAdministrator, StartupProcessor {

    override fun shouldStartCollecting(
        context: Context,
        config: CoreConfiguration,
        reportBuilder: ReportBuilder,
    ): Boolean = runCatching {
        !reportBuilder.isSendSilently &&
            config.pluginLoader.loadEnabled(config, ReportInteraction::class.java).isNotEmpty()
    }.getOrDefault(false)

    override fun shouldSendReport(
        context: Context,
        config: CoreConfiguration,
        crashReportData: CrashReportData,
    ): Boolean = runCatching { CrashConsent.isNotSilent(crashReportData) }.getOrDefault(false)

    override fun processReports(
        context: Context,
        config: CoreConfiguration,
        reports: List<Report>,
    ) {
        for (report in reports) {
            if (!mayKeep(report)) {
                report.delete = true
            }
        }
    }

    private fun mayKeep(report: Report): Boolean {
        val data = runCatching { CrashReportPersister().load(report.file) }.getOrNull() ?: return false
        return if (report.approved) CrashConsent.userApproved(data) else CrashConsent.isNotSilent(data)
    }
}
