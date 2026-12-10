// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Rotation
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureSpan
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModePageSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeFigureLayoutTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    private data class Frame(
        val itemHeight: Int,
        val textHeight: Int,
        val figureTop: Int,
        val figureWidth: Int,
        val figureHeight: Int,
        val bitmapLoaded: Boolean,
    )

    @After
    fun releaseSetupGate() {
        PdfExtractorDebug.releaseTextModeSetup()
    }

    @Test
    @TestId("TXT-80")
    fun theLayoutDoesNotMoveWhenTheFigureBitmapArrives() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.awaitReaderSettled()
            PdfExtractorDebug.blockNextTextModeSetup()
            text.openFromReaderMenu()
            Await.until("text mode setup is held at the gate") { PdfExtractorDebug.isTextModeSetupBlocked() }

            val frames = java.util.Collections.synchronizedList(ArrayList<Frame>())
            val (observer, listener) = TestEnvironment.onMainThread {
                val pages = text.activity().findViewById<RecyclerView>(R.id.textPagesRecyclerView)
                val listener = ViewTreeObserver.OnPreDrawListener {
                    frameOf(pages)?.let(frames::add)
                    true
                }
                pages.viewTreeObserver.addOnPreDrawListener(listener)
                pages.viewTreeObserver to listener
            }
            PdfExtractorDebug.releaseTextModeSetup()

            figures.awaitFigures(0, 1)
            SystemClock.sleep(SETTLE_MS)
            TestEnvironment.onMainThread {
                text.itemView(0)?.findViewById<View>(R.id.pageText)?.invalidate()
            }
            TestEnvironment.waitForIdleSync()
            TestEnvironment.onMainThread { if (observer.isAlive) observer.removeOnPreDrawListener(listener) }
            val recorded = synchronized(frames) { frames.toList() }

            assertTrue("no frame was drawn with the figure page bound", recorded.isNotEmpty())
            assertTrue(
                "the first frames must draw the placeholder before the bitmap arrives, frames: $recorded",
                recorded.first().let { !it.bitmapLoaded },
            )
            assertTrue("a frame must draw the loaded bitmap, frames: $recorded", recorded.any { it.bitmapLoaded })
            val first = recorded.first()
            for (frame in recorded) {
                assertEquals("the page item height must not change when the bitmap arrives", first.itemHeight, frame.itemHeight)
                assertEquals("the page text height must not change when the bitmap arrives", first.textHeight, frame.textHeight)
                assertEquals("the figure line must not move when the bitmap arrives", first.figureTop, frame.figureTop)
                assertEquals("the figure width must not change when the bitmap arrives", first.figureWidth, frame.figureWidth)
                assertEquals("the figure height must not change when the bitmap arrives", first.figureHeight, frame.figureHeight)
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-81")
    @TestDuration(DurationCategory.LONG)
    fun aFigureResizesWithMarginReadableLineLengthAndRotation() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.scrollToPage(BANNER_PAGE)
            val portrait = assertFillsContent(figures.awaitFigures(BANNER_PAGE, 1), "portrait, default margin")

            figures.showControls(BANNER_PAGE)
            text.openTypographySheet()
            text.dragSheetSliderToMaximum(R.id.marginSlider)
            text.closeTypographySheet()
            figures.scrollToPage(BANNER_PAGE)
            val narrow = assertFillsContent(
                awaitBannerWidth("narrower than $portrait px after the widest margin") { it < portrait },
                "portrait, widest margin",
            )

            Rotation.toLandscape(TextModeActivity::class.java)
            figures.scrollToPage(BANNER_PAGE)
            val landscape = assertFillsContent(
                awaitBannerWidth("wider than $narrow px in landscape") { it > narrow },
                "landscape, Readable Line Length on",
            )

            figures.showControls(BANNER_PAGE)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.readableLineLengthSwitch, false)
            text.closeTypographySheet()
            figures.scrollToPage(BANNER_PAGE)
            assertFillsContent(
                awaitBannerWidth("wider than $landscape px with Readable Line Length off") { it > landscape },
                "landscape, Readable Line Length off",
            )

            figures.scrollToPage(0)
            val photo = figures.awaitFigures(0, 1)
            val figure = photo.figures.single()
            val viewport = figures.recyclerHeight()
            assertTrue(
                "in landscape the photograph must be capped at 80% of the $viewport px viewport, it is ${figure.heightPx} px",
                figure.heightPx <= viewport * MAX_VIEWPORT_FRACTION + 1,
            )
            assertTrue(
                "the capped photograph must be narrower than the content, it is ${figure.widthPx} px of " +
                    "${figures.contentWidth(photo)} px",
                figure.widthPx < figures.contentWidth(photo),
            )
            TextModeFiguresTest.assertAspect(figure, FigureFixtures.BETWEEN_WIDTH_POINTS, FigureFixtures.BETWEEN_HEIGHT_POINTS)

            Rotation.toPortrait(TextModeActivity::class.java)
            text.finish()
        }
    }

    @Test
    @TestId("TXT-82")
    fun lineSpacingLeavesNoOversizedGapUnderAFigure() {
        for (spacing in SPACINGS) {
            TestEnvironment.defaultPreferences.edit()
                .putFloat(Preferences.textModeLineSpacingKey, spacing)
                .commit()
            TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
                text.enterFromReader()
                val snapshot = figures.awaitFigures(0, 1)
                assertEquals("the stored line spacing must apply", spacing, snapshot.lineSpacingMultiplier, SPACING_TOLERANCE)
                val figure = snapshot.figures.single()
                val line = figures.figureLineHeight(0, 0)
                val body = figures.bodyLineHeight(0)
                assertTrue(
                    "at line spacing $spacing the figure line ($line px) must hold the whole figure (${figure.heightPx} px)",
                    line >= figure.heightPx,
                )
                assertTrue(
                    "at line spacing $spacing the gap under the figure (${line - figure.heightPx} px) must stay under " +
                        "one body line ($body px)",
                    line - figure.heightPx <= body,
                )
                text.finish()
            }
        }
    }

    private fun frameOf(pages: RecyclerView): Frame? {
        val item = pages.findViewHolderForAdapterPosition(0)?.itemView ?: return null
        val view = item.findViewById<TextView>(R.id.pageText) ?: return null
        if (view.visibility != View.VISIBLE) return null
        val spanned = view.text as? android.text.Spanned ?: return null
        val span = TextModeFigureSpan.spansIn(spanned).firstOrNull() ?: return null
        val layout = view.layout ?: return null
        val line = layout.getLineForOffset(spanned.getSpanStart(span))
        return Frame(item.height, view.height, layout.getLineTop(line), span.widthPx, span.heightPx, span.bitmapLoaded)
    }

    private fun awaitBannerWidth(condition: String, predicate: (Int) -> Boolean): TextModePageSnapshot =
        Await.untilValue(
            condition = "the banner on page ${BANNER_PAGE + 1} is drawn $condition",
            timeoutMs = Await.LONG_TIMEOUT_MS,
            read = { text.snapshot(BANNER_PAGE) },
        ) { snapshot ->
            val figure = snapshot?.figures?.singleOrNull()
            figure != null && figure.bitmapLoaded && figure.drawn && predicate(figure.widthPx)
        }!!

    private fun assertFillsContent(snapshot: TextModePageSnapshot, state: String): Int {
        val figure = snapshot.figures.single()
        val content = figures.contentWidth(snapshot)
        assertTrue(
            "$state: the banner must span the $content px content width, it is ${figure.widthPx} px",
            abs(figure.widthPx - content) <= WIDTH_TOLERANCE_PX,
        )
        TextModeFiguresTest.assertAspect(figure, BANNER_WIDTH_POINTS, BANNER_HEIGHT_POINTS)
        return figure.widthPx
    }

    companion object {
        private const val BANNER_PAGE = 2
        private const val BANNER_WIDTH_POINTS = 468f
        private const val BANNER_HEIGHT_POINTS = 90f
        private const val WIDTH_TOLERANCE_PX = 2
        private const val MAX_VIEWPORT_FRACTION = 0.8f
        private const val SETTLE_MS = 500L
        private const val SPACING_TOLERANCE = 0.001f
        private val SPACINGS = listOf(1.0f, 1.8f)
    }
}
