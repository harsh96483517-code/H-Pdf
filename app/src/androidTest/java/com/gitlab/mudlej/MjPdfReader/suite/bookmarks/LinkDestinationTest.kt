// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.bookmarks

import android.graphics.RectF
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.history.JumpBackSnackbars
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.state.ReaderState
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class LinkDestinationTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val reader = ReaderRobot()
    private val contents = TableOfContentsRobot()
    private val links = LinksRobot()

    @Test
    @TestId("BMK-59")
    fun aLinkToAPointLowOnAPageLandsOnItAndHighlightsTheLine() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            val origin = reader.awaitReady()
            val originOffsetY = origin.offsetY
                ?: throw ConditionTimeoutException("The reader state hook reports no vertical offset")
            val link = BookmarksReader.findLinkAtPageFraction(reader, LINK_X_FRACTION, noteLinkYFraction())
                ?: throw AssertionError("The fixture exposes no link at the note link rectangle")
            assertEquals(
                "the note link names its XYZ point",
                BookmarksFixtures.LINK_DESTINATION_NOTE_Y_POINTS,
                link.link.destY,
            )
            holdLinkTarget(LONG_HOLD_MS)

            reader.tapAtPageFraction(LINK_X_FRACTION, noteLinkYFraction(), syncMainThread = false)

            val landed = awaitLinkTarget(BookmarksFixtures.LINK_DESTINATION_NOTE_PAGE_INDEX)
            assertEquals(BookmarksFixtures.LINK_DESTINATION_NOTE_PAGE_INDEX as Int?, landed.page)
            assertDestinationNearTheTop(landed, BookmarksFixtures.LINK_DESTINATION_NOTE_Y_POINTS)

            val pageRect = landed.pageRect!!
            val target = landed.linkTargetRect
                ?: throw AssertionError("The link target has no rectangle: ${landed.raw}")
            assertEquals("the footnote line is highlighted, not a band", "line", landed.linkTargetKind)
            val baseline = screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_NOTE_BASELINE_POINTS)
            val destination = screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_NOTE_Y_POINTS)
            assertTrue(
                "the highlight covers the footnote baseline at $baseline, it is $target",
                target.top < baseline && target.bottom > baseline,
            )
            assertTrue(
                "the highlight starts at or below the destination point $destination, it is $target",
                target.top >= destination - pointsToPixels(pageRect, 2f),
            )
            val noteLeft = pageRect.left + pageRect.width() *
                BookmarksFixtures.LINK_DESTINATION_NOTE_X_POINTS / BookmarksFixtures.LINK_PAGE_WIDTH_POINTS
            assertEquals(
                "the highlight starts at the footnote's left edge",
                noteLeft,
                target.left,
                pointsToPixels(pageRect, 4f),
            )
            assertTrue(
                "the highlight is one line tall, it is $target",
                target.height() < pointsToPixels(pageRect, 20f),
            )

            holdLinkTarget(DEFAULT_HOLD)
            reader.awaitState("the link target highlight fades out", FADE_TIMEOUT_MS) { !it.hasLinkTarget }

            val backText = TestEnvironment.targetContext.getString(R.string.back_to_page, 1)
            Snackbars.awaitText(backText)
            JumpBackSnackbars.tapMessage()
            val back = reader.awaitPageIndex(0, Await.LONG_TIMEOUT_MS)
            assertEquals(
                "going back returns to the exact origin offset",
                originOffsetY,
                back.offsetY!!,
                1f,
            )
        }
    }

    @Test
    @TestId("BMK-64")
    fun aFirstJumpToAPageWhoseBoxStartsAboveZeroLandsOnThePoint() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            reader.awaitReady()
            holdLinkTarget(LONG_HOLD_MS)

            reader.tapAtPageFraction(LINK_X_FRACTION, raisedLinkYFraction(), syncMainThread = false)

            val landed = awaitLinkTarget(BookmarksFixtures.LINK_DESTINATION_RAISED_PAGE_INDEX)
            assertEquals(BookmarksFixtures.LINK_DESTINATION_RAISED_PAGE_INDEX as Int?, landed.page)
            assertDestinationNearTheTop(landed, raisedBoxY(BookmarksFixtures.LINK_DESTINATION_RAISED_Y_POINTS))

            val pageRect = landed.pageRect!!
            val target = landed.linkTargetRect
                ?: throw AssertionError("The link target has no rectangle: ${landed.raw}")
            assertEquals("the note line is highlighted, not a band", "line", landed.linkTargetKind)
            val baseline = screenY(pageRect, raisedBoxY(BookmarksFixtures.LINK_DESTINATION_RAISED_BASELINE_POINTS))
            assertTrue(
                "the highlight covers the note baseline at $baseline, it is $target",
                target.top < baseline && target.bottom > baseline,
            )
        }
    }

    @Test
    @TestId("BMK-60")
    fun aLinkToAnEmptyAreaLandsOnItAndHighlightsABandAcrossThePage() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            reader.awaitReady()
            holdLinkTarget(LONG_HOLD_MS)

            reader.tapAtPageFraction(LINK_X_FRACTION, blankLinkYFraction(), syncMainThread = false)

            val landed = awaitLinkTarget(BookmarksFixtures.LINK_DESTINATION_BLANK_PAGE_INDEX)
            assertEquals(BookmarksFixtures.LINK_DESTINATION_BLANK_PAGE_INDEX as Int?, landed.page)
            assertDestinationNearTheTop(landed, BookmarksFixtures.LINK_DESTINATION_BLANK_Y_POINTS)

            val pageRect = landed.pageRect!!
            val target = landed.linkTargetRect
                ?: throw AssertionError("The link target has no rectangle: ${landed.raw}")
            assertEquals("an empty destination falls back to a band", "band", landed.linkTargetKind)
            assertEquals("the band spans the page width", pageRect.width(), target.width(), 2f)
            assertEquals(
                "the band starts at the destination point",
                screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_BLANK_Y_POINTS),
                target.top,
                2f,
            )
        }
    }

    @Test
    @TestId("BMK-61")
    fun aTableOfContentsEntryWithAPointLandsOnItAndHighlightsTheLine() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            reader.awaitReady()
            holdLinkTarget(LONG_HOLD_MS)
            contents.openFromReader()
            contents.awaitRowCount(OUTLINE_ENTRIES)

            contents.tapRowTitle(contents.positionOfTitle(BookmarksFixtures.LINK_DESTINATION_OUTLINE_NOTE_TITLE))
            contents.awaitClosed()

            val landed = awaitLinkTarget(BookmarksFixtures.LINK_DESTINATION_NOTE_PAGE_INDEX)
            assertEquals(BookmarksFixtures.LINK_DESTINATION_NOTE_PAGE_INDEX as Int?, landed.page)
            assertDestinationNearTheTop(landed, BookmarksFixtures.LINK_DESTINATION_NOTE_Y_POINTS)
            assertEquals("the footnote line is highlighted", "line", landed.linkTargetKind)
            val pageRect = landed.pageRect!!
            val target = landed.linkTargetRect
                ?: throw AssertionError("The link target has no rectangle: ${landed.raw}")
            val baseline = screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_NOTE_BASELINE_POINTS)
            assertTrue(
                "the highlight covers the footnote baseline at $baseline, it is $target",
                target.top < baseline && target.bottom > baseline,
            )
        }
    }

    @Test
    @TestId("BMK-62")
    fun aTableOfContentsEntryWithoutAPointStillLandsOnThePageTop() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            reader.awaitReady()
            holdLinkTarget(LONG_HOLD_MS)
            contents.openFromReader()
            contents.awaitRowCount(OUTLINE_ENTRIES)

            contents.tapRowTitle(contents.positionOfTitle(BookmarksFixtures.LINK_DESTINATION_OUTLINE_PAGE_TOP_TITLE))
            contents.awaitClosed()

            val landed = reader.awaitPageIndex(BookmarksFixtures.LINK_DESTINATION_OUTLINE_PAGE_TOP_INDEX, Await.LONG_TIMEOUT_MS)
            assertTrue("an entry with no point shows no highlight: ${landed.raw}", !landed.hasLinkTarget)
        }
    }

    @Test
    @TestId("BMK-63")
    fun aLinksListPageNumberLandsOnTheLinkAndHighlightsIt() {
        ActivityScenario.launch<MainActivity>(BookmarksReader.viewIntent(BookmarksFixtures.LINK_DESTINATION)).use {
            reader.awaitReady()
            holdLinkTarget(LONG_HOLD_MS)
            links.openFromReader()
            links.awaitRowCount(1)

            links.tapPageNumber(links.positionOfUrl(BookmarksFixtures.LINK_DESTINATION_URI))
            links.awaitClosed()

            val landed = awaitLinkTarget(BookmarksFixtures.LINK_DESTINATION_URI_PAGE_INDEX)
            assertEquals(BookmarksFixtures.LINK_DESTINATION_URI_PAGE_INDEX as Int?, landed.page)
            assertDestinationNearTheTop(landed, BookmarksFixtures.LINK_DESTINATION_URI_TOP_POINTS)
            assertEquals("the link itself is highlighted", "rect", landed.linkTargetKind)
            val pageRect = landed.pageRect!!
            val target = landed.linkTargetRect
                ?: throw AssertionError("The link target has no rectangle: ${landed.raw}")
            val tolerance = pointsToPixels(pageRect, LINK_PAD_POINTS + 1f)
            assertEquals(screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_URI_TOP_POINTS), target.top, tolerance)
            assertEquals(screenY(pageRect, BookmarksFixtures.LINK_DESTINATION_URI_BOTTOM_POINTS), target.bottom, tolerance)
            assertEquals(screenX(pageRect, BookmarksFixtures.LINK_DESTINATION_URI_LEFT_POINTS), target.left, tolerance)
            assertEquals(screenX(pageRect, BookmarksFixtures.LINK_DESTINATION_URI_RIGHT_POINTS), target.right, tolerance)
        }
    }

    private fun holdLinkTarget(holdMs: Long) {
        TestEnvironment.onMainThread {
            val activity = TestEnvironment.resumedActivityOfType(MainActivity::class.java)
                ?: throw ConditionTimeoutException("No reader is resumed while holding the link target")
            val pdfView = activity.findViewById<PDFView>(R.id.pdfView)
                ?: throw ConditionTimeoutException("The reader has no pdfView while holding the link target")
            pdfView.debugSetLinkTargetHoldMs(holdMs)
        }
    }

    private fun awaitLinkTarget(pageIndex: Int): ReaderState =
        reader.awaitState("the link target highlight is shown on page index $pageIndex", Await.LONG_TIMEOUT_MS) {
            it.linkTargetPage == pageIndex && it.isSettled
        }

    private fun assertDestinationNearTheTop(state: ReaderState, destinationYPoints: Float) {
        val pageRect = state.pageRect
            ?: throw ConditionTimeoutException("The reader state hook reports no page rectangle")
        val viewHeight = state.viewHeight
            ?: throw ConditionTimeoutException("The reader state hook reports no view height")
        assertEquals(
            "the destination point sits about 15 percent down the view",
            viewHeight * TOP_FRACTION,
            screenY(pageRect, destinationYPoints),
            POSITION_TOLERANCE_PX,
        )
    }

    private fun screenX(pageRect: RectF, xPoints: Float): Float =
        pageRect.left + pageRect.width() * xPoints / BookmarksFixtures.LINK_PAGE_WIDTH_POINTS

    private fun screenY(pageRect: RectF, yPoints: Float): Float =
        pageRect.top + pageRect.height() * (1f - yPoints / BookmarksFixtures.LINK_PAGE_HEIGHT_POINTS)

    private fun pointsToPixels(pageRect: RectF, points: Float): Float =
        points * pageRect.height() / BookmarksFixtures.LINK_PAGE_HEIGHT_POINTS

    private fun noteLinkYFraction(): Float = 1f - (BookmarksFixtures.LINK_DESTINATION_NOTE_RECT_BOTTOM_POINTS +
        BookmarksFixtures.LINK_DESTINATION_NOTE_RECT_TOP_POINTS) / 2f / BookmarksFixtures.LINK_PAGE_HEIGHT_POINTS

    private fun raisedLinkYFraction(): Float = 1f - (BookmarksFixtures.LINK_DESTINATION_RAISED_RECT_BOTTOM_POINTS +
        BookmarksFixtures.LINK_DESTINATION_RAISED_RECT_TOP_POINTS) / 2f / BookmarksFixtures.LINK_PAGE_HEIGHT_POINTS

    private fun raisedBoxY(yPoints: Float): Float = yPoints - BookmarksFixtures.LINK_DESTINATION_RAISED_ORIGIN_Y_POINTS

    private fun blankLinkYFraction(): Float = 1f - (BookmarksFixtures.LINK_DESTINATION_BLANK_RECT_BOTTOM_POINTS +
        BookmarksFixtures.LINK_DESTINATION_BLANK_RECT_TOP_POINTS) / 2f / BookmarksFixtures.LINK_PAGE_HEIGHT_POINTS

    private companion object {
        const val LINK_X_FRACTION = 0.5f
        const val TOP_FRACTION = 0.15f
        const val POSITION_TOLERANCE_PX = 3f
        const val FADE_TIMEOUT_MS = 5_000L
        const val LONG_HOLD_MS = 60_000L
        const val DEFAULT_HOLD = -1L
        const val OUTLINE_ENTRIES = 3
        const val LINK_PAD_POINTS = 2f
    }
}
