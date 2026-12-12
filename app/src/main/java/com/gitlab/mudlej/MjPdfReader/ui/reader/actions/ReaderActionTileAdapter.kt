// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.databinding.ItemReaderActionTileBinding

class ReaderActionTileAdapter(
    private val actions: List<ReaderAction?>,
    private val emphasizedCount: Int,
    private val emphasizedPositions: Set<Int>? = null,
    private val itemWidthPx: Int = 0,
    private val onActionClick: (ReaderAction) -> Unit,
) : RecyclerView.Adapter<ReaderActionTileAdapter.TileViewHolder>() {

    class TileViewHolder(val binding: ItemReaderActionTileBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemCount(): Int = actions.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileViewHolder {
        return TileViewHolder(ItemReaderActionTileBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: TileViewHolder, position: Int) {
        val action = actions[position]
        val tile = holder.binding.root
        if (itemWidthPx > 0 && tile.layoutParams.width != itemWidthPx) {
            val params = tile.layoutParams
            params.width = itemWidthPx
            tile.layoutParams = params
        }
        if (action == null) {
            // Empty slot that keeps the swipe pages aligned.
            tile.visibility = View.INVISIBLE
            tile.setOnClickListener(null)
            tile.isClickable = false
            return
        }
        tile.visibility = View.VISIBLE
        val label = tile.context.getString(action.titleRes)
        holder.binding.actionIcon.setImageResource(action.iconRes)
        holder.binding.actionLabel.text = label
        tile.contentDescription = label
        tile.isActivated = emphasizedPositions?.contains(position) ?: (position < emphasizedCount)
        tile.isSelected = action.checked
        tile.isEnabled = action.enabled
        tile.alpha = if (action.enabled) 1f else disabledAlpha(tile)
        tile.setOnClickListener(if (action.enabled) View.OnClickListener { onActionClick(action) } else null)
        tile.isClickable = action.enabled
        tile.isFocusable = action.enabled
    }

    private fun disabledAlpha(tile: ViewGroup): Float =
        ResourcesCompat.getFloat(tile.resources, com.google.android.material.R.dimen.material_emphasis_disabled)
}
