// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.core.CrashGate
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeSelectionDragTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()

    @Test
    @TestId("TXT-53")
    fun aLongPressOnASelectedLineBreakKeepsTextModeOpen() {
        val since = CrashGate.timestampNow()
        val word = CapturedReflow.require("SELECTION_WORD", CapturedReflow.SELECTION_WORD)

        TextFixtures.launchReader(TextFixtures.STRUCTURED).use {
            text.enterFromReader()
            text.hideControls()

            val page = text.pageText(0)
            val wordAt = page.indexOf(word)
            val blankLine = page.indexOf("\n\n") + 1
            assertTrue("page one must carry the word ${CapturedReflow.literal(word)}", wordAt >= 0)
            assertTrue("page one must carry a blank line between two paragraphs", blankLine > 0)

            text.longPressCharOffset(0, wordAt + word.length / 2)
            text.awaitActionMode()
            text.extendSelection(0, blankLine, blankLine + 1)
            assertEquals("the selection must hold only the line break", "\n", text.selectedText(0))

            text.longPressCharOffset(0, blankLine)

            Screens.assertTopIs(TextModeActivity::class.java)
            CrashGate.assertNoFatalSince(since)

            text.longPressCharOffset(0, wordAt + word.length / 2)
            assertEquals("a later long press must still select a word", word, text.awaitSelection(0))

            text.awaitActionMode()
            TestEnvironment.uiDevice.pressBack()
            text.awaitActionModeGone()
            text.finish()
        }
    }
}
