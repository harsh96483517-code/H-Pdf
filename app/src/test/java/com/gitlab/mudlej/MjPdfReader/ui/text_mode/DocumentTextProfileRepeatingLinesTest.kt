// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTextProfileRepeatingLinesTest {

    private fun line(text: String, baseline: Float, size: Float = 10f) =
        StructuredLineSummary(text, baseline, 72f, 72f + text.length * 5f, size)

    private fun bodyLines(pageIndex: Int): List<StructuredLineSummary> = (0 until BODY_LINES).map { row ->
        line("Body words ${letters(pageIndex)} ${letters(row)} continue here", BODY_TOP - row * LINE_GAP)
    }

    private fun letters(value: Int): String = "${'a' + value / 26}${'a' + value % 26}"

    private fun page(pageIndex: Int, header: String?, footer: String?): List<StructuredLineSummary> {
        val lines = ArrayList<StructuredLineSummary>()
        header?.let { lines.add(line(it, HEADER_BASELINE, 9f)) }
        lines.addAll(bodyLines(pageIndex))
        footer?.let { lines.add(line(it, FOOTER_BASELINE, 9f)) }
        return lines
    }

    private fun find(pageCount: Int, pages: Map<Int, List<StructuredLineSummary>>) =
        RepeatingLines.find(pages.map { (index, lines) -> DocumentSampledPage(index, lines) }, pageCount)

    private fun hiddenTexts(repeating: RepeatingLines, pageIndex: Int, lines: List<StructuredLineSummary>): List<String> {
        val hidden = repeating.hiddenLines(pageIndex, lines)
        return lines.indices.filter { hidden[it] }.map { lines[it].text }
    }

    @Test
    fun aRunningHeaderAndPageNumbersAreHiddenOnPagesThatWereNotSampled() {
        val sampled = (0 until 6).associateWith { page(it, "The Annual Report", "Page ${it + 1}") }
        val repeating = find(40, sampled)

        assertEquals(2, repeating.signatures.size)
        assertTrue(repeating.signatures.all { it.pages == RepeatingLinePages.EVERY_PAGE })
        assertEquals(
            listOf(RepeatingNumber.PageNumber(1)),
            repeating.signatures.single { !it.topBand }.numbers,
        )
        assertEquals(
            listOf("The Annual Report", "Page 18"),
            hiddenTexts(repeating, 17, page(17, "The Annual Report", "Page 18")),
        )
        assertEquals(
            listOf("The Annual Report"),
            hiddenTexts(repeating, 17, page(17, "The Annual Report", "Page 30")),
        )
    }

    @Test
    fun alternatingLeftAndRightHeadersAreCaughtOnTheirOwnPages() {
        val sampled = (0 until 8).associateWith { page(it, if (it % 2 == 0) "A Book Title" else "The Chapter Name", null) }
        val repeating = find(100, sampled)

        assertEquals(RepeatingLinePages.EVEN_PAGES, repeating.signatures.single { it.key == "abooktitle" }.pages)
        assertEquals(RepeatingLinePages.ODD_PAGES, repeating.signatures.single { it.key == "thechaptername" }.pages)
        assertEquals(listOf("A Book Title"), hiddenTexts(repeating, 40, page(40, "A Book Title", null)))
        assertEquals(listOf("The Chapter Name"), hiddenTexts(repeating, 41, page(41, "The Chapter Name", null)))
        assertEquals(emptyList<String>(), hiddenTexts(repeating, 41, page(41, "A Book Title", null)))
    }

    @Test
    fun aHeaderOnEverySecondPageOfTheFourDumpedPagesIsCaught() {
        val sampled = mapOf(
            0 to page(0, null, null),
            1 to page(1, "Journal of Examples 2016", null),
            2 to page(2, "Smith and Jones", null),
            3 to page(3, "Journal of Examples 2016", null),
        )
        val repeating = find(12, sampled)

        assertEquals(RepeatingLinePages.ODD_PAGES, repeating.signatures.single().pages)
    }

    @Test
    fun documentsWithFewerThanFourPagesHideNothing() {
        val sampled = (0 until 3).associateWith { page(it, "The Annual Report", "Page ${it + 1}") }

        assertTrue(find(3, sampled).isEmpty)
    }

    @Test
    fun aHeaderOnFewerThanHalfOfTheSampledPagesIsNoSignature() {
        val sampled = (0 until 12).associateWith { page(it, if (it < 3) "Opening Remarks" else null, null) }

        assertTrue(find(200, sampled).isEmpty)
    }

    @Test
    fun theSameTextInTheBodyOrAtAnotherHeightIsKept() {
        val repeating = find(40, (0 until 6).associateWith { page(it, "The Annual Report", null) })

        val inTheBody = bodyLines(20).toMutableList().apply { add(4, line("The Annual Report", BODY_TOP - 4 * LINE_GAP + 1f, 9f)) }
        assertEquals(emptyList<String>(), hiddenTexts(repeating, 20, inTheBody))

        val lower = listOf(line("The Annual Report", HEADER_BASELINE - 20f, 9f)) + bodyLines(20)
        assertEquals(emptyList<String>(), hiddenTexts(repeating, 20, lower))
    }

    @Test
    fun aHeaderWhoseTextAlsoAppearsInThePageBodyIsKept() {
        val repeating = find(40, (0 until 6).associateWith { page(it, "The Annual Report", null) })
        val lines = page(20, "The Annual Report", null).toMutableList()
        lines.add(6, line("The Annual Report", BODY_TOP - 6 * LINE_GAP - 2f))

        assertEquals(emptyList<String>(), hiddenTexts(repeating, 20, lines))
    }

    @Test
    fun hidingStopsAtTheFirstLineFromTheEdgeThatIsNotRepeating() {
        val repeating = find(40, (0 until 6).associateWith { page(it, "The Annual Report", null) })
        val lines = listOf(line("A notice only on this page", HEADER_BASELINE + 14f, 9f)) + page(20, "The Annual Report", null)

        assertEquals(emptyList<String>(), hiddenTexts(repeating, 20, lines))
    }

    @Test
    fun numbersThatChangeWithoutThePageMakeNoSignature() {
        val rounds = listOf(15, 12, 9, 7, 18, 11)
        val sampled = rounds.indices.associateWith { page(it, "Stage with ${rounds[it]} rounds", null) }

        assertTrue(find(10, sampled).isEmpty)
    }

    @Test
    fun aConstantLoneNumberIsNoPageNumberButAYearRangeIsAHeader() {
        val boxes = (0 until 6).associateWith { page(it, "[1]", null) }
        assertTrue(find(10, boxes).isEmpty)

        val years = (0 until 6).associateWith { page(it, "2020 - 2021", null) }
        val repeating = find(10, years)
        assertEquals(
            listOf(RepeatingNumber.Constant("2020"), RepeatingNumber.Constant("2021")),
            repeating.signatures.single().numbers,
        )
    }

    @Test
    fun pageNumbersInArabicIndicDigitsAreFound() {
        fun arabic(value: Int) = value.toString().map { '٠' + (it - '0') }.joinToString("")
        val sampled = (0 until 6).associateWith { page(it, null, "صفحة ${arabic(it + 3)}") }
        val repeating = find(30, sampled)

        assertEquals(listOf(RepeatingNumber.PageNumber(3)), repeating.signatures.single().numbers)
        assertEquals(listOf("صفحة ${arabic(23)}"), hiddenTexts(repeating, 20, page(20, null, "صفحة ${arabic(23)}")))
    }

    @Test
    fun aPageIsNeverHiddenWhole() {
        val repeating = find(40, (0 until 6).associateWith { page(it, "The Annual Report", "Page ${it + 1}") })
        val lines = listOf(line("The Annual Report", HEADER_BASELINE, 9f), line("Page 21", FOOTER_BASELINE, 9f))

        assertFalse(repeating.hiddenLines(20, lines).any { it })
    }

    @Test
    fun keysIgnoreCaseSpacesAndPunctuationAndMergeDigitRuns() {
        assertEquals(RepeatingLines.key("Page 3 of 10"), RepeatingLines.key("PAGE 12 of 10."))
        assertEquals("page#of#", RepeatingLines.key("Page 3 of 10"))
        assertEquals("#", RepeatingLines.key("- 3 -"))
        assertEquals(RepeatingLines.key("صفحة 4 من 10"), RepeatingLines.key("صفحة ٤ من ١٠"))
        assertEquals("", RepeatingLines.key("x"))
        assertEquals("", RepeatingLines.key("* * *"))
    }

    @Test
    fun samplesOfLongDocumentsHoldBothPageParities() {
        for (pageCount in listOf(13, 24, 100, 200, 1000, 4001)) {
            val samples = DocumentTextProfileBuilder.samplePageIndexes(pageCount)
            assertEquals(samples.sorted().distinct(), samples)
            assertEquals(0, samples.first())
            assertEquals(pageCount - 1, samples.last())
            assertTrue("$pageCount pages: $samples", samples.count { it % 2 == 0 } >= 5)
            assertTrue("$pageCount pages: $samples", samples.count { it % 2 == 1 } >= 5)
        }
    }

    @Test
    fun theProfileCarriesThePageCountAndTheSignatures() {
        val metrics = (0 until 5).map { index ->
            index to StructuredPageMetricsBuilder()
                .textLine("Quarterly Bulletin", 72f, 780f, size = 9f)
                .textLine("Opening words ${letters(index)} of this page", 72f, 740f)
                .textLine("Closing words ${letters(index)} of this page", 72f, 400f)
                .build()
        }
        val profile = DocumentTextProfileBuilder.build(metrics, emptyList(), 50) { it }

        assertEquals(50, profile.pageCount)
        assertEquals(listOf("quarterlybulletin"), profile.repeatingLines.signatures.map { it.key })
        assertTrue(DocumentTextProfileBuilder.build(metrics, emptyList()) { it }.repeatingLines.signatures.isNotEmpty())
        assertTrue(DocumentTextProfileBuilder.build(metrics.take(3), emptyList()) { it }.repeatingLines.isEmpty)
    }

    private fun cellLine(text: String, baseline: Float, vararg cells: Pair<Float, Float>, size: Float = 9f) =
        StructuredLineSummary(text, baseline, cells.first().first, cells.last().second, size, cells.map { StructuredLineCell(it.first, it.second) })

    private fun tablePage(pageIndex: Int, vararg top: StructuredLineSummary): List<StructuredLineSummary> {
        val rows = (0 until BODY_LINES).map { row ->
            val tag = "${letters(pageIndex)}${letters(row)}"
            cellLine("Name$tag Rank$tag Company$tag Total$tag", 740f - row * 12f, *COLUMNS.toTypedArray())
        }
        return top.toList() + rows
    }

    private fun prosePage(pageIndex: Int, vararg top: StructuredLineSummary): List<StructuredLineSummary> =
        top.toList() + bodyLines(pageIndex).map { it.copy(cells = listOf(StructuredLineCell(it.minX, it.maxX))) }

    private fun tableRepeating(pages: (Int) -> List<StructuredLineSummary>) = find(40, (0 until 6).associateWith(pages))

    @Test
    fun aRepeatedColumnHeaderOverATableStaysButTheTitleAboveItIsHidden() {
        val title = cellLine("Roster of the Company", 780f, 200f to 380f)
        val header = cellLine("Name Rank Company Total", 760f, *COLUMNS.toTypedArray())
        val repeating = tableRepeating { tablePage(it, title, header) }

        assertEquals(2, repeating.signatures.size)
        assertEquals(listOf("Roster of the Company"), hiddenTexts(repeating, 20, tablePage(20, title, header)))
    }

    @Test
    fun centeredColumnHeadersLineUpByTheirMiddle() {
        val header = cellLine("Name Rank Company Total", 760f, *COLUMNS.map { (start, end) ->
            (start + end) / 2 - 10f to (start + end) / 2 + 10f
        }.toTypedArray())
        val repeating = tableRepeating { tablePage(it, header) }

        assertEquals(emptyList<String>(), hiddenTexts(repeating, 20, tablePage(20, header)))
    }

    @Test
    fun aStackedHeaderCellAboveTheHeaderRowStaysButAMarginLineDoesNot() {
        val brand = cellLine("Example Brand", 782f, 36f to 120f)
        val stacked = cellLine("Company", 771f, COLUMNS[2])
        val header = cellLine("Name Rank of Total", 760f, COLUMNS[0], COLUMNS[1], COLUMNS[3])
        val repeating = tableRepeating { tablePage(it, brand, stacked, header) }

        assertEquals(listOf("Example Brand"), hiddenTexts(repeating, 20, tablePage(20, brand, stacked, header)))
    }

    @Test
    fun aRunningHeadWithThePageNumberOverATableIsStillHidden() {
        fun head(pageIndex: Int) =
            cellLine("${pageIndex + 11} Journal of Tables Vol. 3", 760f, COLUMNS[0], COLUMNS[1], COLUMNS[3])
        val repeating = tableRepeating { tablePage(it, head(it)) }

        assertEquals(listOf("31 Journal of Tables Vol. 3"), hiddenTexts(repeating, 20, tablePage(20, head(20))))
    }

    @Test
    fun aRunningHeadInCellsOverProseOrATwoColumnHeadIsStillHidden() {
        val head = cellLine("Journal of Prose Studies Autumn Issue", 780f, 36f to 150f, 250f to 330f, 450f to 560f)
        val prose = tableRepeating { prosePage(it, head) }
        assertEquals(listOf("Journal of Prose Studies Autumn Issue"), hiddenTexts(prose, 20, prosePage(20, head)))

        val twoCells = cellLine("Annual Report | Summary", 760f, COLUMNS[0], COLUMNS[3])
        val overTable = tableRepeating { tablePage(it, twoCells) }
        assertEquals(listOf("Annual Report | Summary"), hiddenTexts(overTable, 20, tablePage(20, twoCells)))
    }

    private fun pitchedBody(pageIndex: Int?, top: Float = 699f, rows: Int = 20): List<StructuredLineSummary> = (0 until rows).map { row ->
        val tag = pageIndex?.let { " ${letters(it)}" }.orEmpty()
        line("The same paragraph line ${letters(row)}$tag reads on", top - row * 15f, 11f)
    }

    @Test
    fun repeatedBodyLinesAtBodyPitchStayWhilePageNumbersAboveAreHidden() {
        fun page(pageIndex: Int) = listOf(line("Page ${pageIndex + 1}", 729f, 13f)) + pitchedBody(null)
        val repeating = find(20, (0 until 12).associateWith(::page))

        assertTrue(repeating.signatures.size > 1)
        assertEquals(listOf("Page 21"), hiddenTexts(repeating, 20, page(20)))
    }

    @Test
    fun aRunningHeadAtBodyPitchButSmallerIsHidden() {
        fun page(pageIndex: Int) = listOf(line("Journal of Close Heads", 714f, 8f)) + pitchedBody(pageIndex)
        val repeating = find(20, (0 until 6).associateWith(::page))

        assertEquals(listOf("Journal of Close Heads"), hiddenTexts(repeating, 15, page(15)))
    }

    @Test
    fun aBodySizedRunningHeadSetALittleApartIsHidden() {
        fun page(pageIndex: Int) = listOf(line("Journal of Close Heads", 720f, 11f)) + pitchedBody(pageIndex)
        val repeating = find(20, (0 until 6).associateWith(::page))

        assertEquals(listOf("Journal of Close Heads"), hiddenTexts(repeating, 15, page(15)))
    }

    @Test
    fun aBodySizedHeadAtExactlyBodyPitchCountsAsBody() {
        fun page(pageIndex: Int) = listOf(line("Journal of Close Heads", 714f, 11f)) + pitchedBody(pageIndex)
        val repeating = find(20, (0 until 6).associateWith(::page))

        assertTrue(repeating.signatures.isNotEmpty())
        assertEquals(emptyList<String>(), hiddenTexts(repeating, 15, page(15)))
    }

    @Test
    fun aPageNumberFooterAtBodyPitchIsStillHidden() {
        fun page(pageIndex: Int) = pitchedBody(pageIndex) + line("Page ${pageIndex + 1}", 699f - 20 * 15f, 11f)
        val repeating = find(20, (0 until 6).associateWith(::page))

        assertEquals(listOf("Page 16"), hiddenTexts(repeating, 15, page(15)))
    }

    private companion object {
        val COLUMNS = listOf(36f to 90f, 216f to 280f, 324f to 400f, 520f to 560f)

        const val HEADER_BASELINE = 780f
        const val FOOTER_BASELINE = 40f
        const val BODY_TOP = 740f
        const val LINE_GAP = 14f
        const val BODY_LINES = 40
    }
}
