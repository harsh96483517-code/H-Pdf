// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.actions

import android.graphics.PointF
import android.graphics.Rect
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.RawInput
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.hamcrest.CoreMatchers.allOf

object BottomBar {

    const val ABSENCE_WINDOW_MS = 1_000L

    val longPressHoldMs: Long
        get() = ViewConfiguration.getLongPressTimeout() + LONG_PRESS_MARGIN_MS

    fun isVisible(): Boolean = TestEnvironment.onMainThread {
        barOrNull()?.visibility == View.VISIBLE
    }

    fun childCount(): Int = TestEnvironment.onMainThread { layoutOrNull()?.childCount ?: 0 }

    fun labels(): List<String> = TestEnvironment.onMainThread {
        val layout = layoutOrNull() ?: return@onMainThread emptyList()
        (0 until layout.childCount).map { index ->
            buttonAt(layout, index).contentDescription?.toString()
                ?: throw ConditionTimeoutException(
                    "Bottom bar child $index carries no content description, so it was not built from a " +
                        "configured action."
                )
        }
    }

    fun awaitLabels(expected: List<String>, timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.untilValue(
            "the bottom bar holds exactly $expected in order",
            timeoutMs,
            read = { labels() },
        ) { it == expected }
    }

    fun awaitChildCount(expected: Int, timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.untilValue(
            "the bottom bar holds exactly $expected buttons",
            timeoutMs,
            read = { childCount() },
        ) { it == expected }
    }

    fun awaitVisible(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the bottom bar is visible", timeoutMs) { isVisible() }
    }

    fun awaitHidden(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the bottom bar leaves the screen", timeoutMs) { !isVisible() }
    }

    fun assertStaysVisible(windowMs: Long = ABSENCE_WINDOW_MS) {
        Await.assertThroughout(
            condition = "the bottom bar stays on screen",
            windowMs = windowMs,
        ) { isVisible() }
    }

    fun assertStaysHidden(windowMs: Long = ABSENCE_WINDOW_MS) {
        Await.assertThroughout(
            condition = "the bottom bar stays off screen",
            windowMs = windowMs,
        ) { !isVisible() }
    }

    fun hasLabel(label: String): Boolean = labels().contains(label)

    fun assertNoLabel(label: String, windowMs: Long = ABSENCE_WINDOW_MS) {
        Await.assertThroughout(
            condition = "the bottom bar holds no button labelled \"$label\"",
            windowMs = windowMs,
        ) { !hasLabel(label) }
    }

    fun tap(label: String) {
        onView(
            allOf(
                withContentDescription(label),
                isDescendantOfA(withId(R.id.bottomBarLayout)),
                isDisplayed(),
            )
        ).perform(click())
        TestEnvironment.waitForIdleSync()
    }

    fun longPress(label: String) {
        val bounds = boundsOf(label)
        RawInput.pressAndHold(
            PointF(bounds.exactCenterX(), bounds.exactCenterY()),
            longPressHoldMs,
        )
        TestEnvironment.waitForIdleSync()
    }

    fun boundsOf(label: String): Rect = TestEnvironment.onMainThread {
        val layout = layoutOrNull()
            ?: throw ConditionTimeoutException("The reader has no bottom bar layout")
        val child = (0 until layout.childCount)
            .map { buttonAt(layout, it) }
            .firstOrNull { it.contentDescription?.toString() == label }
            ?: throw ConditionTimeoutException(
                "The bottom bar holds no button labelled \"$label\", it holds ${labelsOf(layout)}"
            )
        val location = IntArray(2)
        child.getLocationOnScreen(location)
        Rect(location[0], location[1], location[0] + child.width, location[1] + child.height)
    }

    private fun labelsOf(layout: ViewGroup): List<String?> =
        (0 until layout.childCount).map { buttonAt(layout, it).contentDescription?.toString() }

    private fun buttonAt(layout: ViewGroup, index: Int): View {
        val child = layout.getChildAt(index)
        return child.findViewById(R.id.bottomBarButton) ?: child
    }

    private fun layoutOrNull(): ViewGroup? = activityOrNull()?.findViewById(R.id.bottomBarLayout)

    fun barBoundsOnScreen(): Rect = boundsOnScreenOf(R.id.bottomBar)

    fun readerBoundsOnScreen(): Rect {
        val bounds = boundsOnScreenOf(R.id.mainLayout)
        val padding = TestEnvironment.onMainThread {
            val reader = activityOrNull()?.findViewById<View>(R.id.mainLayout)
                ?: throw ConditionTimeoutException("The reader has no main layout")
            Rect(reader.paddingLeft, reader.paddingTop, reader.paddingRight, reader.paddingBottom)
        }
        return Rect(
            bounds.left + padding.left,
            bounds.top + padding.top,
            bounds.right - padding.right,
            bounds.bottom - padding.bottom,
        )
    }

    fun pagesBoundsOnScreen(): Rect = boundsOnScreenOf(R.id.pdfView)

    private fun boundsOnScreenOf(@IdRes viewId: Int): Rect = TestEnvironment.onMainThread {
        val view = activityOrNull()?.findViewById<View>(viewId)
            ?: throw ConditionTimeoutException("The reader has no view with id $viewId")
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun barOrNull(): View? = activityOrNull()?.findViewById(R.id.bottomBar)

    private fun activityOrNull(): MainActivity? =
        TestEnvironment.resumedActivityOfType(MainActivity::class.java) as? MainActivity

    private const val LONG_PRESS_MARGIN_MS = 400L
}
