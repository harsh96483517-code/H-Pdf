// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.text

import com.shockwave.pdfium.PdfiumCore
import java.text.Normalizer

object NormalizedTextMapper {

    fun toRawRange(rawText: String, normalizedStart: Int, normalizedLength: Int): IntRange? {
        return Index(rawText).toRawRange(normalizedStart, normalizedLength)
    }

    class Index(private val rawText: String) {
        private val chunkStarts: IntArray
        private val normalizedEnds: IntArray
        private val chunkCount: Int

        init {
            val starts = IntArray(rawText.length)
            val ends = IntArray(rawText.length)
            var count = 0
            var rawIndex = 0
            var normalizedCount = 0
            while (rawIndex < rawText.length) {
                val chunkEnd = chunkEnd(rawText, rawIndex)
                normalizedCount += normalizedLength(rawText.substring(rawIndex, chunkEnd))
                starts[count] = rawIndex
                ends[count] = normalizedCount
                count++
                rawIndex = chunkEnd
            }
            chunkStarts = starts
            normalizedEnds = ends
            chunkCount = count
        }

        fun toRawRange(normalizedStart: Int, normalizedLength: Int): IntRange? {
            if (chunkCount == 0 || normalizedStart < 0 || normalizedLength <= 0) {
                return null
            }
            val first = firstChunkEndingAfter(normalizedStart, 0)
            if (first == chunkCount) {
                return null
            }
            val last = firstChunkEndingAfter(normalizedStart + normalizedLength - 1, first)
            val rawEnd = if (last + 1 < chunkCount) chunkStarts[last + 1] else rawText.length
            return chunkStarts[first] until rawEnd
        }

        private fun firstChunkEndingAfter(normalizedIndex: Int, from: Int): Int {
            var low = from
            var high = chunkCount
            while (low < high) {
                val middle = (low + high) ushr 1
                if (normalizedEnds[middle] > normalizedIndex) {
                    high = middle
                } else {
                    low = middle + 1
                }
            }
            return low
        }
    }

    private fun chunkEnd(text: String, start: Int): Int {
        if (text[start] == '￾') {
            return when {
                text.startsWith("￾\r\n", start) -> start + 3
                start + 1 < text.length && (text[start + 1] == '\r' || text[start + 1] == '\n') -> start + 2
                else -> start + 1
            }
        }
        if (text.startsWith("\r\n", start)) {
            return start + 2
        }
        var end = start + Character.charCount(text.codePointAt(start))
        while (end < text.length) {
            val codePoint = text.codePointAt(end)
            if (!isCombining(codePoint)) {
                break
            }
            end += Character.charCount(codePoint)
        }
        return end
    }

    private fun isCombining(codePoint: Int): Boolean {
        val type = Character.getType(codePoint)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun normalizedLength(chunk: String): Int {
        return Normalizer.normalize(PdfiumCore.mapPresentationFormMarks(chunk), Normalizer.Form.NFKC)
            .replace("\uFFFE\r\n", "")
            .replace("\uFFFE\n", "")
            .replace("\uFFFE\r", "")
            .replace("\uFFFE", "")
            .replace("\u200B", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .length
    }
}
