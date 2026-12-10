// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Rotation
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeShowImagesTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val reader = ReaderRobot()
    private val text = TextModeRobot()

    @Test
    @TestId("TXT-67")
    fun showImagesOffIsRememberedPerBook() {
        val structuredHash: String
        TextFixtures.launchReader(TextFixtures.STRUCTURED).use {
            text.awaitReaderSettled()
            structuredHash = reader.awaitFileHashResolved()

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            assertTrue("Show Images must read on by default", text.sheetSwitchChecked(R.id.showImagesSwitch))
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            text.closeTypographySheet()

            val stored = Records.awaitRow(
                structuredHash,
                "the structured document stores Show Images off",
            ) { it?.textModeShowImages == false }!!
            assertOtherSwitchesUnset(stored)

            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            assertFalse(
                "Show Images must still read off when the book is opened in text mode again",
                text.sheetSwitchChecked(R.id.showImagesSwitch),
            )
            text.closeTypographySheet()

            text.finish()
        }

        ActivityScenario.launch<MainActivity>(
            ReaderRobot.viewIntent(TextFixtures.uri(TextFixtures.SINGLE_PAGE))
        ).use {
            text.awaitReaderSettled()
            val singlePageHash = reader.awaitFileHashResolved()
            assertFalse(
                "the two documents must not share an identity, or the per book override proves nothing",
                singlePageHash == structuredHash,
            )

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            assertTrue(
                "Show Images must still read on for a book that never turned it off",
                text.sheetSwitchChecked(R.id.showImagesSwitch),
            )
            text.closeTypographySheet()

            assertNull(
                "the untouched book must carry no Show Images override",
                Records.byHash(singlePageHash)?.textModeShowImages,
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-68")
    fun resetTurnsShowImagesBackOn() {
        TextFixtures.launchReader(TextFixtures.STRUCTURED).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            Records.awaitRow(hash, "the Show Images override is stored") { it?.textModeShowImages == false }

            text.tapSheetControl(R.id.resetSettingsButton)
            assertTrue("Show Images must read on after Reset", text.sheetSwitchChecked(R.id.showImagesSwitch))
            text.closeTypographySheet()

            val cleared = Records.awaitRow(hash, "the Show Images override is cleared") {
                it != null && it.textModeShowImages == null
            }!!
            assertOtherSwitchesUnset(cleared)

            text.openTypographySheet()
            assertTrue(
                "Show Images must still read on when the sheet is opened again after Reset",
                text.sheetSwitchChecked(R.id.showImagesSwitch),
            )
            text.closeTypographySheet()

            text.finish()
        }
    }

    @Test
    @TestId("TXT-69")
    fun incognitoDoesNotStoreShowImages() {
        val intent = ReaderRobot.viewIntent(TextFixtures.uri(TextFixtures.STRUCTURED))
            .putExtra(PDF.incognitoKey, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()
            Records.assertNoRowFor(hash)

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            text.closeTypographySheet()

            text.openTypographySheet()
            assertFalse(
                "Show Images must read off for the rest of the incognito session",
                text.sheetSwitchChecked(R.id.showImagesSwitch),
            )
            text.closeTypographySheet()

            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()
            Screens.awaitTopIs(MainActivity::class.java)

            Records.assertNoRowFor(hash)
            assertNull("incognito text mode must write no record at all", Records.byHash(hash))
        }
    }

    @Test
    @TestId("TXT-79")
    fun showImagesOffRemovesTheFiguresAndLeavesTheTextAndOnBringsThemBack() {
        val figures = TextFigures(text)
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            val shown = figures.awaitFigures(0, 1).pageText.toString()
            assertEquals("page 1 must carry one figure mark with Show Images on", 1, figures.figureMarks(shown))

            figures.showControls(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            text.closeTypographySheet()

            val hidden = Await.untilValue(
                condition = "page 1 reloads without its figure",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { text.snapshot(0) },
            ) { snapshot ->
                snapshot != null && snapshot.pageTextVisible && !snapshot.pageText.isNullOrBlank() &&
                    snapshot.figures.isEmpty() && figures.figureMarks(snapshot.pageText!!) == 0
            }!!
            assertEquals(
                "with Show Images off the text must be the same text without the figure",
                TextModeFigureGeometry.stripFigures(shown),
                hidden.pageText.toString(),
            )
            Await.untilValue(
                condition = "turning Show Images off empties the figure cache",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { figures.cacheStats() },
            ) { it.entryCount == 0 && it.pendingCount == 0 }

            figures.showControls(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, true)
            text.closeTypographySheet()

            val again = figures.awaitFigures(0, 1)
            assertEquals("with Show Images on again the figure must return in place", shown, again.pageText.toString())

            text.finish()
        }
    }

    @Test
    @TestId("TXT-98")
    fun incognitoSwitchesTurnedOffStayOffThroughRotationWithoutWrites() {
        val figures = TextFigures(text)
        val intent = ReaderRobot.viewIntent(TextFixtures.uri(FigureFixtures.BETWEEN_PARAGRAPHS))
            .putExtra(PDF.incognitoKey, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()
            Records.assertNoRowFor(hash)

            text.openFromReaderMenu()
            figures.awaitFigures(0, 1)
            figures.showControls(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            text.closeTypographySheet()

            Rotation.toLandscape(TextModeActivity::class.java)
            val turned = Await.untilValue(
                condition = "page 1 shows its text after the rotation",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { text.snapshot(0) },
            ) { it != null && it.pageTextVisible && !it.pageText.isNullOrBlank() }!!
            assertTrue("Show Images must still be off after the rotation, no figure may show", turned.figures.isEmpty())
            assertEquals("no figure mark may show after the rotation", 0, figures.figureMarks(turned.pageText!!))

            figures.showControls(0)
            text.openTypographySheet()
            assertFalse("Show Images must read off after the rotation", text.sheetSwitchChecked(R.id.showImagesSwitch))
            assertFalse(
                "Hide Page Headers and Footers must read off after the rotation",
                text.sheetSwitchChecked(R.id.hidePageHeadersAndFootersSwitch),
            )
            text.closeTypographySheet()
            Rotation.toPortrait(TextModeActivity::class.java)

            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()
            Screens.awaitTopIs(MainActivity::class.java)
            Records.assertNoRowFor(hash)
            assertNull("incognito text mode must write no record", Records.byHash(hash))
        }
    }

    private fun assertOtherSwitchesUnset(record: PdfRecord) {
        assertNull("Join Paragraphs must stay unset when only Show Images was changed", record.textModeJoinParagraphs)
        assertNull("Detect Headings must stay unset when only Show Images was changed", record.textModeDetectHeadings)
        assertNull("Code Blocks must stay unset when only Show Images was changed", record.textModeCodeBlocks)
        assertNull(
            "Hide Page Headers and Footers must stay unset when only Show Images was changed",
            record.textModeHidePageHeadersAndFooters,
        )
    }
}
