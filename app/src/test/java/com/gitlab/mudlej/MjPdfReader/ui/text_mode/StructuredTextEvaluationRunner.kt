// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import com.shockwave.pdfium.PdfiumCore
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class StructuredTextEvaluationRunner {

    @Test
    fun writeOutlinesForEveryDump() {
        val dumps = StructuredMetricsDump.folderOption(StructuredMetricsDump.DUMPS_PROPERTY)
        val outlines = StructuredMetricsDump.folderOption(StructuredMetricsDump.OUTLINES_PROPERTY)
        assumeTrue(dumps != null && outlines != null)
        checkNotNull(dumps)
        checkNotNull(outlines)
        check(dumps.isDirectory) { "dump folder $dumps does not exist" }
        outlines.mkdirs()
        val detectVectorFigures = System.getProperty(VECTOR_FIGURES_PROPERTY)?.toBooleanStrictOrNull() ?: FigureRegionFinder.DETECT_VECTOR_FIGURES
        var vectorFigures = 0
        var removedLines = 0
        var removedLetters = 0
        val vectorRows = StringBuilder(
            "page\tverdict\tleft\tbottom\tright\ttop\tregionLeft\tregionBottom\tregionRight\tregionTop\tpaths\tshapes\twordLines\tlongLines\ttextCover\tcutLines\tgridLines\tdrawingExtent\n"
        )
        val removedRows = StringBuilder("page\tletters\ttext\n")
        val finderTimes = ArrayList<Triple<Long, String, Int>>()
        var written = 0
        var empty = 0
        var boldMarks = 0
        var italicMarks = 0
        var hiddenLines = 0
        var pagesWithRegions = 0
        var figures = 0
        var pagesWithFigures = 0
        var textChangedByFigures = 0
        var repeatingImageDocuments = 0
        var textlessFigurePages = 0
        val turnRows = StringBuilder("page\tturn\tpageRotation\n")
        val figureRows = StringBuilder("page\ttextless\tleft\tbottom\tright\ttop\tpageRotation\n")
        val profileRows = StringBuilder(
            "file\tbodySize\tmonoDominant\tsampledChars\toutlineEntries\tsampledPages\tpageCount\trepeatingLines\trepeatingImages\n"
        )
        val signatureRows = StringBuilder("file\tband\tpages\tbaseline\tfontSize\tkey\n")
        val hiddenRows = StringBuilder("page\tband\tbaseline\tfontSize\ttext\n")
        for ((stem, pages) in StructuredMetricsDump.pageDumps(dumps).groupBy { it.stem }) {
            val jsonByPage = pages.map { JSONObject(it.file.readText()) }
            val metricsByPage = pages.zip(jsonByPage) { page, json -> page.pageIndex to StructuredMetricsDump.read(json) }
            val regionsByPage = jsonByPage.map(StructuredMetricsDump::readObjectRegions)
            val document = StructuredMetricsDump.readDocument(dumps, stem)
            val outline = document?.outline.orEmpty()
            val pageCount = document?.pageCount?.takeIf { it > 0 } ?: metricsByPage.size
            val profileBuilder = DocumentTextProfileBuilder(PdfiumCore::mapPresentationFormMarks)
            for ((entry, regions) in metricsByPage.zip(regionsByPage)) profileBuilder.addPage(entry.first, entry.second, regions)
            val profile = profileBuilder.build(outline, pageCount)
            if (!profile.repeatingImages.isEmpty) repeatingImageDocuments++
            profileRows.append(stem).append('\t').append(profile.bodySize).append('\t').append(profile.monoDominant)
                .append('\t').append(profile.sampledCharCount).append('\t').append(outline.size)
                .append('\t').append(metricsByPage.size).append('\t').append(pageCount)
                .append('\t').append(profile.repeatingLines.signatures.size)
                .append('\t').append(profile.repeatingImages.rectangles.size).append('\n')
            for (signature in profile.repeatingLines.signatures) {
                signatureRows.append(stem).append('\t').append(band(signature.topBand)).append('\t').append(signature.pages)
                    .append('\t').append(signature.baseline).append('\t').append(signature.fontSize)
                    .append('\t').append(signature.key).append('\n')
            }
            for ((position, pageDump) in pages.withIndex()) {
                val entry = metricsByPage[position]
                val regions = regionsByPage[position]
                if (regions != null) pagesWithRegions++
                val page = StructuredTextAnalyzer.analyze(
                    entry.second, true, true, true, true, profile, entry.first, regions, regions != null,
                    detectVectorFigures, PdfiumCore::mapPresentationFormMarks,
                )
                val pageName = pageDump.file.name.removeSuffix(".json")
                val turn = StructuredTextAnalyzer.pageTurn(entry.second)
                if (StructuredTextAnalyzer.hasTurnedText(entry.second)) {
                    turnRows.append(pageName).append('\t').append(turn?.quarterTurns?.toString() ?: "undecided")
                        .append('\t').append(jsonByPage[position].optInt("pageRotation", 0)).append('\n')
                }
                if (regions != null) {
                    val layoutMetrics = turn?.metrics(entry.second) ?: entry.second
                    val layoutRegions = turn?.regions(regions) ?: regions
                    val layoutImages = turn?.profile(profile)?.repeatingImages ?: profile.repeatingImages
                    val figureLines = StructuredTextAnalyzer.figureTextLines(layoutMetrics, profile.monoDominant, PdfiumCore::mapPresentationFormMarks)
                    val layout = FigureRegionFinder.layout(layoutRegions, figureLines, layoutImages, true)
                    var fastest = Long.MAX_VALUE
                    repeat(TIMING_RUNS) {
                        val start = System.nanoTime()
                        FigureRegionFinder.layout(layoutRegions, figureLines, layoutImages, detectVectorFigures)
                        fastest = minOf(fastest, System.nanoTime() - start)
                    }
                    finderTimes.add(Triple(fastest, pageName, regions.kind.count { it == PageObjectRegions.KIND_PATH }))
                    for (candidate in layout.candidates) {
                        vectorRows.append(pageName).append('\t').append(candidate.verdict)
                        for (value in listOf(candidate.bounds.left, candidate.bounds.bottom, candidate.bounds.right, candidate.bounds.top,
                            candidate.region.left, candidate.region.bottom, candidate.region.right, candidate.region.top)) {
                            vectorRows.append('\t').append(coordinate(value))
                        }
                        vectorRows.append('\t').append(candidate.pathCount).append('\t').append(candidate.shapeCount)
                            .append('\t').append(candidate.wordLines).append('\t').append(candidate.longLines)
                            .append('\t').append(Math.round(candidate.textCover * 1000f) / 1000f).append('\t').append(candidate.cutLines)
                            .append('\t').append(candidate.gridLines)
                            .append('\t').append(Math.round(candidate.drawingExtent * 1000f) / 1000f).append('\n')
                    }
                    if (detectVectorFigures && page != null) {
                        for (index in figureLines.indices) {
                            if (!layout.removedLines[index]) continue
                            removedLines++
                            removedLetters += figureLines[index].letterCount
                            removedRows.append(pageName).append('\t').append(figureLines[index].letterCount).append('\t')
                                .append(figureLines[index].text.replace('\t', ' ')).append('\n')
                        }
                    }
                }
                vectorFigures += page?.blocks?.count { it is StructuredBlock.Figure && it.kind == PageObjectRegions.KIND_PATH } ?: 0
                val pageFigures = page?.blocks?.count { it is StructuredBlock.Figure } ?: 0
                figures += pageFigures
                if (pageFigures > 0) pagesWithFigures++
                if (regions != null) {
                    val textOnly = StructuredTextAnalyzer.analyze(
                        entry.second, true, true, true, true, profile, entry.first, PdfiumCore::mapPresentationFormMarks,
                    )
                    val textless = textOnly == null && page != null && page.blocks.all { it is StructuredBlock.Figure }
                    if (textless) {
                        textlessFigurePages++
                    } else if (textOnly?.let(::outline) != page?.let { outline(StructuredPage(it.blocks.filterNot { block -> block is StructuredBlock.Figure }, it.blockSeparator)) }) {
                        textChangedByFigures++
                    }
                    page?.blocks?.filterIsInstance<StructuredBlock.Figure>()?.forEach { figure ->
                        figureRows.append(pageDump.file.name.removeSuffix(".json")).append('\t').append(textless)
                            .append('\t').append(coordinate(figure.left)).append('\t').append(coordinate(figure.bottom))
                            .append('\t').append(coordinate(figure.right)).append('\t').append(coordinate(figure.top))
                            .append('\t').append(figure.pageRotation).append('\n')
                    }
                }
                val summaries = if (page == null) {
                    emptyList()
                } else {
                    StructuredTextAnalyzer.lineSummaries(entry.second, PdfiumCore::mapPresentationFormMarks)
                }
                val hidden = profile.repeatingLines.hiddenLines(entry.first, summaries)
                for (index in summaries.indices) {
                    if (!hidden[index]) continue
                    val line = summaries[index]
                    val topBand = summaries.maxOf { it.baseline } - line.baseline < line.baseline - summaries.minOf { it.baseline }
                    hiddenRows.append(pageName).append('\t').append(band(topBand)).append('\t').append(line.baseline)
                        .append('\t').append(line.fontSize).append('\t').append(line.text.replace('\t', ' ')).append('\n')
                    hiddenLines++
                }
                if (page == null) empty++
                page?.blocks?.forEach { block ->
                    boldMarks += block.marks.count { it.style == StructuredMarkStyle.BOLD }
                    italicMarks += block.marks.count { it.style == StructuredMarkStyle.ITALIC }
                }
                File(outlines, pageDump.file.name.removeSuffix(".json") + ".txt").writeText(page?.let(::outline).orEmpty())
                written++
            }
        }
        File(outlines, PROFILES_FILE).writeText(profileRows.toString())
        File(outlines, SIGNATURES_FILE).writeText(signatureRows.toString())
        File(outlines, HIDDEN_FILE).writeText(hiddenRows.toString())
        File(outlines, FIGURES_FILE).writeText(figureRows.toString())
        File(outlines, TURNS_FILE).writeText(turnRows.toString())
        File(outlines, VECTORS_FILE).writeText(vectorRows.toString())
        if (detectVectorFigures) File(outlines, REMOVED_FILE).writeText(removedRows.toString())
        println(
            "text mode evaluation: wrote $written outlines into $outlines, $empty without structured text, " +
                "$boldMarks bold marks, $italicMarks italic marks, $hiddenLines hidden header and footer lines"
        )
        println(
            "text mode evaluation: $pagesWithRegions pages with object rectangles, $figures figures on $pagesWithFigures pages, " +
                "$repeatingImageDocuments documents with repeating images, $textChangedByFigures pages whose text changed with figures on, " +
                "$textlessFigurePages pages without text lines that show figures"
        )
        if (finderTimes.isNotEmpty()) {
            val sorted = finderTimes.sortedBy { it.first }
            fun millis(value: Long) = Math.round(value / 10_000.0) / 100.0
            val worst = sorted.last()
            println(
                "text mode evaluation: figure finder per page, fastest of $TIMING_RUNS runs: median ${millis(sorted[sorted.size / 2].first)} ms, " +
                    "95th percentile ${millis(sorted[sorted.size * 95 / 100].first)} ms, worst ${millis(worst.first)} ms on ${worst.second} with ${worst.third} paths"
            )
        }
        if (detectVectorFigures) {
            println(
                "text mode evaluation: vector figures on, $vectorFigures figures with vector parts, " +
                    "$removedLines lines with $removedLetters letters left out of the text"
            )
        }
    }

    private fun band(topBand: Boolean) = if (topBand) "top" else "bottom"

    private fun coordinate(value: Float) = Math.round(value * 10f) / 10f

    private fun outline(page: StructuredPage): String {
        return page.blocks.joinToString("\n\n", postfix = "\n") { block ->
            when (block) {
                is StructuredBlock.Heading -> "#".repeat(block.level) + " " + block.text
                is StructuredBlock.Code -> "```\n" + block.text + "\n```"
                is StructuredBlock.Paragraph -> styledText(block)
                is StructuredBlock.Figure -> "![figure %s %s %s %s%s]".format(
                    coordinate(block.left), coordinate(block.bottom), coordinate(block.right), coordinate(block.top),
                    if (block.kind == PageObjectRegions.KIND_PATH) " vector" else "",
                )
            }
        }
    }

    private fun styledText(block: StructuredBlock): String {
        val text = block.text
        val bold = BooleanArray(text.length)
        val italic = BooleanArray(text.length)
        for (mark in block.marks) {
            val target = when (mark.style) {
                StructuredMarkStyle.BOLD -> bold
                StructuredMarkStyle.ITALIC -> italic
                else -> continue
            }
            for (index in mark.start until mark.end.coerceAtMost(text.length)) target[index] = true
        }
        val builder = StringBuilder(text.length + 8)
        var openBold = false
        var openItalic = false
        for (index in 0..text.length) {
            val wantBold = index < text.length && bold[index]
            val wantItalic = index < text.length && italic[index]
            if (wantBold != openBold || wantItalic != openItalic) {
                if (openItalic) builder.append("*")
                if (openBold) builder.append("**")
                if (wantBold) builder.append("**")
                if (wantItalic) builder.append("*")
                openBold = wantBold
                openItalic = wantItalic
            }
            if (index < text.length) builder.append(text[index])
        }
        return builder.toString()
    }

    private companion object {
        const val PROFILES_FILE = "profiles.tsv"
        const val SIGNATURES_FILE = "signatures.tsv"
        const val HIDDEN_FILE = "hidden.tsv"
        const val VECTORS_FILE = "vectors.tsv"
        const val TIMING_RUNS = 3
        const val REMOVED_FILE = "removed.tsv"
        const val VECTOR_FIGURES_PROPERTY = "textModeEval.vectorFigures"
        const val FIGURES_FILE = "figures.tsv"
        const val TURNS_FILE = "turns.tsv"
    }
}
