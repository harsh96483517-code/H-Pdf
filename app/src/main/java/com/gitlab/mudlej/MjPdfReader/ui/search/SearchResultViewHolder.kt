// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.search

import android.text.Spannable
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.TextAppearanceSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.widget.TextView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.text.accentInsensitiveRanges
import com.gitlab.mudlej.MjPdfReader.core.text.indexesOf
import com.gitlab.mudlej.MjPdfReader.databinding.SearchResultItemBinding
import com.gitlab.mudlej.MjPdfReader.pdf.SearchResult
import com.google.android.material.color.MaterialColors
import com.google.android.material.listitem.ListItemViewHolder

class SearchResultViewHolder(
    private val binding: SearchResultItemBinding,
    private val searchResultFunctions: SearchResultFunctions,
) : ListItemViewHolder(binding.root) {

    fun bind(row: SearchResultRow, ignoreAccents: Boolean) {
        val searchResult = row.result
        val context = binding.root.context
        binding.resultText.setText(stylizeText(searchResult, row.nestedQuery, ignoreAccents), TextView.BufferType.SPANNABLE)
        binding.resultPageNumber.text = context.getString(R.string.search_result_page_label, searchResult.pageNumber)

        if (searchResult.expanded) {
            binding.resultText.maxLines = Int.MAX_VALUE
            binding.showMoreButton.visibility = View.GONE
            binding.showMoreButton.setOnClickListener(null)
        } else {
            binding.resultText.maxLines = COLLAPSED_MAX_LINES
            binding.showMoreButton.visibility = View.VISIBLE
            binding.showMoreButton.setOnClickListener {
                searchResultFunctions.onShowMoreResultTextClicked(searchResult)
            }
        }

        binding.root.setOnClickListener {
            searchResultFunctions.onSearchResultClicked(searchResult)
        }
    }

    private fun stylizeText(searchResult: SearchResult, nestedQuery: String?, ignoreAccents: Boolean): Spannable {
        val context = binding.root.context
        val spannable = SpannableString(searchResult.text)
        val length = spannable.length

        nestedQuery?.takeIf { it.isNotBlank() && it.length >= MIN_NESTED_QUERY_LENGTH }?.let { query ->
            val ranges = if (ignoreAccents) {
                searchResult.text.accentInsensitiveRanges(query)
            } else {
                searchResult.text.indexesOf(query, ignoreCase = true).map { it until it + query.length }
            }
            for (range in ranges) {
                val start = range.first
                if (start == searchResult.inputStart) continue
                val end = (range.last + 1).coerceAtMost(length)
                if (start !in 0 until end) continue

                spannable.setSpan(UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                spannable.setSpan(
                    TextAppearanceSpan(context, R.style.TextAppearance_App_Search_FilterMatch),
                    start,
                    end,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }

        val inputStart = searchResult.inputStart.coerceIn(0, length)
        val inputEnd = searchResult.inputEnd.coerceIn(inputStart, length)
        if (inputStart < inputEnd) {
            val highlight = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimaryContainer)
            spannable.setSpan(BackgroundColorSpan(highlight), inputStart, inputEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            spannable.setSpan(
                TextAppearanceSpan(context, R.style.TextAppearance_App_Search_Match),
                inputStart,
                inputEnd,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return spannable
    }

    private companion object {
        const val COLLAPSED_MAX_LINES = 4
        const val MIN_NESTED_QUERY_LENGTH = 3
    }
}
