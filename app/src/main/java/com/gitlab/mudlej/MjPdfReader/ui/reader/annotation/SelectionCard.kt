// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.showSwatchColor
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemColorSwatchBinding
import com.gitlab.mudlej.MjPdfReader.ui.settings.formatHexColor

internal enum class CardAction { COPY, SHARE, SEARCH_WEB, NOTE, TRANSLATE, READ_ALOUD, DELETE, DISCARD, STYLE, SWATCHES }

internal val SELECTION_ACTIONS: Set<CardAction> = CardAction.values().toSet() - CardAction.DELETE

internal data class SelectionCardState(
    val visible: Boolean = false,
    val atTop: Boolean = false,
    val actions: Set<CardAction> = SELECTION_ACTIONS,
    val underline: Boolean = false,
    val hasNote: Boolean = false,
    val hasLink: Boolean = false,
    val activeColor: Int? = null,
) {
    val showsSelection: Boolean get() = visible && CardAction.DISCARD in actions
}

internal class SelectionCard(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val onPlacementChanged: () -> Unit,
) {
    var state = SelectionCardState()
        private set
    private var rendered: SelectionCardState? = null
    private val swatchIds = mutableListOf<Int>()
    private val swatchColors = mutableMapOf<Int, Int>()

    init {
        binding.textSelectionActionCard.addOnLayoutChangeListener { card, _, _, _, _, _, _, _, _ ->
            card.post(onPlacementChanged)
        }
    }

    fun rebuildSwatches(colors: List<Int>, onColorPicked: (Int) -> Unit) {
        val container = binding.textSelectionActionContent
        val inflater = LayoutInflater.from(container.context)
        swatchIds.forEach { id -> container.findViewById<View>(id)?.let(container::removeView) }
        swatchIds.clear()
        swatchColors.clear()
        colors.forEach { color ->
            val swatch = ItemColorSwatchBinding.inflate(inflater, container, false)
            swatch.root.id = View.generateViewId()
            swatch.swatchColor.showSwatchColor(color)
            swatch.root.setOnClickListener { onColorPicked(color) }
            container.addView(swatch.root)
            swatchIds.add(swatch.root.id)
            swatchColors[swatch.root.id] = color
        }
        binding.textSelectionSwatchFlow.referencedIds =
            (listOf(binding.textSelectionStyleButton.id) + swatchIds).toIntArray()
        rendered = null
        render(state)
    }

    fun render(next: SelectionCardState) {
        val previous = rendered
        state = next
        if (previous == next) {
            return
        }
        rendered = next
        fun <T> changed(read: (SelectionCardState) -> T): Boolean = previous == null || read(previous) != read(next)

        CardAction.values().forEach { action ->
            if (changed { action in it.actions }) show(action, action in next.actions)
        }
        if (changed { it.underline }) showStyle(next.underline)
        if (changed { it.hasNote }) showNoteButton(next.hasNote)
        if (changed { it.hasLink }) showSearchWebButton(next.hasLink)
        if (changed { it.activeColor }) markActiveSwatch(next.activeColor)

        val card = binding.textSelectionActionCard
        if (changed { it.atTop } || (next.visible && changed { it.visible })) {
            val params = card.layoutParams as ConstraintLayout.LayoutParams
            params.width = ViewGroup.LayoutParams.WRAP_CONTENT
            params.verticalBias = if (next.atTop) 0f else 1f
            card.layoutParams = params
        }
        if (changed { it.visible }) card.visibility = visibilityOf(next.visible)

        val hidden = previous != null && previous.visible && !next.visible
        val moved = previous != null && previous.atTop != next.atTop
        if (hidden || moved) {
            onPlacementChanged()
        }
    }

    private fun show(action: CardAction, shown: Boolean) {
        val visibility = visibilityOf(shown)
        when (action) {
            CardAction.COPY -> binding.textSelectionCopyButton.visibility = visibility
            CardAction.SHARE -> binding.textSelectionShareButton.visibility = visibility
            CardAction.SEARCH_WEB -> binding.textSelectionSearchWebButton.visibility = visibility
            CardAction.NOTE -> binding.textSelectionNoteButton.visibility = visibility
            CardAction.TRANSLATE -> binding.textSelectionTranslateButton.visibility = visibility
            CardAction.READ_ALOUD -> binding.textSelectionReadAloudButton.visibility = visibility
            CardAction.DELETE -> binding.textSelectionDeleteHighlightButton.visibility = visibility
            CardAction.DISCARD -> binding.textSelectionDiscardButton.visibility = visibility
            CardAction.STYLE -> binding.textSelectionStyleButton.visibility = visibility
            CardAction.SWATCHES -> swatchIds.forEach { id -> swatch(id)?.visibility = visibility }
        }
    }

    private fun visibilityOf(shown: Boolean): Int = if (shown) View.VISIBLE else View.GONE

    private fun swatch(id: Int): View? = binding.textSelectionActionContent.findViewById(id)

    private fun showStyle(underline: Boolean) {
        val button = binding.textSelectionStyleButton
        button.setIconResource(if (underline) R.drawable.ic_style_underline else R.drawable.ic_style_highlight)
        button.contentDescription = activity.getString(
            if (underline) R.string.annotation_style_underline else R.string.annotation_style_highlight
        )
        swatchIds.forEach { id ->
            val view = swatch(id) ?: return@forEach
            val color = swatchColors[id] ?: return@forEach
            val palette = HighlightPalette.fromColor(color)
            view.contentDescription = when {
                underline -> activity.getString(
                    R.string.underline_color,
                    palette?.let { activity.getString(it.nameRes) } ?: formatHexColor(color),
                )
                palette != null -> activity.getString(palette.labelRes)
                else -> activity.getString(R.string.highlight_custom, formatHexColor(color))
            }
        }
    }

    private fun showNoteButton(hasNote: Boolean) {
        val button = binding.textSelectionNoteButton
        button.setIconResource(if (hasNote) R.drawable.ic_comment else R.drawable.ic_comment_add)
        button.contentDescription = activity.getString(if (hasNote) R.string.view_note else R.string.add_note)
    }

    private fun showSearchWebButton(hasLink: Boolean) {
        val button = binding.textSelectionSearchWebButton
        button.setIconResource(if (hasLink) R.drawable.ic_link else R.drawable.ic_web)
        button.contentDescription = activity.getString(if (hasLink) R.string.open_link else R.string.search_web)
    }

    private fun markActiveSwatch(active: Int?) {
        swatchIds.forEach { id ->
            val color = swatchColors[id]
            swatch(id)?.isSelected = active != null && color != null && color and RGB_MASK == active and RGB_MASK
        }
    }
}

private const val RGB_MASK = 0xFFFFFF
