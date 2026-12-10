// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import com.shockwave.pdfium.PdfiumCore

object StructuredTextFormatter {

    private const val SCRIPT_SPAN_SIZE = 0.75f
    private val HEADING_SPAN_SIZES = floatArrayOf(1.35f, 1.2f, 1.1f)

    fun format(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        profile: DocumentTextProfile? = null,
        pageIndex: Int = -1,
        hidePageHeadersAndFooters: Boolean = false,
        objectRegions: PageObjectRegions? = null,
        showImages: Boolean = false,
    ): CharSequence? {
        val page = StructuredTextAnalyzer.analyze(
            metrics,
            joinParagraphs,
            detectHeadings,
            detectCodeBlocks,
            hidePageHeadersAndFooters,
            profile,
            pageIndex,
            objectRegions,
            showImages,
            PdfiumCore::mapPresentationFormMarks,
        ) ?: return null
        return render(page)
    }

    fun formatFigures(
        objectRegions: PageObjectRegions,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        hidePageHeadersAndFooters: Boolean,
    ): CharSequence? {
        val page = StructuredTextAnalyzer.analyzeFigures(objectRegions, profile, pageIndex, hidePageHeadersAndFooters) ?: return null
        return render(page)
    }

    private fun render(page: StructuredPage): CharSequence {
        val builder = SpannableStringBuilder()
        var previousStart = 0
        for ((index, block) in page.blocks.withIndex()) {
            if (builder.isNotEmpty()) {
                builder.append(page.separatorBefore(index))
                if (page.continuesList(index) && page.blockSeparator != StructuredPage.LIST_ITEM_SEPARATOR) {
                    builder.setSpan(TextModeListItemGapSpan(), previousStart, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            val start = builder.length
            previousStart = start
            builder.append(block.text)
            if (block.isListItem) {
                val marker = TextModeTextFormatter.listMarker(block.text).orEmpty()
                builder.setSpan(TextModeListIndentSpan(marker), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (block is StructuredBlock.Figure) {
                builder.setSpan(TextModeFigureSpanMarker.of(block), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }
            if (block is StructuredBlock.Code) {
                builder.setSpan(TypefaceSpan("monospace"), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }

            for (mark in block.marks) {
                val markStart = start + mark.start
                val markEnd = start + mark.end
                when (mark.style) {
                    StructuredMarkStyle.SUPERSCRIPT, StructuredMarkStyle.SUBSCRIPT -> {
                        val positionSpan = if (mark.style == StructuredMarkStyle.SUPERSCRIPT) SuperscriptSpan() else SubscriptSpan()
                        builder.setSpan(positionSpan, markStart, markEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        builder.setSpan(RelativeSizeSpan(SCRIPT_SPAN_SIZE), markStart, markEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    StructuredMarkStyle.BOLD ->
                        builder.setSpan(StyleSpan(Typeface.BOLD), markStart, markEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    StructuredMarkStyle.ITALIC ->
                        builder.setSpan(StyleSpan(Typeface.ITALIC), markStart, markEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }

            if (block is StructuredBlock.Heading) {
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(
                    RelativeSizeSpan(HEADING_SPAN_SIZES[block.level - 1]),
                    start,
                    builder.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        return builder
    }
}
