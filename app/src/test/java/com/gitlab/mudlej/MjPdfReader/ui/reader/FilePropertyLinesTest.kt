// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class FilePropertyLinesTest {
    private val pages = FileProperty("Pages", "463")
    private val size = FileProperty("Page Size", "A4")
    private val path = FileProperty("File Path", "/storage/emulated/0/Documents/book.pdf")
    private val created = FileProperty("Created", "2026-07-28 01:44")

    @Test fun twoShortNeighboursShareALine() {
        assertEquals(listOf(listOf(pages, size)), filePropertyLines(listOf(pages, size), pairs = true))
    }

    @Test fun aLongValueTakesItsOwnLineAndBreaksThePairing() {
        assertEquals(
            listOf(listOf(pages), listOf(path), listOf(size, created)),
            filePropertyLines(listOf(pages, path, size, created), pairs = true),
        )
    }

    @Test fun anOddShortRowIsLeftAlone() {
        assertEquals(
            listOf(listOf(pages, size), listOf(created)),
            filePropertyLines(listOf(pages, size, created), pairs = true),
        )
    }

    @Test fun pairingOffPutsEveryRowOnItsOwnLine() {
        assertEquals(listOf(listOf(pages), listOf(size)), filePropertyLines(listOf(pages, size), pairs = false))
    }
}
