// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.io

fun StringBuilder.appendExportSection(start: String, text: String, end: String) {
    appendLine(start)
    appendLine(text)
    appendLine(end)
}
