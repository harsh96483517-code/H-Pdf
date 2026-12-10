// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.settings

import android.view.View
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.localization.LocaleRule
import com.gitlab.mudlej.MjPdfReader.suite.robot.LocaleRobot
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import com.gitlab.mudlej.MjPdfReader.ui.settings.TitleLinesPreviewDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class ChoicePreviewRtlTest : SettingsTestCase() {

    @get:Rule
    val appLocale = LocaleRule()

    private class RowDrawables(val left: Any?, val right: Any?)

    @Test
    @TestId("SET-98")
    fun theTitleLinesChoicesKeepTheirRadioIndicatorWhenTheirRowsAreReusedInArabic() {
        appLocale.set(LocaleRobot.ARABIC_EGYPT)
        ActivityScenario.launch<SettingsActivity>(SettingsScreen.pageIntent(SettingsPage.HOME)).use {
            SettingsScreen.awaitResumed(Await.LONG_TIMEOUT_MS)
            SettingsScreen.awaitTitle(arabic(SettingsPage.HOME.titleRes))
            openChoiceDialog(arabic(R.string.home_grid_title_lines_title))

            repeat(REBINDS) { rebindRows() }

            val rows = SettingsDialog.readRoot { root ->
                val list = Dialogs.firstDescendant(root, ListView::class.java)!!
                assertEquals("the choice list is laid out right to left", View.LAYOUT_DIRECTION_RTL, list.layoutDirection)
                (0 until list.childCount).map { index ->
                    val label = list.getChildAt(index).findViewById<TextView>(android.R.id.text1)
                    val drawables = label.compoundDrawables
                    RowDrawables(drawables[0], drawables[2])
                }
            }
            assertTrue("the dialog shows its choice rows", rows.isNotEmpty())
            rows.forEachIndexed { index, row ->
                assertTrue("row $index shows its preview on the left", row.left is TitleLinesPreviewDrawable)
                assertTrue("row $index keeps a radio indicator on the right", row.right != null && row.right !is TitleLinesPreviewDrawable)
            }
        }
    }

    private fun arabic(resId: Int): String = TestEnvironment.onMainThread { SettingsScreen.activity().getString(resId) }

    private fun rebindRows() {
        SettingsDialog.readRoot { root ->
            Dialogs.firstDescendant(root, ListView::class.java)!!.invalidateViews()
        }
        TestEnvironment.waitForIdleSync()
    }

    private companion object {
        const val REBINDS = 3
    }
}
