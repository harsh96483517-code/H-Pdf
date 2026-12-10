// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.settings

import android.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.ColorTheme
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class ColorThemeSettingsTest : SettingsTestCase() {

    @Test
    @TestId("SET-95")
    fun theColorThemeDialogOffersDynamicFirstAndSelectedByDefault() {
        val dynamicAvailable = DynamicColors.isDynamicColorAvailable()
        val defaultTheme = if (dynamicAvailable) ColorTheme.DYNAMIC else ColorTheme.MJ_PDF
        val defaultLabel = if (dynamicAvailable) R.string.color_theme_dynamic else R.string.color_theme_mj_pdf
        launchSettingsOn(SettingsPage.APPEARANCE).use {
            SettingsScreen.awaitRowSummaryIs(colorThemeTitle, SettingsStrings.of(defaultLabel))
            SettingsScreen.openColorThemeDialog(colorThemeTitle)

            val expected = buildList {
                if (dynamicAvailable) add(ColorTheme.DYNAMIC.name)
                add(ColorTheme.MJ_PDF.name)
                addAll(ColorTheme.entries.filter { it != ColorTheme.DYNAMIC && it != ColorTheme.MJ_PDF }.map { it.name })
            }
            val offered = SettingsScreen.colorThemeTiles()
            assertEquals("the themes in order", expected, offered)
            assertEquals("the first theme", defaultTheme.name, offered.first())
            assertEquals("twelve presets are offered", 12, offered.count { it != ColorTheme.MJ_PDF.name && it != ColorTheme.DYNAMIC.name })
            assertEquals(
                "the selected theme on a clean install",
                listOf(defaultTheme.name),
                SettingsScreen.selectedColorThemeTiles(),
            )
            SettingsPrefs.assertUnset(Preferences.colorThemeKey)
            assertEquals("the primary colour of the default theme", defaultPrimary(dynamicAvailable), primaryOfScreen())
        }
    }

    @Test
    @TestId("SET-96")
    fun pickingAColorThemeStoresItRecolorsTheScreenAndKeepsTheDialogOpen() {
        launchSettingsOn(SettingsPage.APPEARANCE).use {
            SettingsScreen.openColorThemeDialog(colorThemeTitle)

            SettingsScreen.tapColorThemeTile(ColorTheme.FOREST.name)
            SettingsPrefs.awaitString(Preferences.colorThemeKey, ColorTheme.FOREST.name)
            awaitPrimary("the Forest theme", R.color.palette_forest_primary)
            awaitSelected(ColorTheme.FOREST)

            SettingsScreen.tapColorThemeTile(ColorTheme.GRAPHITE.name)
            SettingsPrefs.awaitString(Preferences.colorThemeKey, ColorTheme.GRAPHITE.name)
            awaitPrimary("the Graphite theme", R.color.palette_graphite_primary)
            awaitSelected(ColorTheme.GRAPHITE)

            SettingsScreen.closeColorThemeDialog()
            SettingsScreen.awaitRowSummaryIs(colorThemeTitle, SettingsStrings.of(R.string.color_theme_graphite))

            SettingsScreen.openColorThemeDialog(colorThemeTitle)
            SettingsScreen.tapColorThemeTile(ColorTheme.MJ_PDF.name)
            SettingsPrefs.awaitString(Preferences.colorThemeKey, ColorTheme.MJ_PDF.name)
            awaitPrimary("the MJ PDF theme", R.color.md_theme_primary)
        }
    }

    @Test
    @TestId("SET-97")
    fun aStoredColorThemeIsAppliedWhenAScreenOpens() {
        SettingsSeeder.seed(Preferences.colorThemeKey, ColorTheme.OCEAN.name)

        launchSettingsOn(SettingsPage.APPEARANCE).use {
            SettingsScreen.awaitRowSummaryIs(colorThemeTitle, SettingsStrings.of(R.string.color_theme_ocean))
            assertEquals("the primary colour of the stored Ocean theme", color(R.color.palette_ocean_primary), primaryOfScreen())
            SettingsScreen.openColorThemeDialog(colorThemeTitle)
            assertEquals(
                "the selected theme for the stored value",
                listOf(ColorTheme.OCEAN.name),
                SettingsScreen.selectedColorThemeTiles(),
            )
        }
    }

    private fun awaitSelected(theme: ColorTheme) {
        Await.untilValue(
            "the Color Theme dialog is open again with ${theme.name} selected",
            read = { runCatching { SettingsScreen.selectedColorThemeTiles() }.getOrNull() },
        ) { it == listOf(theme.name) }
    }

    private fun awaitPrimary(theme: String, colorRes: Int) {
        Await.untilValue(
            "the settings screen is drawn with the primary colour of $theme",
            read = { runCatching { primaryOfScreen() }.getOrNull() },
        ) { it == color(colorRes) }
    }

    private fun defaultPrimary(dynamicAvailable: Boolean): Int {
        if (!dynamicAvailable) {
            return color(R.color.md_theme_primary)
        }
        return TestEnvironment.onMainThread {
            val dynamic = DynamicColors.wrapContextIfAvailable(ContextThemeWrapper(SettingsScreen.activity(), R.style.Theme_App))
            MaterialColors.getColor(dynamic, androidx.appcompat.R.attr.colorPrimary, 0)
        }
    }

    private fun primaryOfScreen(): Int = SettingsScreen.themeColorOfActivity(androidx.appcompat.R.attr.colorPrimary)

    private fun color(colorRes: Int): Int = TestEnvironment.onMainThread {
        ContextCompat.getColor(SettingsScreen.activity(), colorRes)
    }

    private val colorThemeTitle: String get() = SettingsStrings.of(R.string.color_theme_title)
}
