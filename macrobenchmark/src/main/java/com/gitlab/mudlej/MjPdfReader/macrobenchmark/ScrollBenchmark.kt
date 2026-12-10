// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.macrobenchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.awaitStableChildCount
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.awaitVisible
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.flingContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    @PerfTest("PERF-25")
    fun scrollingAContinuousDocumentStaysWithinAJankBudget() {
        measureFlings(BenchmarkTargets.PAGES_500, DOCUMENT_FLINGS)
    }

    @Test
    @PerfTest("PERF-26")
    fun scrollingAScannedDocumentStaysWithinAJankBudget() {
        measureFlings(BenchmarkTargets.SCANNED_40, DOCUMENT_FLINGS)
    }

    @Test
    @PerfTest("PERF-45")
    fun textModeScrollsSmoothlyThroughALargeDocument() {
        BenchmarkFixtures.requireFixture(BenchmarkTargets.PAGES_500)
        benchmarkRule.measureRepeated(
            packageName = BenchmarkTargets.PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = BenchmarkCompilation.AS_A_SHIPPED_APP_RUNS,
            startupMode = StartupMode.WARM,
            iterations = FRAME_ITERATIONS,
            setupBlock = {
                startActivityAndWait(BenchmarkTargets.textModeIntent(BenchmarkTargets.PAGES_500))
                device.awaitStableChildCount(BenchmarkTargets.TEXT_PAGES)
            },
        ) {
            device.flingContent(BenchmarkTargets.TEXT_PAGES, TEXT_MODE_FLINGS)
        }
    }

    private fun measureFlings(fixture: String, flings: Int) {
        BenchmarkFixtures.requireFixture(fixture)
        benchmarkRule.measureRepeated(
            packageName = BenchmarkTargets.PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = BenchmarkCompilation.AS_A_SHIPPED_APP_RUNS,
            startupMode = StartupMode.WARM,
            iterations = FRAME_ITERATIONS,
            setupBlock = {
                startActivityAndWait(BenchmarkTargets.viewIntent(fixture))
                device.awaitVisible(BenchmarkTargets.PDF_VIEW)
            },
        ) {
            device.flingContent(BenchmarkTargets.PDF_VIEW, flings)
        }
    }

    private companion object {
        const val FRAME_ITERATIONS = 10
        const val DOCUMENT_FLINGS = 8
        const val TEXT_MODE_FLINGS = 15
    }
}
