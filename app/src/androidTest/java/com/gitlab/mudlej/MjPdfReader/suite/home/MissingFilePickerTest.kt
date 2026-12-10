// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.home

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.CrashGate
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomeRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.PackageDisableRule
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class MissingFilePickerTest {

    @get:Rule
    val rules = SuiteRules.standard()

    @get:Rule
    val homeCleanup = HomeCleanupRule()

    @get:Rule
    val packages = PackageDisableRule()

    private val home = HomeRobot()

    @Test
    @TestId("HOME-105")
    fun theOpenButtonOnADeviceWithNoFilePickerShowsANoticeAndHomeStaysOpen() {
        val since = CrashGate.timestampNow()
        packages.disableHandlersOf(pickerProbe())
        assertTrue(
            "a file picker still answers OPEN_DOCUMENT, so the missing picker branch cannot be reached",
            packages.handlerPackagesOf(pickerProbe()).isEmpty(),
        )

        home.launchFromLauncher()
        home.tapVisible(R.id.openPdfFab)

        Snackbars.awaitText(TestEnvironment.targetContext.getString(R.string.toast_pick_file_error))
        Screens.assertTopIs(HomeActivity::class.java)
        CrashGate.assertNoFatalSince(since)
    }

    private fun pickerProbe(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
}
