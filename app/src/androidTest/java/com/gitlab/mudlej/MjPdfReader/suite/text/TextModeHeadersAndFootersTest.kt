// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeHeadersAndFootersTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val reader = ReaderRobot()
    private val text = TextModeRobot()

    @Test
    @TestId("TXT-59")
    @TestDuration(DurationCategory.LONG)
    fun repeatingHeaderAndPageFooterAreHiddenOnEveryPageAndShownWithTheSwitchOff() {
        TextFixtures.launchReader(TextFixtures.RUNNING_HEADERS).use {
            text.enterFromReader()

            forEveryPage { oneBasedPage ->
                val page = awaitPage(oneBasedPage, "without its header and footer") { hidesHeaderAndFooter(it, oneBasedPage) }
                assertHidden(page, oneBasedPage)
            }

            text.openTypographySheet()
            assertTrue(
                "Hide Page Headers and Footers must read on by default",
                text.sheetSwitchChecked(R.id.hidePageHeadersAndFootersSwitch),
            )
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            text.closeTypographySheet()

            forEveryPage { oneBasedPage ->
                val page = awaitPage(oneBasedPage, "with its header and footer") { showsHeaderAndFooter(it, oneBasedPage) }
                assertShown(page, oneBasedPage)
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-60")
    fun hidePageHeadersAndFootersOffIsRememberedPerBook() {
        val runningHash: String
        TextFixtures.launchReader(TextFixtures.RUNNING_HEADERS).use {
            text.awaitReaderSettled()
            runningHash = reader.awaitFileHashResolved()

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            text.closeTypographySheet()

            val stored = Records.awaitRow(
                runningHash,
                "the running headers document stores Hide Page Headers and Footers off",
            ) { it?.textModeHidePageHeadersAndFooters == false }!!
            assertNull(
                "Join Paragraphs must stay unset when only Hide Page Headers and Footers was changed",
                stored.textModeJoinParagraphs,
            )
            assertNull(
                "Detect Headings must stay unset when only Hide Page Headers and Footers was changed",
                stored.textModeDetectHeadings,
            )
            assertNull(
                "Code Blocks must stay unset when only Hide Page Headers and Footers was changed",
                stored.textModeCodeBlocks,
            )

            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()

            text.openFromReaderMenu()
            val reopened = awaitPage(1, "with its header and footer after reopening") { showsHeaderAndFooter(it, 1) }
            assertShown(reopened, 1)
            text.openTypographySheet()
            assertFalse(
                "Hide Page Headers and Footers must still read off when the book is opened in text mode again",
                text.sheetSwitchChecked(R.id.hidePageHeadersAndFootersSwitch),
            )
            text.closeTypographySheet()

            text.finish()
        }

        ActivityScenario.launch<MainActivity>(
            ReaderRobot.viewIntent(TextFixtures.uri(TextFixtures.STRUCTURED))
        ).use {
            text.awaitReaderSettled()
            val structuredHash = reader.awaitFileHashResolved()
            assertFalse(
                "the two documents must not share an identity, or the per book override proves nothing",
                structuredHash == runningHash,
            )

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            assertTrue(
                "Hide Page Headers and Footers must still read on for a book that never turned it off",
                text.sheetSwitchChecked(R.id.hidePageHeadersAndFootersSwitch),
            )
            text.closeTypographySheet()

            assertNull(
                "the untouched book must carry no Hide Page Headers and Footers override",
                Records.byHash(structuredHash)?.textModeHidePageHeadersAndFooters,
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-61")
    fun aRepeatedBodyLineAwayFromThePageEdgesStaysVisible() {
        TextFixtures.launchReader(TextFixtures.RUNNING_HEADERS).use {
            text.enterFromReader()

            forEveryPage { oneBasedPage ->
                val page = awaitPage(oneBasedPage, "without its header and footer") { hidesHeaderAndFooter(it, oneBasedPage) }
                assertHidden(page, oneBasedPage)
                TextSpans.assertOwnBlock(page, TextFixtures.RUNNING_REPEATED_LINE)
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-63")
    fun resetTurnsHidePageHeadersAndFootersBackOn() {
        TextFixtures.launchReader(TextFixtures.RUNNING_HEADERS).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()

            text.openFromReaderMenu()
            text.awaitPageText(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            Records.awaitRow(hash, "the Hide Page Headers and Footers override is stored") {
                it?.textModeHidePageHeadersAndFooters == false
            }
            val shown = awaitPage(1, "with its header and footer") { showsHeaderAndFooter(it, 1) }
            assertShown(shown, 1)

            text.tapSheetControl(R.id.resetSettingsButton)
            assertTrue(
                "Hide Page Headers and Footers must read on after Reset",
                text.sheetSwitchChecked(R.id.hidePageHeadersAndFootersSwitch),
            )
            text.closeTypographySheet()

            val cleared = Records.awaitRow(hash, "the Hide Page Headers and Footers override is cleared") {
                it != null && it.textModeHidePageHeadersAndFooters == null
            }
            assertNull("Join Paragraphs must stay cleared after Reset", cleared?.textModeJoinParagraphs)
            val hidden = awaitPage(1, "without its header and footer after Reset") { hidesHeaderAndFooter(it, 1) }
            assertHidden(hidden, 1)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-64")
    fun incognitoDoesNotStoreHidePageHeadersAndFooters() {
        val intent = ReaderRobot.viewIntent(TextFixtures.uri(TextFixtures.RUNNING_HEADERS))
            .putExtra(PDF.incognitoKey, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()
            Records.assertNoRowFor(hash)

            text.openFromReaderMenu()
            val hidden = awaitPage(1, "without its header and footer") { hidesHeaderAndFooter(it, 1) }
            assertHidden(hidden, 1)

            text.openTypographySheet()
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            text.closeTypographySheet()
            val shown = awaitPage(1, "with its header and footer in incognito") { showsHeaderAndFooter(it, 1) }
            assertShown(shown, 1)

            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()
            Screens.awaitTopIs(MainActivity::class.java)

            Records.assertNoRowFor(hash)
            assertNull("incognito text mode must write no record at all", Records.byHash(hash))
        }
    }

    private fun forEveryPage(check: (Int) -> Unit) {
        for (oneBasedPage in 1..TextFixtures.RUNNING_HEADERS_PAGES) {
            text.goToPage(oneBasedPage)
            text.awaitPageCounter(text.counterFor(oneBasedPage, TextFixtures.RUNNING_HEADERS_PAGES))
            check(oneBasedPage)
        }
    }

    private fun awaitPage(oneBasedPage: Int, state: String, accept: (String) -> Boolean): String =
        Await.untilValue(
            condition = "text mode shows page $oneBasedPage $state",
            timeoutMs = Await.LONG_TIMEOUT_MS,
            read = { text.snapshot(oneBasedPage - 1) },
        ) {
            it != null && it.pageTextVisible && !it.pageText.isNullOrBlank() && accept(it.pageText.toString())
        }!!.pageText!!.toString()

    private fun hidesHeaderAndFooter(page: String, oneBasedPage: Int): Boolean =
        !page.contains(TextFixtures.RUNNING_HEADER) && !page.contains(TextFixtures.runningFooter(oneBasedPage))

    private fun showsHeaderAndFooter(page: String, oneBasedPage: Int): Boolean =
        page.contains(TextFixtures.RUNNING_HEADER) && page.contains(TextFixtures.runningFooter(oneBasedPage))

    private fun assertHidden(page: String, oneBasedPage: Int) {
        assertFalse(
            "page $oneBasedPage must not show the running header with the switch on, it reads: " +
                CapturedReflow.literal(page),
            page.contains(TextFixtures.RUNNING_HEADER),
        )
        assertFalse(
            "page $oneBasedPage must not show its ${TextFixtures.runningFooter(oneBasedPage)} footer with the " +
                "switch on, it reads: " + CapturedReflow.literal(page),
            page.contains(TextFixtures.runningFooter(oneBasedPage)),
        )
        assertTrue(
            "page $oneBasedPage must keep its body text, it reads: " + CapturedReflow.literal(page),
            page.contains(TextFixtures.RUNNING_REPEATED_LINE),
        )
    }

    private fun assertShown(page: String, oneBasedPage: Int) {
        val trimmed = page.trim()
        assertTrue(
            "page $oneBasedPage must open with the running header with the switch off, it reads: " +
                CapturedReflow.literal(page),
            trimmed.startsWith(TextFixtures.RUNNING_HEADER),
        )
        assertTrue(
            "page $oneBasedPage must end with its ${TextFixtures.runningFooter(oneBasedPage)} footer with the " +
                "switch off, it reads: " + CapturedReflow.literal(page),
            trimmed.endsWith(TextFixtures.runningFooter(oneBasedPage)),
        )
    }
}
