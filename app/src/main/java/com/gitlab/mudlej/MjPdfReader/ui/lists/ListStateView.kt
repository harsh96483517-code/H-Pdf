// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.lists

import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.LineHeightSpan
import android.text.style.TextAppearanceSpan
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.ViewListStateBinding

class ListStateView(private val binding: ViewListStateBinding) {

    private val context = binding.root.context
    private val titleGap = context.resources.getDimensionPixelSize(R.dimen.spacing_small)

    fun showLoading() {
        show(null, context.getString(R.string.loading))
    }

    fun showEmpty(@DrawableRes icon: Int, @StringRes text: Int) {
        show(icon, titled(context.getString(text)))
    }

    fun showNoResults() {
        show(R.drawable.search_icon, titled(context.getString(R.string.search_no_results)))
    }

    fun hide() {
        binding.message.isVisible = false
        binding.root.isVisible = false
    }

    private fun show(@DrawableRes icon: Int?, text: CharSequence) {
        binding.listStateIcon.isVisible = icon != null
        icon?.let(binding.listStateIcon::setImageResource)
        binding.message.text = text
        binding.message.isVisible = true
        binding.root.isVisible = true
    }

    private fun titled(text: String): CharSequence {
        val titleEnd = text.indexOf('\n').takeIf { it >= 0 } ?: text.length
        return SpannableString(text).apply {
            setSpan(
                TextAppearanceSpan(context, R.style.TextAppearance_App_EmptyStateTitle),
                0,
                titleEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            if (titleEnd < text.length) {
                setSpan(TitleGapSpan(titleGap), 0, titleEnd + 1, Spanned.SPAN_PARAGRAPH)
            }
        }
    }

    private class TitleGapSpan(private val gap: Int) : LineHeightSpan {
        override fun chooseHeight(
            text: CharSequence,
            start: Int,
            end: Int,
            spanstartv: Int,
            lineHeight: Int,
            fm: Paint.FontMetricsInt,
        ) {
            if (end == (text as Spanned).getSpanEnd(this)) {
                fm.descent += gap
                fm.bottom += gap
            }
        }
    }
}
