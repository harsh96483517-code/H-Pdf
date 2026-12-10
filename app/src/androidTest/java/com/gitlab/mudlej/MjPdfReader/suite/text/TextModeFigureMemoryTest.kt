// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.performance.MainThreadStalls
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.VERY_LONG)
class TextModeFigureMemoryTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    private class Observed {
        var samples = 0
        var peakBytes = 0
        var peakEntries = 0
        var peakPending = 0
        var maxBytes = 0
        val loadedPages = HashSet<Int>()
    }

    @Test
    @TestId("TXT-86")
    fun scrollingSixtyImagePagesTwiceKeepsTheFigureCacheBounded() {
        TextFixtures.launchReader(FigureFixtures.HEAVY).use {
            text.enterFromReader()
            figures.awaitFigures(0, 1)
            figures.hideControls(0)
            val observed = Observed()

            val (_, stalls) = MainThreadStalls.during {
                scrollThrough(observed, towardsEnd = true)
                scrollThrough(observed, towardsEnd = false)
            }

            val settled = Await.untilValue(
                condition = "every figure render has finished or been dropped after the scroll",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { figures.cacheStats() },
            ) { it.pendingCount == 0 }
            record(observed, settled.sizeBytes)
            Log.i(
                TAG,
                "stalls longest ${stalls.longestMs} ms, stalled ${stalls.stalledMs} ms, count ${stalls.stalls}, " +
                    "samples ${stalls.samples.take(SAMPLE_LINES)}",
            )
            Log.i(
                TAG,
                "cache peak ${observed.peakBytes} of ${observed.maxBytes} bytes, entries ${observed.peakEntries}, " +
                    "pending ${observed.peakPending}, pages seen loaded ${observed.loadedPages.size}, samples ${observed.samples}",
            )

            assertTrue(
                "the scroll must show the figures of many pages, saw ${observed.loadedPages.size}",
                observed.loadedPages.size >= FigureFixtures.HEAVY_PAGES / 3,
            )
            assertTrue(
                "the figure cache must never hold more than its ${observed.maxBytes} byte maximum, peak ${observed.peakBytes}",
                observed.peakBytes <= observed.maxBytes,
            )
            assertEquals("pending renders must return to 0", 0, settled.pendingCount)
            val onMain = stalls.samples.filter { (frames, _) -> RENDER_FRAMES.any { frames.contains(it) } }
            assertTrue("figure rendering must never run on the main thread, samples: $onMain", onMain.isEmpty())
            Screens.assertTopIs(TextModeActivity::class.java)
            figures.awaitFigures(text.firstVisiblePosition(), 1)

            text.finish()
        }
    }

    private fun scrollThrough(observed: Observed, towardsEnd: Boolean) {
        val target = if (towardsEnd) FigureFixtures.HEAVY_PAGES - 1 else 0
        repeat(FLING_BUDGET) {
            sample(observed)
            val reached = TestEnvironment.onMainThread {
                val manager = text.layoutManager()
                if (towardsEnd) manager.findLastVisibleItemPosition() == target else manager.findFirstVisibleItemPosition() == target
            }
            if (reached && atEdge(towardsEnd)) return
            if (towardsEnd) text.flingUpOnce() else flingDownOnce()
        }
        throw AssertionError("the list did not reach page ${target + 1} within $FLING_BUDGET flings")
    }

    private fun atEdge(towardsEnd: Boolean): Boolean = TestEnvironment.onMainThread {
        !text.pages().canScrollVertically(if (towardsEnd) 1 else -1)
    }

    private fun sample(observed: Observed) {
        val visible = Await.untilValue(
            condition = "every figure on the visible pages has its bitmap",
            timeoutMs = Await.LONG_TIMEOUT_MS,
            read = {
                TestEnvironment.onMainThread {
                    val manager = text.layoutManager()
                    (manager.findFirstVisibleItemPosition()..manager.findLastVisibleItemPosition()).toList()
                }.map { position -> position to text.snapshot(position) }
            },
        ) { pages ->
            pages.isNotEmpty() && pages.all { (_, snapshot) ->
                snapshot != null && snapshot.figures.isNotEmpty() && snapshot.figures.all { it.bitmapLoaded }
            }
        }
        visible.forEach { (position, _) -> observed.loadedPages.add(position) }
        val stats = figures.cacheStats()
        observed.samples++
        observed.maxBytes = stats.maxBytes
        observed.peakEntries = maxOf(observed.peakEntries, stats.entryCount)
        observed.peakPending = maxOf(observed.peakPending, stats.pendingCount)
        record(observed, stats.sizeBytes)
    }

    private fun record(observed: Observed, bytes: Int) {
        observed.peakBytes = maxOf(observed.peakBytes, bytes)
    }

    private fun flingDownOnce() {
        val bounds = text.recyclerBounds()
        TestEnvironment.uiDevice.swipe(
            bounds.centerX(),
            bounds.top + (bounds.height() * TextModeRobot.SWIPE_NEAR_FRACTION).toInt(),
            bounds.centerX(),
            bounds.top + (bounds.height() * TextModeRobot.SWIPE_FAR_FRACTION).toInt(),
            TextModeRobot.FLING_STEPS,
        )
        text.awaitScrollIdle()
    }

    companion object {
        private const val TAG = "TextModeFigureMemory"
        private const val FLING_BUDGET = 200
        private const val SAMPLE_LINES = 5
        private val RENDER_FRAMES = listOf("renderPageRegion", "RenderPageRegion")
    }
}
