// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassMotion
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassStyle
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeChipRowBinding
import com.google.android.material.chip.Chip

class LibraryChipRow(
    initial: ListFilter,
    private val onSelected: (ListFilter) -> Unit,
) : RecyclerView.Adapter<LibraryChipRow.ChipRowViewHolder>() {

    private var selected = initial

    fun show(filter: ListFilter) {
        if (selected == filter) return
        selected = filter
        notifyItemChanged(0, filter)
    }

    override fun getItemCount() = 1

    override fun getItemViewType(position: Int) = VIEW_TYPE

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChipRowViewHolder =
        ChipRowViewHolder(ItemHomeChipRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ChipRowViewHolder, position: Int) = holder.bind()

    override fun onBindViewHolder(holder: ChipRowViewHolder, position: Int, payloads: List<Any>) = holder.bind()

    inner class ChipRowViewHolder(private val binding: ItemHomeChipRowBinding) : RecyclerView.ViewHolder(binding.root) {
        private val chips = listOf(
            binding.chipAllFiles to ListFilter.ALL,
            binding.chipToRead to ListFilter.TO_READ,
            binding.chipReading to ListFilter.READING,
            binding.chipOnHold to ListFilter.ON_HOLD,
            binding.chipCompleted to ListFilter.COMPLETED,
            binding.chipAbandoned to ListFilter.ABANDONED,
        )

        init {
            chips.forEach { (chip, filter) ->
                chip.contentDescription = chip.text
                chip.text = ""
                GlassMotion.attachPress(chip, 0.9f)
                chip.setOnClickListener {
                    selected = filter
                    bind()
                    onSelected(filter)
                }
            }
        }

        fun bind() {
            // Rebuilt on every bind so a change in Settings > Liquid Glass shows up when the list refreshes.
            binding.chipDock.background = GlassStyle.capsule(binding.root.context)
            chips.forEach { (chip, filter) ->
                val on = filter == selected
                if (on && !chip.isChecked) {
                    chip.isChecked = true
                    pop(chip)
                } else {
                    chip.isChecked = on
                }
            }
        }

        /** A small grow-and-settle on the chip that was just selected. */
        private fun pop(chip: Chip) {
            val context = chip.context
            val duration = GlassMotion.duration(context, GlassMotion.SELECT)
            chip.animate().cancel()
            if (duration == 0L) {
                chip.scaleX = 1f
                chip.scaleY = 1f
                return
            }
            chip.scaleX = 0.86f
            chip.scaleY = 0.86f
            chip.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(duration)
                .setInterpolator(android.view.animation.OvershootInterpolator(2.2f))
                .start()
        }
    }

    companion object {
        private const val VIEW_TYPE = 9001
    }
}
