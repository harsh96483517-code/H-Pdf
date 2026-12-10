// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.showSwatchColor
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogChoiceListBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsHighlightColorAddRowBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsHighlightColorRowBinding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

internal val customHighlightSwatches = listOf(
    0xFFFF0000.toInt(),
    0xFFFF8000.toInt(),
    0xFFFFFF00.toInt(),
    0xFF00FF00.toInt(),
    0xFF00FFFF.toInt(),
    0xFFFF00FF.toInt(),
    0xFFFF8A80.toInt(),
    0xFFFFD180.toInt(),
    0xFFFFFF8D.toInt(),
    0xFFB9F6CA.toInt(),
    0xFF84FFFF.toInt(),
    0xFFEA80FC.toInt(),
)

fun showHighlightColorsPreferenceDialog(
    context: Context,
    preferences: Preferences,
    onSaved: () -> Unit,
) {
    val selection = HighlightColorSelection(preferences.getHighlightColors(), preferences.getCustomHighlightColors())
    var onSelectionChanged: () -> Unit = {}
    val recyclerView = SettingsDialogChoiceListBinding.inflate(LayoutInflater.from(context)).root
    lateinit var adapter: HighlightColorAdapter
    adapter = HighlightColorAdapter(
        selection = selection,
        onSelectionChanged = { onSelectionChanged() },
        onAddCustom = {
            showCustomHighlightColorDialog(context, selection::contains) { color ->
                val result = selection.addCustom(color)
                adapter.notifyItemInserted(selection.rows.lastIndex)
                recyclerView.scrollToPosition(selection.rows.size)
                if (result == CustomColorAddResult.ADDED_UNSELECTED) {
                    toast(context, context.getString(R.string.highlight_custom_color_added_unselected), Toast.LENGTH_SHORT)
                }
                onSelectionChanged()
            }
        },
    )
    recyclerView.adapter = adapter

    val dialog = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.highlight_colors)
        .setView(recyclerView)
        .setPositiveButton(R.string.apply) { _, _ ->
            preferences.setHighlightColors(selection.appliedColors, selection.customColors)
            onSaved()
        }
        .setNegativeButton(R.string.cancel, null)
        .setNeutralButton(R.string.reset, null)
        .create()

    dialog.setOnShowListener {
        val applyButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        fun refreshApplyEnabled() {
            applyButton.isEnabled = selection.canApply
        }
        onSelectionChanged = ::refreshApplyEnabled
        refreshApplyEnabled()
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
            selection.reset()
            adapter.notifyDataSetChanged()
            refreshApplyEnabled()
        }
    }
    dialog.show()
}

private fun showCustomHighlightColorDialog(
    context: Context,
    isInList: (Int) -> Boolean,
    onAdd: (Int) -> Unit,
) {
    val view = LayoutInflater.from(context).inflate(R.layout.dialog_custom_highlight_color, null)
    val swatchGrid = view.findViewById<LinearLayout>(R.id.custom_highlight_swatches)
    val preview = view.findViewById<MaterialCardView>(R.id.custom_highlight_preview)
    val hexLayout = view.findViewById<TextInputLayout>(R.id.custom_highlight_hex_layout)
    val hexInput = view.findViewById<TextInputEditText>(R.id.custom_highlight_hex)
    preview.showColorPreview(null)

    val swatchCells = customHighlightSwatches.chunked(SWATCH_COLUMNS).flatMap { rowColors ->
        val row = LinearLayout(context)
        swatchGrid.addView(row)
        rowColors.map { color ->
            row.addColorSwatch(color) {
                hexInput.setText(formatHexColor(color))
                hexInput.setSelection(hexInput.text?.length ?: 0)
            }
        }
    }

    val dialog = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.highlight_custom_color_title)
        .setView(view)
        .setPositiveButton(R.string.highlight_custom_color_add, null)
        .setNegativeButton(R.string.cancel, null)
        .create()

    fun enteredColor(): Int? = parseHexColor(hexInput.text?.toString().orEmpty())

    fun refresh() {
        val text = hexInput.text?.toString().orEmpty().trim()
        val color = enteredColor()
        preview.showColorPreview(color)
        swatchCells.forEachIndexed { index, cell -> cell.isSelected = customHighlightSwatches[index] == color }
        hexLayout.error = when {
            color != null && isInList(color) -> context.getString(R.string.highlight_custom_color_duplicate)
            color == null && text.removePrefix("#").length >= HEX_DIGITS -> context.getString(R.string.highlight_custom_color_invalid)
            else -> null
        }
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = color != null && !isInList(color)
    }

    fun submit() {
        val color = enteredColor() ?: return
        if (isInList(color)) return
        onAdd(color)
        dialog.dismiss()
    }

    hexInput.doAfterTextChanged { refresh() }
    hexInput.setOnEditorActionListener { _, actionId, _ ->
        if (actionId != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
        submit()
        true
    }
    dialog.setOnShowListener {
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { submit() }
        refresh()
    }
    dialog.show()
}

