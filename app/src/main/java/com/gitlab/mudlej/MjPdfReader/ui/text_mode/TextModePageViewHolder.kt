// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.text.Spannable
import android.view.ActionMode
import android.view.GestureDetector
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import androidx.annotation.MainThread
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.TextModePageItemBinding
import com.gitlab.mudlej.MjPdfReader.core.io.plainTextShareIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.WebSearch
import com.google.android.material.snackbar.Snackbar

class TextModePageViewHolder(
    private val binding: TextModePageItemBinding,
    private val onRetry: (Int) -> Unit,
    private val viewportHeight: () -> Int,
    private val viewportWidth: () -> Int,
    private val scheduleFigures: () -> Unit,
    private val onOpenFigure: (TextModeFigureSpan) -> Unit,
) : RecyclerView.ViewHolder(binding.root) {

    private var attached = false
    private var figureSpans: Array<TextModeFigureSpan> = emptyArray()
    private val textLocation = IntArray(2)
    private val pagesLocation = IntArray(2)

    init {
        installFigureTapListener()
        binding.pageText.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (figureSpans.isNotEmpty() && (top != oldTop || bottom != oldBottom)) scheduleFigures()
        }
    }

    fun bind(state: TextModePageState, settings: TextModeSettings) {
        val context = binding.root.context
        val colors = settings.theme.colors(context)
        val horizontalPadding = dp(settings.horizontalMargin)

        binding.root.setBackgroundColor(colors.background)
        applyPlaceholderHeight(state)
        binding.pageContainer.setPaddingRelative(
            horizontalPadding,
            binding.pageContainer.paddingTop,
            horizontalPadding,
            binding.pageContainer.paddingBottom,
        )
        applyReadableLineLength(settings)
        applyThemeColors(colors)
        binding.pageLabel.text = context.getString(R.string.text_mode_page_label, state.pageIndex + 1)
        binding.pageText.textSize = settings.fontSize
        binding.pageText.typeface = settings.fontFamily.typeface()
        binding.pageText.setLineSpacing(0f, settings.lineSpacing)
        binding.pageText.customSelectionActionModeCallback = selectionActionModeCallback()
        figureSpans = emptyArray()

        binding.pageProgressBar.visibility = View.GONE
        binding.pageMessage.visibility = View.GONE
        binding.pageText.visibility = View.GONE
        binding.pageMessage.setOnClickListener(null)
        binding.pageMessage.isClickable = false
        TextViewCompat.setCompoundDrawablesRelativeWithIntrinsicBounds(binding.pageMessage, 0, 0, 0, 0)

        when (state) {
            is TextModePageState.NotLoaded,
            is TextModePageState.Loading -> {
                binding.pageProgressBar.visibility = View.VISIBLE
                binding.pageMessage.visibility = View.VISIBLE
                binding.pageMessage.text = context.getString(R.string.text_mode_loading_page)
            }
            is TextModePageState.Ready -> {
                binding.pageText.visibility = View.VISIBLE
                figureSpans = TextModeFigureSpan.spansIn(state.text)
                TextModeListIndentSpan.spansIn(state.text).forEach { it.measure(binding.pageText.paint) }
                prepareFigures(settings, horizontalPadding)
                binding.pageText.text = state.text
                if (figureSpans.isNotEmpty()) scheduleFigures()
            }
            is TextModePageState.Empty -> {
                binding.pageMessage.visibility = View.VISIBLE
                binding.pageMessage.text = context.getString(R.string.text_mode_no_text)
            }
            is TextModePageState.Error -> {
                binding.pageMessage.visibility = View.VISIBLE
                binding.pageMessage.text = context.getString(
                    R.string.text_mode_failed_page,
                ) + " " + context.getString(R.string.text_mode_retry)
                TextViewCompat.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    binding.pageMessage, 0, R.drawable.ic_refresh, 0, 0,
                )
                binding.pageMessage.setOnClickListener { onRetry(state.pageIndex) }
            }
            is TextModePageState.TooLarge -> {
                binding.pageMessage.visibility = View.VISIBLE
                binding.pageMessage.text = context.getString(R.string.page_text_too_large)
            }
        }
    }

    fun onAttached() {
        attached = true
    }

    fun onDetached() {
        attached = false
    }

    @MainThread
    fun collectFigureSlots(
        pages: View,
        bitmaps: TextModeFigureBitmaps,
        into: MutableList<Pair<TextModeFigureKey, TextModeFigureSlot>>,
    ) {
        val pageText = binding.pageText
        if (!attached || figureSpans.isEmpty() || pageText.visibility != View.VISIBLE) return
        val layout = pageText.layout ?: return
        val text = pageText.text as? android.text.Spanned ?: return
        pageText.getLocationInWindow(textLocation)
        pages.getLocationInWindow(pagesLocation)
        val offset = textLocation[1] - pagesLocation[1] + pageText.totalPaddingTop - pageText.scrollY
        for (span in figureSpans) {
            val start = text.getSpanStart(span)
            if (start < 0) continue
            val top = offset + layout.getLineTop(layout.getLineForOffset(start))
            val key = span.key
            into.add(key to TextModeFigureSlot(top, top + span.heightPx, bitmaps.renderBytes(key)))
        }
    }

    @MainThread
    fun onFigureChanged(key: TextModeFigureKey) {
        if (figureSpans.isEmpty()) return
        val text = binding.pageText.text as? Spannable ?: return
        var changed = false
        for (span in figureSpans) {
            if (span.key != key) continue
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            if (start < 0 || end <= start) continue
            text.setSpan(span, start, end, text.getSpanFlags(span))
            changed = true
        }
        if (changed) binding.pageText.invalidate()
    }

    private fun prepareFigures(settings: TextModeSettings, horizontalPadding: Int) {
        if (figureSpans.isEmpty()) return
        val resources = binding.root.resources
        val metrics = resources.displayMetrics
        val available = viewportWidth().takeIf { it > 0 } ?: metrics.widthPixels
        val maxWidth = if (settings.readableLineLength) {
            resources.getDimensionPixelSize(R.dimen.text_mode_content_max_width)
        } else {
            0
        }
        val containerWidth = if (maxWidth > 0) minOf(available, maxWidth) else available
        val contentWidth = containerWidth - 2 * horizontalPadding -
            binding.pageText.totalPaddingLeft - binding.pageText.totalPaddingRight
        val viewport = viewportHeight().takeIf { it > 0 } ?: metrics.heightPixels
        val description = binding.root.context.getString(R.string.text_mode_figure_description)
        for (span in figureSpans) {
            span.resize(contentWidth, viewport, metrics.density, settings.lineSpacing)
            span.describe(description)
            span.onMissing = scheduleFigures
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installFigureTapListener() {
        val pageText = binding.pageText
        val detector = GestureDetector(
            pageText.context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(event: MotionEvent): Boolean {
                    if (pageText.hasSelection()) return false
                    val span = figureAt(event.x, event.y) ?: return false
                    onOpenFigure(span)
                    return true
                }
            },
        )
        pageText.setOnTouchListener { _, event ->
            if (figureSpans.isNotEmpty()) detector.onTouchEvent(event)
            false
        }
    }

    @MainThread
    fun isFigureTap(rawX: Float, rawY: Float): Boolean {
        val pageText = binding.pageText
        if (figureSpans.isEmpty() || pageText.visibility != View.VISIBLE || pageText.hasSelection()) return false
        val location = IntArray(2)
        pageText.getLocationOnScreen(location)
        return figureAt(rawX - location[0], rawY - location[1]) != null
    }

    private fun figureAt(viewX: Float, viewY: Float): TextModeFigureSpan? {
        val pageText = binding.pageText
        val x = viewX - pageText.totalPaddingLeft + pageText.scrollX
        val y = viewY - pageText.totalPaddingTop + pageText.scrollY
        return figureSpans.firstOrNull { !it.drawnBounds.isEmpty && it.drawnBounds.contains(x, y) }
    }

    private fun applyThemeColors(colors: ReaderThemeColors) {
        val labelColor = ColorStateList.valueOf(colors.label)
        binding.pageLabel.backgroundTintList = ColorStateList.valueOf(colors.pill)
        binding.pageLabel.setTextColor(labelColor)
        binding.pageMessage.setTextColor(labelColor)
        TextViewCompat.setCompoundDrawableTintList(binding.pageMessage, labelColor)
        binding.pageProgressBar.setIndicatorColor(colors.label)
        binding.pageText.setTextColor(colors.text)
    }

    @MainThread
    fun debugSnapshot(position: Int): TextModePageSnapshot? {
        if (!BuildConfig.DEBUG) {
            return null
        }
        return TextModePageSnapshot(
            position = position,
            pageText = binding.pageText.text,
            pageTextVisible = binding.pageText.visibility == View.VISIBLE,
            textSizePx = binding.pageText.textSize,
            lineSpacingMultiplier = binding.pageText.lineSpacingMultiplier,
            typeface = binding.pageText.typeface,
            containerPaddingLeft = binding.pageContainer.paddingLeft,
            containerPaddingTop = binding.pageContainer.paddingTop,
            containerPaddingRight = binding.pageContainer.paddingRight,
            containerPaddingBottom = binding.pageContainer.paddingBottom,
            containerMeasuredWidth = binding.pageContainer.measuredWidth,
            paragraphDirection = binding.pageText.layout?.getParagraphDirection(0) ?: 0,
            figures = figureSpans.map { span ->
                TextModeFigureSnapshot(
                    span.pageIndex,
                    span.widthPx,
                    span.heightPx,
                    span.bitmapLoaded,
                    !span.drawnBounds.isEmpty,
                )
            },
        )
    }

    private fun selectionActionModeCallback(): ActionMode.Callback {
        return object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.add(0, SEARCH_WEB_SELECTION_ID, 11, R.string.search_web)
                binding.pageText.selectionMode = mode
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                if (!binding.pageText.selectionHasFigures()) return false
                menu.removeGroup(android.R.id.textAssist)
                menu.removeItem(android.R.id.textAssist)
                return true
            }

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                if (item.itemId == android.R.id.shareText) return shareSelection(mode)
                if (item.intent?.action == Intent.ACTION_PROCESS_TEXT) return processSelectionWithoutFigures(mode, item)
                val selectedText = selectedText().takeIf { it.isNotBlank() } ?: return false
                when (item.itemId) {
                    SEARCH_WEB_SELECTION_ID -> searchWeb(selectedText)
                    else -> return false
                }
                mode.finish()
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (binding.pageText.selectionMode === mode) binding.pageText.selectionMode = null
            }
        }
    }

    private fun selectedText(): String = TextModeFigureGeometry.stripFigures(rawSelectedText())

    private fun rawSelectedText(): String = binding.pageText.selectedRawText()

    private fun shareSelection(mode: ActionMode): Boolean {
        val stripped = selectedText()
        if (stripped.isNotBlank()) {
            val context = binding.root.context
            runCatching { context.startActivity(plainTextShareIntent(context.getString(R.string.share), stripped)) }
        }
        mode.finish()
        return true
    }

    private fun processSelectionWithoutFigures(mode: ActionMode, item: MenuItem): Boolean {
        val raw = rawSelectedText()
        if (!raw.contains(StructuredBlock.Figure.OBJECT_REPLACEMENT)) return false
        val template = item.intent ?: return false
        val stripped = TextModeFigureGeometry.stripFigures(raw)
        if (stripped.isNotBlank()) {
            val intent = Intent(template)
                .putExtra(Intent.EXTRA_PROCESS_TEXT, stripped)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            runCatching { binding.root.context.startActivity(intent) }
        }
        mode.finish()
        return true
    }

    private fun searchWeb(text: String) {
        val context = binding.root.context
        if (!WebSearch.open(context, text)) {
            AppSnackbar.make(binding.root, context.getString(R.string.no_app_to_open_link), Snackbar.LENGTH_LONG).show()
        }
    }

    private fun applyPlaceholderHeight(state: TextModePageState) {
        val isPlaceholder = state is TextModePageState.NotLoaded || state is TextModePageState.Loading
        val minHeight = if (isPlaceholder) {
            val height = (viewportHeight() * PLACEHOLDER_VIEWPORT_FRACTION).toInt()
            if (height > 0) {
                height
            } else {
                binding.root.resources.getDimensionPixelSize(R.dimen.text_mode_placeholder_fallback_height)
            }
        } else {
            0
        }
        if (binding.root.minimumHeight != minHeight) {
            binding.root.minimumHeight = minHeight
        }
    }

    private fun applyReadableLineLength(settings: TextModeSettings) {
        val params = binding.pageContainer.layoutParams as ConstraintLayout.LayoutParams
        val maxWidth = if (settings.readableLineLength) {
            binding.root.resources.getDimensionPixelSize(R.dimen.text_mode_content_max_width)
        } else {
            0
        }
        if (params.matchConstraintMaxWidth != maxWidth) {
            params.matchConstraintMaxWidth = maxWidth
            binding.pageContainer.layoutParams = params
        }
    }

    private fun dp(value: Int): Int {
        return (value * binding.root.resources.displayMetrics.density).toInt()
    }

    private companion object {
        const val SEARCH_WEB_SELECTION_ID = 1002
        const val PLACEHOLDER_VIEWPORT_FRACTION = 0.65f
    }
}
