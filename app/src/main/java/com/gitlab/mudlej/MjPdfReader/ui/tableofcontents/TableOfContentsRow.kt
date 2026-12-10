// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.tableofcontents

import com.gitlab.mudlej.MjPdfReader.pdf.TableOfContentsEntry
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupPlace

data class TableOfContentsRow(
    val entry: TableOfContentsEntry,
    val expandable: Boolean,
    val expanded: Boolean,
    val query: String? = null,
)

internal fun matchRange(text: String?, query: String?): IntRange? {
    val wanted = query?.trim().orEmpty()
    if (text.isNullOrEmpty() || wanted.isEmpty()) return null
    val start = text.indexOf(wanted, ignoreCase = true)
    return if (start < 0) null else start until start + wanted.length
}

enum class TableOfContentsPlace { CURRENT, ANCESTOR, ELSEWHERE }

internal fun tableOfContentsPlace(row: TableOfContentsRow, currentPath: String?): TableOfContentsPlace {
    val path = row.entry.path
    return when {
        currentPath == null -> TableOfContentsPlace.ELSEWHERE
        currentPath == path -> TableOfContentsPlace.CURRENT
        !currentPath.startsWith("$path.") -> TableOfContentsPlace.ELSEWHERE
        row.expanded -> TableOfContentsPlace.ANCESTOR
        else -> TableOfContentsPlace.CURRENT
    }
}

internal class TableOfContentsSections(private val rows: List<TableOfContentsRow>) {

    fun starts(position: Int): Boolean {
        if (position == 0) return true
        val row = rows.getOrNull(position) ?: return false
        return row.entry.level == 0 && (row.expanded || rows[position - 1].entry.level > 0)
    }

    fun ends(position: Int): Boolean = position >= rows.lastIndex || starts(position + 1)

    private val places: List<ListGroupPlace> by lazy {
        val result = ArrayList<ListGroupPlace>(rows.size)
        var start = 0
        for (position in rows.indices) {
            if (ends(position)) {
                val size = position - start + 1
                for (member in start..position) result.add(ListGroupPlace(member - start, size))
                start = position + 1
            }
        }
        result
    }

    fun place(position: Int): ListGroupPlace = places.getOrElse(position) { ListGroupPlace.SINGLE }
}
