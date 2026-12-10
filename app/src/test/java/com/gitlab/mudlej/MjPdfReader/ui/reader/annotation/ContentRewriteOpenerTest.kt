// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

class ContentRewriteOpenerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val oldBytes = ByteArray(4096) { (it % 251).toByte() }
    private val newBytes = "%PDF-1.7 new".toByteArray()

    @Test
    fun truncateModeIsTriedFirstAndWritesTheNewBytesExactly() {
        val target = destination()
        val modes = mutableListOf<String>()

        rewrite(openForRewrite { mode -> modes += mode; FileOutputStream(target) })

        assertEquals(listOf("wt"), modes)
        assertArrayEquals(newBytes, target.readBytes())
    }

    @Test
    fun aRefusedTruncateModeFallsBackToReadWriteTruncate() {
        val target = destination()
        val modes = mutableListOf<String>()

        rewrite(openForRewrite { mode ->
            modes += mode
            if (mode == "wt") throw FileNotFoundException("wt refused")
            FileOutputStream(target)
        })

        assertEquals(listOf("wt", "rwt"), modes)
        assertArrayEquals(newBytes, target.readBytes())
    }

    @Test
    fun aPlainWriteThatKeepsTheOldBytesIsEmptiedBeforeTheRewrite() {
        val target = destination()
        val modes = mutableListOf<String>()

        rewrite(openForRewrite { mode ->
            modes += mode
            if (mode != "w") throw FileNotFoundException("$mode refused")
            keepingOldBytes(target)
        })

        assertEquals(listOf("wt", "rwt", "w"), modes)
        assertArrayEquals(newBytes, target.readBytes())
    }

    @Test
    fun aTruncateModeThatKeepsTheOldBytesIsStillEmptied() {
        val target = destination()

        rewrite(openForRewrite { keepingOldBytes(target) })

        assertArrayEquals(newBytes, target.readBytes())
    }

    @Test
    fun aDestinationThatCannotBeEmptiedIsClosedAndLeftUntouched() {
        val target = destination()
        var opened: FileOutputStream? = null

        assertThrows(IOException::class.java) {
            openForRewrite { FileOutputStream(RandomAccessFile(target, "r").fd).also { opened = it } }
        }

        assertFalse("the refused stream is closed", opened!!.fd.valid())
        assertArrayEquals(oldBytes, target.readBytes())
    }

    @Test
    fun aRefusedPlainWriteIsReportedInsteadOfSwallowed() {
        val refusal = FileNotFoundException("w refused")

        val thrown = assertThrows(FileNotFoundException::class.java) {
            openForRewrite { mode -> throw if (mode == "w") refusal else FileNotFoundException("$mode refused") }
        }

        assertSame(refusal, thrown)
    }

    @Test
    fun noStreamFromAnyModeOpensNothing() {
        val modes = mutableListOf<String>()

        assertNull(openForRewrite { mode -> modes += mode; null })
        assertEquals(listOf("wt", "rwt", "w"), modes)
    }

    private fun destination(): File = folder.newFile("shared.pdf").apply { writeBytes(oldBytes) }

    private fun keepingOldBytes(target: File): FileOutputStream = FileOutputStream(RandomAccessFile(target, "rw").fd)

    private fun rewrite(stream: FileOutputStream?) {
        stream!!.use { it.write(newBytes) }
    }
}
