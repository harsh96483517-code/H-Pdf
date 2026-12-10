// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.performance

import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import android.view.Choreographer
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment

class MainThreadStalls private constructor() {

    data class Slow(val name: String, val count: Int, val totalMs: Long, val longestMs: Long)

    data class Report(
        val longestMs: Long,
        val stalledMs: Long,
        val stalls: Int,
        val messages: List<Slow>,
        val samples: List<Pair<String, Int>>,
    )

    @Volatile private var lastFrameAt = 0L
    private var longestMs = 0L
    private var stalledMs = 0L
    private var stalls = 0
    private var dispatching: String? = null
    private val messages = LinkedHashMap<String, LongArray>()
    private val samples = HashMap<String, Int>()
    @Volatile private var running = true
    private var dispatchStartedAt = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            noteFrame()
            if (running) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val printer = Printer { line ->
        val now = SystemClock.uptimeMillis()
        if (line.startsWith(DISPATCHING)) {
            dispatching = line.removePrefix(DISPATCHING)
            dispatchStartedAt = now
        } else {
            val name = dispatching
            val took = now - dispatchStartedAt
            dispatchStartedAt = 0L
            dispatching = null
            if (name != null && took >= STALL_MS && TEST_SUPPORT !in name) {
                val entry = messages.getOrPut(name.replace(IDENTITY, "")) { LongArray(3) }
                entry[0]++
                entry[1] += took
                entry[2] = maxOf(entry[2], took)
            }
        }
    }

    private val sampler = Thread {
        val main = Looper.getMainLooper().thread
        while (running) {
            if (SystemClock.uptimeMillis() - lastFrameAt >= SAMPLE_AFTER_MS) {
                val frames = main.stackTrace
                val top = frames.firstOrNull()
                if (top != null && top.methodName !in IDLE_METHODS) {
                    val app = frames.filter { it.className.startsWith(APP_PACKAGE) && SUITE_PACKAGE !in it.className }
                    val key = if (app.isEmpty()) {
                        "${top.className}.${top.methodName}"
                    } else {
                        app.take(SAMPLE_DEPTH).joinToString(" < ") {
                            "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
                        }
                    }
                    synchronized(samples) { samples[key] = (samples[key] ?: 0) + 1 }
                }
            }
            SystemClock.sleep(SAMPLE_INTERVAL_MS)
        }
    }.apply { isDaemon = true }

    private fun noteFrame() {
        val now = SystemClock.uptimeMillis()
        val gap = now - lastFrameAt
        lastFrameAt = now
        if (gap > longestMs) longestMs = gap
        if (gap >= STALL_MS) {
            stalls++
            stalledMs += gap
        }
    }

    private fun start() {
        TestEnvironment.onMainThread {
            lastFrameAt = SystemClock.uptimeMillis()
            Looper.getMainLooper().setMessageLogging(printer)
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
        sampler.start()
    }

    private fun stop(): Report {
        val report = TestEnvironment.onMainThread {
            noteFrame()
            running = false
            Looper.getMainLooper().setMessageLogging(null)
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            Report(
                longestMs, stalledMs, stalls,
                messages.map { (name, entry) -> Slow(name, entry[0].toInt(), entry[1], entry[2]) }
                    .sortedByDescending { it.totalMs },
                emptyList(),
            )
        }
        sampler.join()
        return report.copy(
            samples = synchronized(samples) { samples.toList() }.sortedByDescending { it.second },
        )
    }

    companion object {
        const val STALL_MS = 50L
        private const val SAMPLE_AFTER_MS = 30L
        private const val SAMPLE_INTERVAL_MS = 10L
        private const val SAMPLE_DEPTH = 3
        private const val DISPATCHING = ">>>>> Dispatching to "
        private const val APP_PACKAGE = "com.gitlab.mudlej.MjPdfReader"
        private const val SUITE_PACKAGE = ".suite."
        private const val TEST_SUPPORT = "androidx.test"
        private val IDLE_METHODS = setOf("nativePollOnce", "wait", "park")
        private val IDENTITY = Regex("\\{[0-9a-f]+\\}|@[0-9a-f]+")

        fun <T> during(block: () -> T): Pair<T, Report> {
            val stalls = MainThreadStalls()
            stalls.start()
            val result = try {
                block()
            } catch (error: Throwable) {
                stalls.stop()
                throw error
            }
            return result to stalls.stop()
        }
    }
}
