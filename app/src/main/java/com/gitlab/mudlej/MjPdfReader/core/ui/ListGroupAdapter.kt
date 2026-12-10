// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.google.android.material.listitem.ListItemViewHolder

abstract class ListGroupAdapter<T : Any, VH : ListItemViewHolder>(
    diffCallback: DiffUtil.ItemCallback<T>,
) : ListAdapter<T, VH>(diffCallback) {

    abstract fun bindRow(holder: VH, item: T)

    open fun groupPlace(position: Int): ListGroupPlace = ListGroupPlace(position, itemCount)

    override fun onBindViewHolder(holder: VH, position: Int) {
        bindRow(holder, getItem(position))
        bindGroupPlace(holder, position)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it === ListGroupPlace.Changed }) {
            bindGroupPlace(holder, position)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onCurrentListChanged(previousList: MutableList<T>, currentList: MutableList<T>) {
        refreshGroupPlaces()
    }

    fun refreshGroupPlaces() {
        notifyItemRangeChanged(0, itemCount, ListGroupPlace.Changed)
    }

    private fun bindGroupPlace(holder: VH, position: Int) {
        val place = groupPlace(position)
        holder.bind(place.position, place.size)
    }
}

data class ListGroupPlace(val position: Int, val size: Int) {
    object Changed

    companion object {
        val SINGLE = ListGroupPlace(0, 1)
    }
}
