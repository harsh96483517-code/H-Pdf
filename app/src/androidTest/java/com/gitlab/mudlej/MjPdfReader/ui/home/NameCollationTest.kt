// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NameCollationTest {
    private val deviceLocale = Locale.getDefault()

    @Before fun useEnglishOrder() = Locale.setDefault(Locale.ENGLISH)

    @After fun restoreTheDeviceLocale() = Locale.setDefault(deviceLocale)

    private fun sorted(vararg names: String, reversed: Boolean = false): List<String> {
        val items = names.map { HomeItem.fromScan(ScannedPdfEntry("/storage/emulated/0/Books/$it.pdf", 1, 1, null)) }
        return items.sortedWith(HomeSort(HomeSortOrder.NAME, reversed).comparator).map { it.title }
    }

    @Test fun accentedNamesSortBesideTheirBaseLetter() {
        assertEquals(
            listOf("Ärger", "Eagle", "Étude", "Eyre", "Fox", "Zola"),
            sorted("Zola", "Étude", "Eagle", "Fox", "Ärger", "Eyre"),
        )
        assertEquals(
            listOf("Zola", "Fox", "Eyre", "Étude", "Eagle", "Ärger"),
            sorted("Zola", "Étude", "Eagle", "Fox", "Ärger", "Eyre", reversed = true),
        )
    }

    @Test fun turkishPutsTheDotlessIBeforeTheDottedOne() {
        Locale.setDefault(Locale.forLanguageTag("tr"))
        assertEquals(
            listOf("Hasan", "Irmak", "ırmak 2", "Istanbul", "ibis", "İzmir", "Jale"),
            sorted("Jale", "İzmir", "ibis", "Istanbul", "ırmak 2", "Irmak", "Hasan"),
        )
    }

    @Test fun hamzaFormsSortWithAlef() {
        assertEquals(
            listOf("ابراهيم", "أحمد", "آدم", "إسلام", "بدر"),
            sorted("بدر", "إسلام", "أحمد", "ابراهيم", "آدم"),
        )
    }

    @Test fun numbersKeepTheirValueOrderInAnyScript() {
        assertEquals(
            listOf("etude 1", "Étude 2", "Étude 03", "etude 10", "Étude 100"),
            sorted("etude 10", "Étude 2", "etude 1", "Étude 03", "Étude 100"),
        )
        assertEquals(
            listOf("جزء ١", "جزء 2", "جزء ٣", "جزء ١٠"),
            sorted("جزء ١٠", "جزء ٣", "جزء 2", "جزء ١"),
        )
    }

    @Test fun composedAndDecomposedNamesSortTogether() {
        assertEquals(
            listOf("étude 2", "étude 10", "fox"),
            sorted("fox", "étude 10", "étude 2"),
        )
    }

    @Test fun foldersUseTheSameNameOrder() {
        val root = "/storage/emulated/0"
        val paths = listOf("Zola", "Étude", "Eagle", "Part 10", "Part 2", "أحمد", "ابراهيم")
        val index = FolderIndex(
            paths.map { ScannedPdfEntry("$root/$it/a.pdf", 1, 1, null) }, "Internal storage", root,
        )
        assertEquals(
            listOf("Eagle", "Étude", "Part 2", "Part 10", "Zola", "ابراهيم", "أحمد"),
            index.foldersIn(root).map { it.name },
        )
    }
}
