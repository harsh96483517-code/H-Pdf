// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

object TextSpans {

    const val LEVEL_ONE_SIZE = 1.35f
    const val LEVEL_TWO_SIZE = 1.2f
    const val LEVEL_THREE_SIZE = 1.1f
    const val MONOSPACE_FAMILY = "monospace"
    const val BLOCK_SEPARATOR = "\n\n"

    data class StyledRange(val style: Int, val start: Int, val end: Int)

    fun spanned(page: CharSequence): Spanned =
        page as? Spanned ?: throw AssertionError(
            "The page text is not a Spanned, so it carries no spans, it reads: " +
                CapturedReflow.literal(page.toString().take(PREVIEW))
        )

    fun rangeOf(page: CharSequence, needle: String): IntRange {
        val plain = page.toString()
        val start = plain.indexOf(needle)
        if (start < 0) {
            throw AssertionError(
                "the page carries no ${CapturedReflow.literal(needle)}, it reads: " +
                    CapturedReflow.literal(plain.take(PREVIEW))
            )
        }
        assertEquals(
            "${CapturedReflow.literal(needle)} must appear exactly once, the page reads: " + CapturedReflow.literal(plain),
            -1,
            plain.indexOf(needle, start + 1),
        )
        return start until start + needle.length
    }

    fun <T> covering(spanned: Spanned, range: IntRange, type: Class<T>): List<T> =
        spanned.getSpans(range.first, range.last + 1, type)
            .filter { spanned.getSpanStart(it) <= range.first && spanned.getSpanEnd(it) >= range.last + 1 }

    fun describe(spanned: Spanned, range: IntRange): String =
        spanned.getSpans(range.first, range.last + 1, Any::class.java).joinToString { span ->
            val detail = when (span) {
                is StyleSpan -> "style ${span.style}"
                is RelativeSizeSpan -> "size ${span.sizeChange}"
                is TypefaceSpan -> "family ${span.family}"
                else -> ""
            }
            "${span::class.java.simpleName}($detail)@${spanned.getSpanStart(span)}..${spanned.getSpanEnd(span)}"
        }

    fun assertOwnBlock(page: CharSequence, needle: String) {
        val plain = page.toString()
        val range = rangeOf(page, needle)
        val before = plain.substring(0, range.first)
        val after = plain.substring(range.last + 1)
        assertTrue(
            "${CapturedReflow.literal(needle)} must start its own block, the text before it ends with " +
                CapturedReflow.literal(before.takeLast(PREVIEW)),
            before.isEmpty() || before.endsWith(BLOCK_SEPARATOR),
        )
        assertTrue(
            "${CapturedReflow.literal(needle)} must end its own block, the text after it starts with " +
                CapturedReflow.literal(after.take(PREVIEW)),
            after.isEmpty() || after.startsWith(BLOCK_SEPARATOR),
        )
    }

    fun assertHeading(page: CharSequence, heading: String, expectedSize: Float) {
        val spanned = spanned(page)
        val range = rangeOf(page, heading)
        assertOwnBlock(page, heading)
        assertTrue(
            "${CapturedReflow.literal(heading)} must carry a bold StyleSpan over its whole range, it carries " +
                describe(spanned, range),
            covering(spanned, range, StyleSpan::class.java).any { it.style == Typeface.BOLD },
        )
        val sizes = covering(spanned, range, RelativeSizeSpan::class.java).map { it.sizeChange }
        assertTrue(
            "${CapturedReflow.literal(heading)} must carry the heading RelativeSizeSpan $expectedSize over its " +
                "whole range, it carries ${describe(spanned, range)}",
            sizes.contains(expectedSize),
        )
    }

    fun assertNotHeading(page: CharSequence, fragment: String) {
        val spanned = spanned(page)
        val range = rangeOf(page, fragment)
        assertTrue(
            "${CapturedReflow.literal(fragment)} is body text and must carry no RelativeSizeSpan, it carries " +
                describe(spanned, range),
            spanned.getSpans(range.first, range.last + 1, RelativeSizeSpan::class.java).isEmpty(),
        )
    }

    fun styledRanges(page: CharSequence): Set<StyledRange> {
        val spanned = spanned(page)
        return spanned.getSpans(0, spanned.length, StyleSpan::class.java)
            .map { StyledRange(it.style, spanned.getSpanStart(it), spanned.getSpanEnd(it)) }
            .toSet()
    }

    fun monospaceRanges(page: CharSequence): List<IntRange> {
        val spanned = spanned(page)
        return spanned.getSpans(0, spanned.length, TypefaceSpan::class.java)
            .filter { it.family == MONOSPACE_FAMILY }
            .map { spanned.getSpanStart(it) until spanned.getSpanEnd(it) }
    }

    private const val PREVIEW = 160
}
