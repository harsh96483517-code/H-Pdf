// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.RawInput
import com.gitlab.mudlej.MjPdfReader.suite.core.Rotation
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.IntentStubs
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureGeometry
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeZoomView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeFigureInteractionTest {

    @get:Rule
    val rules = SuiteRules.standard()

    @get:Rule
    val intents = IntentsRule()

    private val text = TextModeRobot()
    private val reader = ReaderRobot()
    private val figures = TextFigures(text)

    @Test
    @TestId("TXT-83")
    fun copyAndShareAcrossAFigureCarryNoObjectReplacementCharacter() {
        IntentStubs.clearClipboard()
        IntentStubs.stubChooser()
        IntentStubs.stubEveryOutgoingIntent()

        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)

            val expected = selectAcrossTheFigure()
            text.tapActionModeItem(copyLabel())
            val copied = Await.untilValue(
                condition = "the clipboard carries the copied selection",
                read = { IntentStubs.clipboardText() },
            ) { !it.isNullOrEmpty() }!!
            assertFalse("Copy must not put U+FFFC on the clipboard: ${CapturedReflow.literal(copied)}", copied.contains(OBJECT))
            assertEquals("Copy must give both paragraphs without the figure", expected, copied)
            text.awaitActionModeGone()

            val shared = selectAcrossTheFigure()
            text.tapActionModeItem(text.string(R.string.share))
            val sent = Intents.getIntents()
                .filter { it.action == Intent.ACTION_CHOOSER }
                .mapNotNull { chooser ->
                    @Suppress("DEPRECATION")
                    (chooser.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent)
                        ?.takeIf { it.action == Intent.ACTION_SEND && it.type == "text/plain" }
                        ?.getStringExtra(Intent.EXTRA_TEXT)
                }
            assertEquals("Share must send one text through the chooser", 1, sent.size)
            assertFalse("Share must not send U+FFFC: ${CapturedReflow.literal(sent.single())}", sent.single().contains(OBJECT))
            assertEquals("Share must send both paragraphs without the figure", shared, sent.single())
            text.awaitActionModeGone()

            text.finish()
        }
    }

    @Test
    @TestId("TXT-84")
    fun tappingAFigureOpensTheViewerAndBackKeepsTheScrollPosition() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)
            TestEnvironment.onMainThread { text.pages().scrollBy(0, SCROLL_OFFSET_PX) }
            TestEnvironment.waitForIdleSync()
            val before = scrollPosition()
            assertTrue("the list must have scrolled into page 1 before the tap, it is at $before", before.second < 0)
            val controlsBefore = text.controlsVisibility()

            openViewer()
            TestEnvironment.uiDevice.pressBack()
            Screens.awaitTopIs(TextModeActivity::class.java)
            TestEnvironment.waitForIdleSync()

            assertEquals("back from the viewer must return to the same scroll position", before, scrollPosition())
            assertEquals(
                "the tap that opened the viewer must not toggle the text mode controls",
                controlsBefore,
                text.controlsVisibility(),
            )
            assertEquals("the controls stay hidden", View.GONE, text.controlsVisibility())

            text.finish()
        }
    }

    @Test
    @TestId("TXT-85")
    fun theFigureViewerKeepsItsFigureAndZoomThroughRotation() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)

            val viewer = openViewer()
            val center = TestEnvironment.onMainThread {
                val view = viewer.findViewById<View>(R.id.figureZoomView)
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                android.graphics.PointF(location[0] + view.width / 2f, location[1] + view.height / 2f)
            }
            doubleTap(center)
            val zoomed = Await.untilValue(
                condition = "a double tap zooms the figure in",
                read = { zoomState() },
            ) { it != null && it[0] > ZOOMED_SCALE }!!

            Rotation.toLandscape(TextModeFigureActivity::class.java)
            awaitViewerLoaded()
            val turned = Await.untilValue(
                condition = "the viewer keeps its zoom after the rotation",
                read = { zoomState() },
            ) { it != null && abs(it[0] - zoomed[0]) < SCALE_TOLERANCE }!!
            assertEquals("the zoom scale survives the rotation", zoomed[0], turned[0], SCALE_TOLERANCE)
            Screens.assertTopIs(TextModeFigureActivity::class.java)

            Rotation.toPortrait(TextModeFigureActivity::class.java)
            awaitViewerLoaded()
            TestEnvironment.uiDevice.pressBack()
            Screens.awaitTopIs(TextModeActivity::class.java)
            figures.awaitFigures(0, 1)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-87")
    fun theFigureViewerInIncognitoWritesNoHistory() {
        val intent = ReaderRobot.viewIntent(TextFixtures.uri(FigureFixtures.BETWEEN_PARAGRAPHS))
            .putExtra(PDF.incognitoKey, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            text.awaitReaderSettled()
            val hash = reader.awaitFileHashResolved()
            Records.assertNoRowFor(hash)

            text.openFromReaderMenu()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)
            val viewer = openViewer()
            assertTrue(
                "the viewer must be told it is incognito",
                TestEnvironment.onMainThread { viewer.intent.getBooleanExtra(PDF.incognitoKey, false) },
            )
            Records.assertNoRowFor(hash)

            TestEnvironment.uiDevice.pressBack()
            Screens.awaitTopIs(TextModeActivity::class.java)
            TestEnvironment.uiDevice.pressBack()
            text.awaitFinished()
            Screens.awaitTopIs(MainActivity::class.java)

            Records.assertNoRowFor(hash)
            assertNull("incognito text mode and its figure viewer must write no record", Records.byHash(hash))
        }
    }

    @Test
    @TestId("TXT-96")
    fun copyingASelectionOfOnlyAFigureLeavesTheClipboardAlone() {
        setClipboard(SENTINEL)

        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)

            val page = text.pageText(0)
            val mark = page.indexOf(OBJECT)
            val word = page.indexOf(FigureFixtures.BETWEEN_BEFORE)
            text.longPressCharOffset(0, word + LONG_PRESS_INSET)
            text.awaitActionMode()
            text.extendSelection(0, mark, mark + 1)
            assertEquals("the selection must be the figure alone", OBJECT, text.selectedText(0))

            text.tapActionModeItem(copyLabel())
            text.awaitActionModeGone()
            assertEquals("Copy of a lone figure must leave the clipboard as it was", SENTINEL, IntentStubs.clipboardText())

            text.finish()
        }
    }

    @Test
    @TestId("TXT-97")
    fun keyboardCopyAcrossAFigureCarriesNoObjectReplacementCharacter() {
        IntentStubs.clearClipboard()

        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)

            val expected = selectAcrossTheFigure()
            TestEnvironment.uiDevice.pressKeyCode(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            val copied = Await.untilValue(
                condition = "Ctrl+C puts the selection on the clipboard",
                read = { IntentStubs.clipboardText() },
            ) { !it.isNullOrEmpty() }!!
            assertFalse("Ctrl+C must not put U+FFFC on the clipboard: ${CapturedReflow.literal(copied)}", copied.contains(OBJECT))
            assertEquals("Ctrl+C must copy both paragraphs without the figure", expected, copied)

            text.finish()
        }
    }

    private fun selectAcrossTheFigure(): String {
        val page = text.pageText(0)
        val start = page.indexOf(FigureFixtures.BETWEEN_BEFORE)
        val afterStart = page.indexOf(FigureFixtures.BETWEEN_AFTER)
        assertTrue("page 1 must carry both paragraphs, it reads: ${CapturedReflow.literal(page)}", start >= 0 && afterStart > start)
        val end = afterStart + FigureFixtures.BETWEEN_AFTER.length
        text.longPressCharOffset(0, start + LONG_PRESS_INSET)
        text.awaitActionMode()
        text.extendSelection(0, start, end)
        val selected = text.selectedText(0)
        assertEquals("the selection must run from the first paragraph into the second", page.substring(start, end), selected)
        assertTrue("the selection must hold the figure", selected!!.contains(OBJECT))
        return TextModeFigureGeometry.stripFigures(selected)
    }

    private fun openViewer(): TextModeFigureActivity {
        val point = figures.figureCenter(0, 0)
        TestEnvironment.uiDevice.click(point.x.toInt(), point.y.toInt())
        Screens.awaitTopIs(TextModeFigureActivity::class.java)
        return awaitViewerLoaded()
    }

    private fun awaitViewerLoaded(): TextModeFigureActivity =
        Await.untilNotNull("the figure viewer shows its rendered figure", Await.LONG_TIMEOUT_MS) {
            TestEnvironment.onMainThread {
                val viewer = TestEnvironment.resumedActivityOfType(TextModeFigureActivity::class.java)
                    as? TextModeFigureActivity
                viewer?.takeIf { it.findViewById<View>(R.id.figureProgressBar).visibility == View.GONE }
            }
        }

    private fun doubleTap(point: android.graphics.PointF) {
        repeat(2) { tap ->
            if (tap > 0) SystemClock.sleep(TAP_GAP_MS)
            val down = RawInput.down(point)
            SystemClock.sleep(TAP_PRESS_MS)
            RawInput.up(down, point)
        }
        TestEnvironment.waitForIdleSync()
    }

    private fun zoomState(): FloatArray? = TestEnvironment.onMainThread {
        val viewer = TestEnvironment.resumedActivityOfType(TextModeFigureActivity::class.java) ?: return@onMainThread null
        viewer.findViewById<TextModeZoomView>(R.id.figureZoomView)?.saveState()
    }

    private fun scrollPosition(): Pair<Int, Int> = TestEnvironment.onMainThread {
        val manager = text.layoutManager()
        val position = manager.findFirstVisibleItemPosition()
        position to (manager.findViewByPosition(position)?.top ?: Int.MIN_VALUE)
    }

    private fun setClipboard(value: String) = TestEnvironment.onMainThread {
        val clipboard = TestEnvironment.targetContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(SENTINEL_LABEL, value))
    }

    private fun copyLabel(): String = TestEnvironment.targetContext.getString(android.R.string.copy)

    companion object {
        private const val OBJECT = FigureFixtures.OBJECT_REPLACEMENT.toString()
        private const val SCROLL_OFFSET_PX = 120
        private const val LONG_PRESS_INSET = 2
        private const val ZOOMED_SCALE = 1.5f
        private const val SCALE_TOLERANCE = 0.05f
        private const val TAP_PRESS_MS = 40L
        private const val TAP_GAP_MS = 120L
        private const val SENTINEL = "a clip from before the figure was copied"
        private const val SENTINEL_LABEL = "sentinel"
    }
}
