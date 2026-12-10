// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.core

import android.graphics.PointF
import android.os.SystemClock

object GestureLayouts {

    const val STEP_PX = 16f
    const val SETTLE_MS = 600L
    const val HOLD_FRAMES = 8

    fun drag(
        from: PointF,
        engage: PointF,
        legs: List<PointF>,
        whileCounting: () -> Unit = {},
    ): LayoutCount {
        require(legs.isNotEmpty()) { "A counted drag needs at least one leg after it engages" }
        val downTime = RawInput.down(from)
        var at = moveAlong(downTime, from, engage)
        holdStill(downTime, at, SETTLE_MS)
        TestEnvironment.waitForIdleSync()
        val counter = LayoutPasses.start()
        val counted = try {
            legs.forEach { leg -> at = moveAlong(downTime, at, leg) }
            whileCounting()
            counter.stop()
        } catch (error: Throwable) {
            runCatching { counter.stop() }
            RawInput.up(downTime, at)
            throw error
        }
        holdStill(downTime, at, HOLD_FRAMES * RawInput.FRAME_INTERVAL_MS)
        RawInput.up(downTime, at)
        TestEnvironment.waitForIdleSync()
        return counted
    }

    private fun moveAlong(downTime: Long, from: PointF, to: PointF): PointF {
        RawInput.pointsAlong(from, to, STEP_PX).forEach { point ->
            RawInput.move(downTime, point)
            SystemClock.sleep(RawInput.FRAME_INTERVAL_MS)
        }
        return PointF(to.x, to.y)
    }

    private fun holdStill(downTime: Long, at: PointF, durationMs: Long) {
        val until = SystemClock.uptimeMillis() + durationMs
        while (SystemClock.uptimeMillis() < until) {
            RawInput.move(downTime, at)
            SystemClock.sleep(RawInput.FRAME_INTERVAL_MS)
        }
    }
}
