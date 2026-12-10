// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.settings

import android.graphics.Rect
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.ReadingMode
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.ui.settings.ReadingModeDialogFragment
import com.gitlab.mudlej.MjPdfReader.ui.settings.ReadingModePreviewView
import com.google.android.material.card.MaterialCardView

data class ReadingModeTile(
    val mode: String,
    val label: String,
    val summary: String,
    val checked: Boolean,
    val bounds: Rect,
    val labelLines: Int,
    val summaryEllipsized: Boolean,
    val animating: Boolean,
)

object ReadingModeDialogRobot {

    fun open(rowTitle: String, timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        SettingsScreen.tapRow(rowTitle)
        awaitShown(timeoutMs)
    }

    fun awaitShown(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the Reading Mode dialog shows its four tiles", timeoutMs) {
            TestEnvironment.onMainThread { gridOrNull()?.takeIf { it.childCount == ReadingMode.entries.size } != null }
        }
    }

    fun awaitGone(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the Reading Mode dialog is gone", timeoutMs) {
            TestEnvironment.onMainThread { gridOrNull() == null }
        }
    }

    fun tiles(): List<ReadingModeTile> = TestEnvironment.onMainThread {
        val grid = gridOrNull() ?: throw ConditionTimeoutException("The Reading Mode dialog is not showing")
        (0 until grid.childCount)
            .map { grid.getChildAt(it) as MaterialCardView }
            .sortedBy { grid.getChildAdapterPosition(it) }
            .map { card ->
                val label = card.findViewById<TextView>(R.id.readingModeLabel)
                val summary = card.findViewById<TextView>(R.id.readingModeSummary)
                val layout = summary.layout
                ReadingModeTile(
                    mode = card.tag as String,
                    label = label.text.toString(),
                    summary = summary.text.toString(),
                    checked = card.isChecked,
                    bounds = boundsOf(card),
                    labelLines = label.lineCount,
                    summaryEllipsized = layout != null && layout.getEllipsisCount(layout.lineCount - 1) > 0,
                    animating = card.findViewById<ReadingModePreviewView>(R.id.readingModePreview).isAnimating,
                )
            }
    }

    fun previews(): List<ReadingModePreviewView> = TestEnvironment.onMainThread {
        val grid = gridOrNull() ?: throw ConditionTimeoutException("The Reading Mode dialog is not showing")
        (0 until grid.childCount).map { grid.getChildAt(it).findViewById(R.id.readingModePreview) }
    }

    fun checkedModes(): List<String> = tiles().filter { it.checked }.map { it.mode }

    fun awaitChecked(mode: ReadingMode, timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.untilValue(
            "the Reading Mode dialog marks only ${mode.name} as selected",
            timeoutMs,
            read = { runCatching { checkedModes() }.getOrNull() },
        ) { it == listOf(mode.name) }
    }

    fun pick(mode: ReadingMode) {
        val tile = tiles().firstOrNull { it.mode == mode.name }
            ?: throw ConditionTimeoutException("The Reading Mode dialog shows no ${mode.name} tile")
        TestEnvironment.uiDevice.click(tile.bounds.centerX(), tile.bounds.centerY())
        TestEnvironment.waitForIdleSync()
    }

    private fun gridOrNull(): RecyclerView? {
        val fragment = SettingsScreen.fragmentOrNull() ?: return null
        val dialog = fragment.childFragmentManager.findFragmentByTag(ReadingModeDialogFragment.TAG) as? DialogFragment
        return dialog?.dialog?.takeIf { it.isShowing }?.findViewById(R.id.readingModeGrid)
    }

    private fun boundsOf(view: android.view.View): Rect {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }
}
