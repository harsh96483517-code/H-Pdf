// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.io

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyLocationTest {
    private val publicDirectory = "/storage/emulated/0/Documents/MJ PDF"
    private val privateDirectory = "/data/user/0/mjpdf/files/imported"

    @Test fun aNestedFileIsInsideTheCopyDirectory() {
        assertTrue(
            "a nested copy remains inside after both paths are normalized",
            isUnderCopyDirectory("$publicDirectory/nested/../nested/book.pdf", listOf("$publicDirectory/./")),
        )
    }

    @Test fun theCopyDirectoryItselfIsInside() {
        assertTrue(
            "the directory itself belongs to the copy location",
            isUnderCopyDirectory(publicDirectory, listOf("$publicDirectory/")),
        )
    }

    @Test fun aSiblingWithTheSamePrefixIsOutside() {
        assertFalse(
            "a shared name prefix is not a directory boundary",
            isUnderCopyDirectory("$publicDirectory 2/book.pdf", listOf(publicDirectory)),
        )
    }

    @Test fun relativeSegmentsCannotEscapeTheCopyDirectory() {
        assertFalse(
            "normalization must reject a path that escapes through its parent",
            isUnderCopyDirectory("$publicDirectory/../book.pdf", listOf(publicDirectory)),
        )
    }

    @Test fun anUnrelatedPathIsOutside() {
        assertFalse(
            "a download is not an MJ PDF copy",
            isUnderCopyDirectory("/storage/emulated/0/Download/book.pdf", listOf(publicDirectory)),
        )
    }

    @Test fun eitherCopyDirectoryCanMatch() {
        val directories = listOf(publicDirectory, privateDirectory)
        assertTrue("the public directory is recognized", isUnderCopyDirectory("$publicDirectory/book.pdf", directories))
        assertTrue("the private directory is recognized", isUnderCopyDirectory("$privateDirectory/book.pdf", directories))
    }
}
