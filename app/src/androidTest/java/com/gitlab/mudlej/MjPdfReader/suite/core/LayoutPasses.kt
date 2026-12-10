// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.core

import android.app.Activity
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.util.concurrent.atomic.AtomicInteger

data class LayoutCount(val passes: Int, val requesters: List<String>) {

    fun describe(): String =
        if (requesters.isEmpty()) "$passes layout passes"
        else "$passes layout passes, requested by ${requesters.joinToString()}"
}

class LayoutPasses private constructor(private val activity: Activity) {

    private val passes = AtomicInteger()
    private val requesters = LinkedHashSet<String>()
    private val listener = ViewTreeObserver.OnGlobalLayoutListener { passes.incrementAndGet() }
    private var observer: ViewTreeObserver? = null
    private var watching = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!watching) return
            collectRequesters(activity.window.decorView)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun begin() {
        TestEnvironment.onMainThread {
            observer = activity.window.decorView.viewTreeObserver.also { it.addOnGlobalLayoutListener(listener) }
            watching = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    fun stop(): LayoutCount {
        TestEnvironment.waitForIdleSync()
        return TestEnvironment.onMainThread {
            watching = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(listener)
            observer = null
            LayoutCount(passes.get(), requesters.toList())
        }
    }

    private fun collectRequesters(view: View): Boolean {
        if (view.visibility == View.GONE || !view.isLayoutRequested) return false
        var childRequested = false
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (collectRequesters(view.getChildAt(index))) childRequested = true
            }
        }
        if (!childRequested) requesters.add(nameOf(view))
        return true
    }

    private fun nameOf(view: View): String {
        val own = idName(view)
        if (own != null) return "${view.javaClass.simpleName} $own"
        var parent = view.parent
        while (parent is View) {
            idName(parent)?.let { return "${view.javaClass.simpleName} in $it" }
            parent = parent.parent
        }
        return view.javaClass.simpleName
    }

    private fun idName(view: View): String? {
        if (view.id == View.NO_ID) return null
        return runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
    }

    companion object {

        fun start(activity: Activity = requireResumed()): LayoutPasses =
            LayoutPasses(activity).also { it.begin() }

        private fun requireResumed(): Activity =
            TestEnvironment.resumedActivity()
                ?: throw ConditionTimeoutException("No activity is resumed, so there is no window to count layouts of")
    }
}
