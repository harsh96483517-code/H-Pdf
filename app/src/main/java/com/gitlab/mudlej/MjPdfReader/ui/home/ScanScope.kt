// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.io.File

object ScanScope {

    fun normalize(paths: Set<String>): List<String> {
        val cleaned = paths
            .map { if (it == File.separator) it else it.trimEnd(File.separatorChar) }
            .filter { it.isNotBlank() }
            .sortedBy { it.length }
        val kept = mutableListOf<String>()
        for (path in cleaned) {
            if (!contains(kept, path)) {
                kept.add(path)
            }
        }
        return kept
    }

    fun displayRoots(mode: ScanMode, locations: Set<String>): List<String>? {
        return when (mode) {
            ScanMode.WHOLE_DEVICE -> null
            ScanMode.SELECTED_LOCATIONS -> normalize(locations)
        }
    }

    fun contains(roots: List<String>?, path: String): Boolean = matcher(roots)(path)

    fun matcher(roots: List<String>?): (String) -> Boolean {
        if (roots == null) return { true }
        val prefixes = roots.map { it.trimEnd(File.separatorChar) + File.separatorChar }
        return { path -> roots.indices.any { path == roots[it] || path.startsWith(prefixes[it]) } }
    }

    fun newRoots(previous: List<String>?, current: List<String>?): List<String>? {
        if (current == null) return if (previous == null) emptyList() else null
        if (previous == null) return normalize(current.toSet())
        val retained = normalize(previous.toSet())
        return normalize(current.toSet()).filterNot { contains(retained, it) }
    }
}
