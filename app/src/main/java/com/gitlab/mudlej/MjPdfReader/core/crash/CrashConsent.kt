// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import org.acra.ReportField
import org.acra.data.CrashReportData

object CrashConsent {

    fun isNotSilent(data: CrashReportData): Boolean = data[ReportField.IS_SILENT.name] == false

    fun userApproved(data: CrashReportData): Boolean =
        isNotSilent(data) && data.containsKey(ReportField.USER_COMMENT)
}
