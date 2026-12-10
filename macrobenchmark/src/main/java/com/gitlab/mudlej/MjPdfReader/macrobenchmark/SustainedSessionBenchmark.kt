// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.macrobenchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.awaitVisible
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.turnPagesBackward
import com.gitlab.mudlej.MjPdfReader.macrobenchmark.BenchmarkGestures.turnPagesForward
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class SustainedSessionBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    @PerfTest("PERF-50")
    fun sustainedSessionDegradationRatioFirstSegment() {
        measurePageTurns(warmUpTurns = 0)
    }

    @Test
    @PerfTest("PERF-50")
    fun sustainedSessionDegradationRatioLastSegment() {
        measurePageTurns(warmUpTurns = WARM_UP_TURNS)
    }

    private fun measurePageTurns(warmUpTurns: Int) {
        BenchmarkFixtures.requireFixture(BenchmarkTargets.PAGES_500)
        benchmarkRule.measureRepeated(
            packageName = BenchmarkTargets.PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = BenchmarkCompilation.AS_A_SHIPPED_APP_RUNS,
            startupMode = StartupMode.WARM,
            iterations = ITERATIONS,
            setupBlock = {
                startActivityAndWait(BenchmarkTargets.viewIntent(BenchmarkTargets.PAGES_500))
                device.awaitVisible(BenchmarkTargets.PDF_VIEW)
                device.turnPagesBackward(BenchmarkTargets.PDF_VIEW, warmUpTurns + MEASURED_TURNS + RETURN_MARGIN_TURNS)
                if (warmUpTurns > 0) {
                    device.turnPagesForward(BenchmarkTargets.PDF_VIEW, warmUpTurns)
                }
            },
        ) {
            device.turnPagesForward(BenchmarkTargets.PDF_VIEW, MEASURED_TURNS)
        }
    }

    private companion object {
        const val ITERATIONS = 2
        const val MEASURED_TURNS = 20
        const val WARM_UP_TURNS = 60
        const val RETURN_MARGIN_TURNS = 10
    }
}