private class HighlightColorAdapter(
    private val selection: HighlightColorSelection,
    private val onSelectionChanged: () -> Unit,
    private val onAddCustom: () -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int): Int {
        return if (position < selection.rows.size) VIEW_TYPE_COLOR else VIEW_TYPE_ADD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_COLOR) {
            HighlightColorViewHolder(SettingsHighlightColorRowBinding.inflate(inflater, parent, false))
        } else {
            object : RecyclerView.ViewHolder(
                SettingsHighlightColorAddRowBinding.inflate(inflater, parent, false).root
            ) {}
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is HighlightColorViewHolder) {
            holder.bind(selection.rows[position], ::requestToggle, ::removeCustom)
        } else {
            holder.itemView.setOnClickListener { onAddCustom() }
        }
    }

    override fun getItemCount() = selection.rows.size + 1

    private fun requestToggle(row: HighlightColorRow): Boolean {
        if (!selection.toggle(row)) return false
        onSelectionChanged()
        return true
    }

    private fun removeCustom(row: HighlightColorRow) {
        val position = selection.rows.indexOf(row)
        if (position < 0 || !selection.removeCustom(row)) return
        notifyItemRemoved(position)
        onSelectionChanged()
    }
}

private class HighlightColorViewHolder(
    private val binding: SettingsHighlightColorRowBinding,
) : RecyclerView.ViewHolder(binding.root) {

    fun bind(
        row: HighlightColorRow,
        requestToggle: (HighlightColorRow) -> Boolean,
        removeCustom: (HighlightColorRow) -> Unit,
    ) {
        val context = itemView.context
        binding.highlightColorCheckBox.isChecked = row.enabled
        itemView.isActivated = row.enabled
        binding.highlightColorSwatch.showSwatchColor(row.color)
        val name = row.preset?.let { context.getString(it.nameRes) } ?: formatHexColor(row.color)
        binding.highlightColorTitle.text = name
        binding.highlightColorRemove.isVisible = row.isCustom
        binding.highlightColorRemove.contentDescription = context.getString(R.string.highlight_colors_remove_custom, name)
        binding.highlightColorRemove.setOnClickListener { removeCustom(row) }
        itemView.setOnClickListener {
            if (requestToggle(row)) {
                binding.highlightColorCheckBox.isChecked = row.enabled
                itemView.isActivated = row.enabled
            } else {
                val message = context.getString(R.string.highlight_colors_max_toast, Preferences.highlightColorsCount)
                toast(context, message, Toast.LENGTH_SHORT)
            }
        }
    }
}

private const val VIEW_TYPE_COLOR = 0
private const val VIEW_TYPE_ADD = 1
private const val SWATCH_COLUMNS = 6
private const val HEX_DIGITS = 6
