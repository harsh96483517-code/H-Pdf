// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.translation

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationAppsTest {

    private val google = "com.google.android.apps.translate/.TranslateActivity"
    private val deepl = "com.deepl.mobiletranslator/.ProcessTextActivity"

    @Test fun noInstalledAppMeansThereIsNothingToLaunch() {
        assertEquals(TranslationAppChoice.NoApp, TranslationApps.choose("", emptyList()))
        assertEquals(TranslationAppChoice.NoApp, TranslationApps.choose(google, emptyList()))
    }

    @Test fun theStoredAppLaunchesWithoutAskingWhenItIsInstalled() {
        assertEquals(TranslationAppChoice.Launch(deepl), TranslationApps.choose(deepl, listOf(google, deepl)))
    }

    @Test fun severalAppsAndNoStoredAppAsks() {
        assertEquals(TranslationAppChoice.Ask, TranslationApps.choose("", listOf(google, deepl)))
    }

    @Test fun aStoredAppThatWasUninstalledAsksAgain() {
        val removed = "org.example.gone/.Translate"
        assertEquals(TranslationAppChoice.Ask, TranslationApps.choose(removed, listOf(google, deepl)))
    }

    @Test fun aSingleInstalledAppLaunchesEvenWhenAnotherAppIsStored() {
        val removed = "org.example.gone/.Translate"
        assertEquals(TranslationAppChoice.Launch(google), TranslationApps.choose(removed, listOf(google)))
        assertEquals(TranslationAppChoice.Launch(google), TranslationApps.choose("", listOf(google)))
    }

    @Test fun appsAreNamedByTheirAppLabelAndSortedByName() {
        val apps = TranslationApps.label(
            listOf(
                handler(google, "com.google.android.apps.translate", "Google Translate", "Translate"),
                handler(deepl, "com.deepl.mobiletranslator", "DeepL", "Translate"),
            ),
            collator(),
        )
        assertEquals(listOf("DeepL", "Google Translate"), apps.map { it.label })
        assertEquals(listOf(deepl, google), apps.map { it.component })
    }

    @Test fun anAppWithSeveralHandlersAddsTheActivityLabel() {
        val apps = TranslationApps.label(
            listOf(
                handler("org.example.tools/.Translate", "org.example.tools", "Tools", "Translate"),
                handler("org.example.tools/.Define", "org.example.tools", "Tools", "Define"),
                handler(google, "com.google.android.apps.translate", "Google Translate", "Translate"),
            ),
            collator(),
        )
        assertEquals(listOf("Google Translate", "Tools (Define)", "Tools (Translate)"), apps.map { it.label })
    }

    @Test fun theChosenAppIsFoundByComponentAndAMissingOneIsNull() {
        val apps = listOf(TranslationApp(google, "Google Translate"), TranslationApp(deepl, "DeepL"))
        assertEquals("DeepL", TranslationApps.chosen(deepl, apps)?.label)
        assertNull(TranslationApps.chosen("", apps))
        assertNull(TranslationApps.chosen("org.example.gone/.Translate", apps))
    }

    private fun handler(component: String, packageName: String, appLabel: String, activityLabel: String) =
        TranslationApps.Handler(component, packageName, appLabel, activityLabel)

    private fun collator(): Collator = Collator.getInstance(Locale.ENGLISH)
}
