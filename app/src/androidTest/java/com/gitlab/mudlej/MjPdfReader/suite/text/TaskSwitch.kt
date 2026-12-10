// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.os.Build
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment

object TaskSwitch {

    private const val START_ACTIVITIES_FROM_BACKGROUND = "android.permission.START_ACTIVITIES_FROM_BACKGROUND"
    private const val STOP_APP_SWITCHES = "android.permission.STOP_APP_SWITCHES"

    fun <T> allowingAppSwitch(block: () -> T): T {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return block()
        val automation = TestEnvironment.instrumentation.uiAutomation
        automation.adoptShellPermissionIdentity(START_ACTIVITIES_FROM_BACKGROUND, STOP_APP_SWITCHES)
        try {
            return block()
        } finally {
            automation.dropShellPermissionIdentity()
        }
    }
}
