// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Rect
import android.text.Spanned
import android.util.Log
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import androidx.test.runner.lifecycle.Stage
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureSpan
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.LONG)
class TextModeFigureCacheTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    private data class FigureOnScreen(val index: Int, val visible: Boolean, val loaded: Boolean, val drawn: Boolean, val bytes: Long)

    @Test
    @TestId("TXT-94")
    fun goingHomeEmptiesTheFigureCacheAndReturningLoadsTheVisibleFigureAgain() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            assertTrue("the visible figure must be cached before Home", figures.cacheStats().entryCount >= 1)

            TestEnvironment.uiDevice.pressHome()
            Screens.awaitStage(TextModeActivity::class.java, Stage.STOPPED)
            TestEnvironment.onMainThread {
                Screens.liveActivitiesOfType(TextModeActivity::class.java).forEach {
                    it.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                }
            }
            val hidden = Await.untilValue(
                condition = "the figure cache is emptied once text mode is hidden",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { figures.cacheStats() },
            ) { it.entryCount == 0 && it.sizeBytes == 0 && it.pendingCount == 0 }
            Log.i(TAG, "cache after Home: $hidden")

            bringTextModeToFront()
            Screens.awaitTopIs(TextModeActivity::class.java)
            val back = figures.awaitFigures(0, 1)
            assertTrue("the returned figure must have its bitmap", back.figures.single().bitmapLoaded)
            assertTrue("the cache must hold the visible figure again", figures.cacheStats().entryCount >= 1)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-95")
    fun figuresEvictedFromAPageLargerThanTheCacheReloadWhenScrolledBackTo() {
        TextFixtures.launchReader(FigureFixtures.TALL_PAGE).use {
            text.enterFromReader()
            figures.hideControls(0)
            val maxBytes = figures.cacheStats().maxBytes
            val all = Await.untilValue(
                condition = "the tall page lays out its figures",
                read = { figuresOnScreen() },
            ) { it.size == FigureFixtures.TALL_PAGE_FIGURES }
            val total = all.sumOf { it.bytes }
            assertTrue(
                "the fixture must need more bytes ($total) than the $maxBytes byte cache, or eviction is not exercised",
                total > maxBytes,
            )

            var maxSeen = 0
            var firstEvicted = false
            for (direction in listOf(1, -1)) {
                while (true) {
                    val settled = awaitVisibleFiguresLoaded()
                    val stats = figures.cacheStats()
                    maxSeen = maxOf(maxSeen, stats.sizeBytes)
                    assertTrue(
                        "the cache must stay at or under $maxBytes bytes, it holds ${stats.sizeBytes}",
                        stats.sizeBytes <= maxBytes,
                    )
                    if (direction > 0 && !settled.first().loaded) firstEvicted = true
                    if (!scrollStep(direction)) break
                }
            }
            Log.i(TAG, "tall page: total $total bytes, cache max $maxBytes, peak $maxSeen, first evicted $firstEvicted")
            assertTrue("scrolling to the bottom must evict the first figure, or reloading is not exercised", firstEvicted)
            val top = awaitVisibleFiguresLoaded()
            assertTrue("back at the top the first figure must be on screen and loaded again", top.first().visible && top.first().loaded)

            text.finish()
        }
    }

    private fun awaitVisibleFiguresLoaded(): List<FigureOnScreen> = Await.untilValue(
        condition = "every figure on screen has its bitmap and is drawn",
        timeoutMs = Await.LONG_TIMEOUT_MS,
        read = { figuresOnScreen() },
    ) { list -> list.isNotEmpty() && list.filter { it.visible }.all { it.loaded && it.drawn } }

    private fun scrollStep(direction: Int): Boolean {
        val moved = TestEnvironment.onMainThread {
            val pages = text.pages()
            if (!pages.canScrollVertically(direction)) {
                false
            } else {
                pages.scrollBy(0, direction * pages.height / 2)
                true
            }
        }
        TestEnvironment.waitForIdleSync()
        return moved
    }

    private fun figuresOnScreen(): List<FigureOnScreen> = TestEnvironment.onMainThread {
        val view = text.itemView(0)?.findViewById<TextView>(R.id.pageText)
            ?: throw ConditionTimeoutException("The tall page has no page text view bound")
        val layout = view.layout ?: return@onMainThread emptyList()
        val spanned = view.text as? Spanned ?: return@onMainThread emptyList()
        val screen = text.recyclerBounds()
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        TextModeFigureSpan.spansIn(spanned).mapIndexed { index, span ->
            val line = layout.getLineForOffset(spanned.getSpanStart(span))
            val top = location[1] + view.totalPaddingTop + layout.getLineTop(line)
            val rect = Rect(location[0], top, location[0] + span.widthPx, top + span.heightPx)
            FigureOnScreen(
                index,
                Rect.intersects(rect, screen),
                span.bitmapLoaded,
                !span.drawnBounds.isEmpty,
                span.widthPx.toLong() * span.heightPx * BYTES_PER_PIXEL,
            )
        }
    }

    private fun bringTextModeToFront() {
        TaskSwitch.allowingAppSwitch {
            TestEnvironment.onMainThread {
                val manager = TestEnvironment.targetContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val task = manager.appTasks.firstOrNull {
                    it.taskInfo.topActivity?.className == TextModeActivity::class.java.name
                } ?: throw ConditionTimeoutException("No task of the app has text mode on top")
                task.moveToFront()
            }
            TestEnvironment.uiDevice.waitForIdle()
        }
    }

    companion object {
        private const val TAG = "TextModeFigureCache"
        private const val BYTES_PER_PIXEL = 4L
    }
}
