// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import com.gitlab.mudlej.MjPdfReader.R

internal class TopBarTitleFit private constructor(private val toolbar: Toolbar) : View.OnLayoutChangeListener {

    private val minTextSize = toolbar.resources.getDimension(R.dimen.top_bar_title_min_text_size)
    private val step = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, toolbar.resources.displayMetrics)
    private var fullTextSize = 0f
    private var fittedText: CharSequence? = null

    override fun onLayoutChange(
        view: View, left: Int, top: Int, right: Int, bottom: Int,
        oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
    ) {
        val title = titleView() ?: return
        if (fullTextSize == 0f) fullTextSize = title.textSize
        if (title.text != fittedText) {
            fittedText = title.text
            if (title.textSize != fullTextSize) {
                title.post { title.setTextSize(TypedValue.COMPLEX_UNIT_PX, fullTextSize) }
                return
            }
        }
        val layout = title.layout ?: return
        if (layout.lineCount > 0 && layout.getEllipsisCount(0) > 0 && title.textSize > minTextSize) {
            val fitted = largestFittingSize(title)
            title.post { title.setTextSize(TypedValue.COMPLEX_UNIT_PX, fitted) }
        }
    }

    private fun largestFittingSize(title: TextView): Float {
        val available = title.width - title.compoundPaddingLeft - title.compoundPaddingRight
        val paint = TextPaint(title.paint)
        val text = title.text
        var size = title.textSize
        while (size > minTextSize) {
            size = maxOf(minTextSize, size - step)
            paint.textSize = size
            if (paint.measureText(text, 0, text.length) <= available) break
        }
        return size
    }

    private fun titleView(): TextView? {
        val title = toolbar.title ?: return null
        return toolbar.children.filterIsInstance<TextView>().firstOrNull { it.text.toString() == title.toString() }
    }

    companion object {
        fun attach(toolbar: Toolbar) {
            if (toolbar.getTag(R.id.top_bar_title_fit) != null) return
            val fit = TopBarTitleFit(toolbar)
            toolbar.setTag(R.id.top_bar_title_fit, fit)
            toolbar.addOnLayoutChangeListener(fit)
        }
    }
}
