// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeBreadcrumbBinding

class BreadcrumbAdapter(
    private val onCrumbClicked: (String?) -> Unit,
) : RecyclerView.Adapter<BreadcrumbAdapter.BreadcrumbViewHolder>() {

    private var crumbs: List<Crumb> = emptyList()

    fun submit(newCrumbs: List<Crumb>) {
        crumbs = newCrumbs
        notifyDataSetChanged()
    }

    override fun getItemCount() = if (crumbs.isEmpty()) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BreadcrumbViewHolder {
        val binding = ItemHomeBreadcrumbBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return BreadcrumbViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BreadcrumbViewHolder, position: Int) {
        holder.bind(crumbs)
    }

    inner class BreadcrumbViewHolder(
        private val binding: ItemHomeBreadcrumbBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(crumbs: List<Crumb>) {
            val container = binding.breadcrumbContainer
            val inflater = LayoutInflater.from(container.context)
            container.removeAllViews()
            crumbs.forEachIndexed { index, crumb ->
                if (index > 0) {
                    inflater.inflate(R.layout.item_home_crumb_separator, container, true)
                }
                val current = index == crumbs.lastIndex
                val layout = if (current) R.layout.item_home_crumb_current else R.layout.item_home_crumb
                val label = inflater.inflate(layout, container, false) as TextView
                label.text = crumb.label
                if (!current) {
                    label.setOnClickListener { onCrumbClicked(crumb.path) }
                }
                container.addView(label)
            }
        }
    }
}
