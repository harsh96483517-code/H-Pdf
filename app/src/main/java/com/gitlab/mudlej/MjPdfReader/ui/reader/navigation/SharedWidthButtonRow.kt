// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.widget.TextViewCompat
import com.gitlab.mudlej.MjPdfReader.R

internal class SharedWidthButtonRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private var decidedForWidth = -1

    var isSharingWidth = false
        private set

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(widthMeasureSpec)
        val bounded = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED
        if (bounded && available != decidedForWidth) {
            decidedForWidth = available
            shareWidth(false)
            shareWidth(naturalWidth() > available)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun naturalWidth(): Int {
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        return paddingStart + paddingEnd + children.sumOf { child ->
            child.measure(unbounded, unbounded)
            val params = child.layoutParams as LayoutParams
            child.measuredWidth + params.marginStart + params.marginEnd
        }
    }

    private fun shareWidth(share: Boolean) {
        if (share == isSharingWidth) {
            return
        }
        isSharingWidth = share
        val minTextSize = resources.getDimensionPixelSize(R.dimen.reader_snackbar_button_min_text_size)
        children.forEach { child ->
            val params = child.layoutParams as LayoutParams
            params.width = if (share) 0 else LayoutParams.WRAP_CONTENT
            params.weight = if (share) 1f else 0f
            child.layoutParams = params
            val label = child as? TextView ?: return@forEach
            if (share) {
                label.tag = label.textSize
                label.maxLines = 1
                label.ellipsize = null
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    label,
                    minTextSize.coerceAtMost(label.textSize.toInt()),
                    label.textSize.toInt(),
                    1,
                    TypedValue.COMPLEX_UNIT_PX,
                )
            } else {
                TextViewCompat.setAutoSizeTextTypeWithDefaults(label, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
                (label.tag as? Float)?.let { label.setTextSize(TypedValue.COMPLEX_UNIT_PX, it) }
            }
        }
    }
}
