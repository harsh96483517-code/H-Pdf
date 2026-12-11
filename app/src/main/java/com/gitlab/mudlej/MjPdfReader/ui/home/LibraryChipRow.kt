// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeChipRowBinding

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

    inner class ChipRowViewHolder(binding: ItemHomeChipRowBinding) : RecyclerView.ViewHolder(binding.root) {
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
                chip.tag = chip.text
                chip.contentDescription = chip.text
                chip.setOnClickListener {
                    selected = filter
                    bind()
                    onSelected(filter)
                }
            }
        }

        fun bind() {
            chips.forEach { (chip, filter) ->
                val on = filter == selected
                chip.isChecked = on
                // Icon only, the name shows on the selected chip.
                chip.text = if (on) chip.tag as? CharSequence else ""
            }
        }
    }

    companion object {
        private const val VIEW_TYPE = 9001
    }
}
