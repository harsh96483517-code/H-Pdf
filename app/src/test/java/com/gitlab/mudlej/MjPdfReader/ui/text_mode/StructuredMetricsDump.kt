// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.json.JSONObject
import java.io.File

object StructuredMetricsDump {

    const val DUMPS_PROPERTY = "textModeEval.dumps"
    const val OUTLINES_PROPERTY = "textModeEval.outlines"
    private const val DUMP_VALUES_PER_CHAR = 11
    const val OBJECT_REGIONS_KEY = "objectRegions"
    private val CROP_BOX_KEYS = listOf("cropBox", "pageBox")
    private const val DOCUMENT_SUFFIX = "__document.json"
    private val PAGE_DUMP = Regex("^(.*)__p(\\d+)\\.json$")

    class PageDump(val file: File, val stem: String, val pageIndex: Int)

    class DocumentDump(val pageCount: Int, val outline: List<DocumentOutlineEntry>)

    fun folderOption(property: String): File? {
        val value = System.getProperty(property)?.takeIf { it.isNotBlank() } ?: return null
        return File(value)
    }

    fun dumpFiles(folder: File): List<File> = pageDumps(folder).map { it.file }

    fun pageDumps(folder: File): List<PageDump> {
        return folder.listFiles { file -> file.isFile && PAGE_DUMP.matches(file.name) }
            ?.sortedBy { it.name }
            ?.map { file ->
                val match = checkNotNull(PAGE_DUMP.matchEntire(file.name))
                PageDump(file, match.groupValues[1], match.groupValues[2].toInt())
            }
            .orEmpty()
    }

    fun readDocument(folder: File, stem: String): DocumentDump? {
        val file = File(folder, stem + DOCUMENT_SUFFIX)
        if (!file.isFile) return null
        val json = JSONObject(file.readText())
        val outline = ArrayList<DocumentOutlineEntry>()
        val entries = json.optJSONArray("outline")
        if (entries != null) {
            for (index in 0 until entries.length()) {
                val entry = entries.getJSONObject(index)
                outline.add(DocumentOutlineEntry(entry.optString("title"), entry.optInt("depth"), entry.optInt("pageIndex", -1)))
            }
        }
        return DocumentDump(json.optInt("pageCount"), outline)
    }

    fun readObjectRegions(file: File): PageObjectRegions? = readObjectRegions(JSONObject(file.readText()))

    fun readObjectRegions(json: JSONObject): PageObjectRegions? {
        val values = json.optJSONArray(OBJECT_REGIONS_KEY) ?: return null
        val raw = DoubleArray(values.length()) { values.optDouble(it, Double.NaN) }
        val rotation = json.optInt("pageRotation", 0)
        val truncated = json.optBoolean("objectRegionsTruncated", false)
        val crop = CROP_BOX_KEYS.firstNotNullOfOrNull { key -> json.optJSONArray(key)?.takeIf { it.length() == 4 } }
        if (crop == null) {
            val rotatedWidth = json.optDouble("pageWidth", 0.0).toFloat()
            val rotatedHeight = json.optDouble("pageHeight", 0.0).toFloat()
            val quarterTurn = rotation % 2 == 1
            val width = if (quarterTurn) rotatedHeight else rotatedWidth
            val height = if (quarterTurn) rotatedWidth else rotatedHeight
            return PageObjectRegions.fromRaw(raw, width, height, pageRotation = rotation, truncated = truncated)
        }
        val left = crop.getDouble(0).toFloat()
        val bottom = crop.getDouble(1).toFloat()
        val right = crop.getDouble(2).toFloat()
        val top = crop.getDouble(3).toFloat()
        return PageObjectRegions.fromRaw(raw, right - left, top - bottom, left, bottom, right, top, rotation, truncated)
    }

    fun read(file: File): PageCharMetrics = read(JSONObject(file.readText()))

    fun read(json: JSONObject): PageCharMetrics {
        val values = json.getJSONArray("values")
        val names = json.optJSONArray("fontNames")
        val fontNames = Array(names?.length() ?: 0) { names!!.getString(it) }
        val stride = json.optInt("valuesPerChar", DUMP_VALUES_PER_CHAR)
        val tagLevels = json.optJSONArray("headingTagLevels")
        val count = values.length() / stride
        val left = FloatArray(count)
        val bottom = FloatArray(count)
        val right = FloatArray(count)
        val top = FloatArray(count)
        val fontSize = FloatArray(count)
        val fontWeight = IntArray(count)
        val codePoint = IntArray(count)
        val angleRadians = FloatArray(count)
        val fontFlags = IntArray(count)
        val effectiveFontSize = FloatArray(count)
        val fontNameIndex = IntArray(count)
        val headingTagLevel = IntArray(count)
        for (i in 0 until count) {
            val base = i * stride
            left[i] = values.getDouble(base).toFloat()
            bottom[i] = values.getDouble(base + 1).toFloat()
            right[i] = values.getDouble(base + 2).toFloat()
            top[i] = values.getDouble(base + 3).toFloat()
            fontSize[i] = values.getDouble(base + 4).toFloat()
            fontWeight[i] = values.getDouble(base + 5).toInt()
            codePoint[i] = values.getDouble(base + 6).toInt()
            angleRadians[i] = values.getDouble(base + 7).toFloat()
            fontFlags[i] = values.getDouble(base + 8).toInt()
            val effective = values.getDouble(base + 9).toFloat()
            effectiveFontSize[i] = if (effective.isFinite() && effective > 0f) effective else 0f
            val nameIndex = values.getDouble(base + 10).toInt()
            fontNameIndex[i] = if (nameIndex in fontNames.indices) nameIndex else PageCharMetrics.NO_FONT_NAME
            val tagLevel = when {
                stride >= PageCharMetrics.VALUES_PER_CHAR -> values.getDouble(base + 11).toInt()
                tagLevels != null && i < tagLevels.length() -> tagLevels.getInt(i)
                else -> 0
            }
            headingTagLevel[i] = if (tagLevel in 1..PageCharMetrics.MAX_HEADING_TAG_LEVEL) tagLevel else 0
        }
        return PageCharMetrics(
            count, left, bottom, right, top, fontSize, fontWeight, codePoint, angleRadians, fontFlags,
            effectiveFontSize, fontNameIndex, fontNames, headingTagLevel,
        )
    }
}
