// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsActionSelectionRowBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogChoiceListBinding
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun showActionSelectionPreferenceDialog(
    context: Context,
    @StringRes titleRes: Int,
    rows: MutableList<ActionSelectionRow>,
    defaultRows: List<ActionSelectionRow>,
    onApply: (List<ActionSelectionRow>) -> Unit,
) {
    val adapter = ActionSelectionAdapter(rows)
    val recyclerView = SettingsDialogChoiceListBinding.inflate(LayoutInflater.from(context)).root
    recyclerView.adapter = adapter
    val touchHelper = ItemTouchHelper(ActionSelectionTouchCallback(adapter))
    adapter.onDragRequested = touchHelper::startDrag
    touchHelper.attachToRecyclerView(recyclerView)

    val dialog = MaterialAlertDialogBuilder(context)
        .setTitle(titleRes)
        .setView(recyclerView)
        .setPositiveButton(R.string.apply) { _, _ -> onApply(rows) }
        .setNegativeButton(R.string.cancel, null)
        .setNeutralButton(R.string.reset, null)
        .create()

    dialog.setOnShowListener {
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
            rows.resetTo(defaultRows)
            adapter.notifyDataSetChanged()
            recyclerView.scrollToPosition(0)
        }
    }
    dialog.show()
}

internal data class ActionSelectionRow(
    val action: ConfigurableAction,
    var enabled: Boolean,
    val locked: Boolean = false,
) {
    init {
        if (locked) {
            enabled = true
        }
    }
}

internal fun List<ActionSelectionRow>.enabledActionIds(): Set<String> {
    return filter { it.enabled || it.locked }.map { it.action.id }.toSet()
}

internal fun List<ActionSelectionRow>.actionIds(): List<String> {
    return map { it.action.id }
}

private fun MutableList<ActionSelectionRow>.resetTo(defaultRows: List<ActionSelectionRow>) {
    clear()
    addAll(defaultRows.map { it.copy() })
}

internal fun MutableList<ActionSelectionRow>.move(from: Int, to: Int): Boolean {
    if (from !in indices || to !in indices) {
        return false
    }
    if (this[from].locked || this[to].locked) {
        return false
    }
    add(to, removeAt(from))
    return true
}

private class ActionSelectionAdapter(
    private val rows: MutableList<ActionSelectionRow>,
) : RecyclerView.Adapter<ActionSelectionViewHolder>() {

    var onDragRequested: ((RecyclerView.ViewHolder) -> Unit)? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ActionSelectionViewHolder {
        return ActionSelectionViewHolder(
            SettingsActionSelectionRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )
    }

    override fun onBindViewHolder(holder: ActionSelectionViewHolder, position: Int) {
        holder.bind(rows[position], onDragRequested)
    }

    override fun getItemCount() = rows.size

    fun move(from: Int, to: Int): Boolean {
        if (!rows.move(from, to)) return false
        notifyItemMoved(from, to)
        return true
    }
}

private class ActionSelectionViewHolder(
    private val binding: SettingsActionSelectionRowBinding,
) : RecyclerView.ViewHolder(binding.root) {

    @SuppressLint("ClickableViewAccessibility")
    fun bind(
        row: ActionSelectionRow,
        onDragRequested: ((RecyclerView.ViewHolder) -> Unit)?,
    ) {
        val checkbox = binding.actionSelectionCheckBox
        checkbox.setOnCheckedChangeListener(null)
        checkbox.isChecked = row.enabled || row.locked
        checkbox.isEnabled = !row.locked
        itemView.isActivated = checkbox.isChecked
        checkbox.setOnCheckedChangeListener { _, isChecked ->
            row.enabled = isChecked
            itemView.isActivated = isChecked
        }
        binding.actionSelectionTitle.setText(row.action.titleRes)
        val noteText = itemView.context.actionAvailabilityNote(row.action)
        binding.actionSelectionNote.text = noteText.orEmpty()
        binding.actionSelectionNote.isVisible = noteText != null
        itemView.setOnClickListener(
            if (row.locked) null else View.OnClickListener { checkbox.toggle() }
        )
        itemView.isClickable = !row.locked
        val dragHandle = binding.actionSelectionDragHandle
        dragHandle.visibility = if (row.locked) View.INVISIBLE else View.VISIBLE
        dragHandle.setOnTouchListener(
            if (row.locked) {
                null
            } else {
                View.OnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onDragRequested?.invoke(this)
                    }
                    true
                }
            }
        )
    }
}

private class ActionSelectionTouchCallback(
    private val adapter: ActionSelectionAdapter,
) : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {

    override fun isLongPressDragEnabled() = false

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder,
    ): Boolean {
        return adapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
}
