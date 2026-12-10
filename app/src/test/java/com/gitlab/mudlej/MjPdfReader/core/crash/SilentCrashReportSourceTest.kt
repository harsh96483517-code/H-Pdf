// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SilentCrashReportSourceTest {

    @Test
    fun noShippedSourceAsksAcraForASilentReport() {
        val roots = listOf("src/main", "../AndroidPdfViewer", "../PdfiumAndroid").map { File(it) }
        assertTrue(roots.all { it.isDirectory })
        val sources = roots.flatMap { root ->
            root.walkTopDown()
                .onEnter { it.name != "build" && !it.name.startsWith(".") }
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .toList()
        }
        assertTrue(sources.size > 100)
        val offenders = sources.filter { SILENT_CALL.containsMatchIn(it.readText()) }.map { it.path }
        assertEquals(emptyList<String>(), offenders)
    }

    private companion object {
        val SILENT_CALL = Regex("""handleSilentException|sendSilently|isSendSilently\s*=\s*true""")
    }
}
