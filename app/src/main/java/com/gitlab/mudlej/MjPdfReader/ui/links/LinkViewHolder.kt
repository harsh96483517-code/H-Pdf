// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.links

import com.gitlab.mudlej.MjPdfReader.databinding.LinkItemBinding
import com.gitlab.mudlej.MjPdfReader.pdf.Link
import com.google.android.material.listitem.ListItemViewHolder

class LinkViewHolder(
    private val binding: LinkItemBinding,
    private val linkFunctions: LinkFunctions,
) : ListItemViewHolder(binding.root) {

    fun bind(link: Link) {
        binding.linkUri.text = link.url
        binding.linkPageNumber.text = link.pageNumber.toString()

        binding.linkCard.setOnClickListener {
            linkFunctions.onLinkClicked(link)
        }
        binding.linkPageNumber.setOnClickListener {
            linkFunctions.onPageNumberClicked(link)
        }
        binding.copyButton.setOnClickListener {
            linkFunctions.onCopyLinkClicked(link)
        }
    }
}
