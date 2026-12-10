// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.links

import android.view.LayoutInflater
import android.view.ViewGroup
import com.gitlab.mudlej.MjPdfReader.databinding.LinkItemBinding
import com.gitlab.mudlej.MjPdfReader.pdf.Link
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupAdapter

class LinkAdapter(
    private val linkFunctions: LinkFunctions,
) : ListGroupAdapter<Link, LinkViewHolder>(LinkComparator()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LinkViewHolder {
        return LinkViewHolder(
            LinkItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
            linkFunctions,
        )
    }

    override fun bindRow(holder: LinkViewHolder, item: Link) {
        holder.bind(item)
    }
}
