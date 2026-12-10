// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.privacy

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ScanLifecycle
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.home.Covers
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.rules.TestDirectoryRule
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeTab
import com.gitlab.mudlej.MjPdfReader.ui.home.ScanMode
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class IncognitoRecentsLabelTest {

    private val suite = SuiteRules.standard()
    private val directory = TestDirectoryRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(suite).around(directory)

    private val reader = PrivacyReader()

    private val home = PrivacyHome()
    private val launchedUris = mutableListOf<String>()

    @After
    fun leaveRecents() {
        runCatching { TestEnvironment.uiDevice.pressBack() }
        runCatching { TestEnvironment.uiDevice.pressHome() }
        reader.finishTask()
        launchedUris.forEach { uri -> runCatching { taskFor(uri)?.finishAndRemoveTask() } }
    }

    @Test
    @TestId("PRIV-36")
    fun theRecentsTaskLabelHidesTheIncognitoDocumentsFileName() {
        val distinctive = PrivacyFixtures.copyInto(
            directory.directory(),
            PrivacyFixtures.NORMAL,
            PrivacyFixtures.DISTINCTIVE_NAME,
        )
        Fixtures.scanAndWait(distinctive)
        val distinctiveUri = Uri.fromFile(distinctive).toString()
        val appName = TestEnvironment.targetContext.getString(R.string.mj_app_name)

        ActivityScenario.launch<MainActivity>(
            PrivacyReader.incognitoViewIntent(Uri.fromFile(distinctive))
        ).use {
            reader.awaitReady()
            reader.awaitIdentity()
            reader.awaitIncognitoIcon(visible = true)

            val label = Await.untilValue(
                "the incognito reader task publishes the app name as its task description label",
                Await.LONG_TIMEOUT_MS,
                pollMs = 250L,
                read = { taskLabelFor(distinctiveUri) },
            ) { it == appName }

            assertEquals(
                "MainActivity.updateTitle must publish the app name rather than the document file name as the " +
                    "task label in incognito, the labels read ${taskDescriptionLabels()}",
                appName,
                label,
            )
            assertFalse(
                "no task label may carry the incognito document's file name, the labels read " +
                    taskDescriptionLabels(),
                taskDescriptionLabels().any { it.contains(PrivacyFixtures.DISTINCTIVE_TITLE) },
            )

            TestEnvironment.uiDevice.pressHome()
            TestEnvironment.uiDevice.waitForIdle()
            TestEnvironment.uiDevice.pressRecentApps()
            TestEnvironment.uiDevice.wait(Until.hasObject(By.pkg(LAUNCHER_PACKAGE)), Await.DEFAULT_TIMEOUT_MS)

            assertFalse(
                "the overview card must not render the incognito document's file name, the overview reads " +
                    dumpTexts(),
                dumpTexts().any { it.contains(PrivacyFixtures.DISTINCTIVE_TITLE) },
            )
        }
    }

    @Test
    @TestId("PRIV-43")
    fun leavingAnIncognitoReaderWithBackRemovesItsTaskFromRecents() {
        val normalUri = PrivacyFixtures.uri(PrivacyFixtures.SECOND)
        val incognitoUri = PrivacyFixtures.uri(PrivacyFixtures.NORMAL)
        launchedUris += listOf(normalUri.toString(), incognitoUri.toString())

        PrivacyReader.startFromOutside(ReaderRobot.viewIntent(normalUri))
        reader.awaitReady()
        reader.awaitIdentity()
        assertFalse("the control document must open normally", reader.isIncognitoIconVisible())
        TestEnvironment.uiDevice.pressBack()
        Screens.awaitGone(MainActivity::class.java, Await.LONG_TIMEOUT_MS)
        PrivacyStores.hold("the normal reader's task stays in Recents after Back") {
            taskFor(normalUri.toString()) != null
        }

        PrivacyReader.startFromOutside(
            PrivacyReader.incognitoViewIntent(incognitoUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        )
        reader.awaitReady()
        reader.awaitIdentity()
        reader.awaitIncognitoIcon(visible = true)
        assertNotNull(
            "the incognito reader must run in a task launched with its document",
            taskFor(incognitoUri.toString()),
        )
        TestEnvironment.uiDevice.pressBack()
        Screens.awaitGone(MainActivity::class.java, Await.LONG_TIMEOUT_MS)

        val remaining = Await.untilValue(
            "the incognito reader's task leaves Recents once the reader is left with Back",
            Await.LONG_TIMEOUT_MS,
            read = { taskFor(incognitoUri.toString()) },
        ) { it == null }
        assertNull(
            "Back out of an incognito reader must remove its task, the app still holds " +
                appTasks().map { it.taskInfo.baseIntent.dataString },
            remaining,
        )
        assertNotNull(
            "the normal reader's task must still be in Recents",
            taskFor(normalUri.toString()),
        )
    }

    @Test
    @TestId("PRIV-44")
    @TestDuration(DurationCategory.LONG)
    fun openInIncognitoFromTheOptionsSheetWritesNoCover() {
        val scanned = PrivacyFixtures.copyInto(directory.directory(), PrivacyFixtures.SECOND)
        Fixtures.scanAndWait(scanned)
        val hash = PrivacyFixtures.identityOf(scanned)
        val sheetCover = Covers.fileFor(hash, Covers.bucketFor(OPTIONS_SHEET_COVER_WIDTH_PX)).name
        SettingsSeeder.seedAll(
            mapOf(
                Preferences.scanModeKey to ScanMode.SELECTED_LOCATIONS.name,
                Preferences.scanLocationsKey to setOf(directory.directory().absolutePath),
            )
        )
        home.listByFileName()

        val scanGeneration = ScanLifecycle.generation()
        home.launch()
        ScanLifecycle.awaitCompletedAfter(scanGeneration)
        home.home.selectTab(HomeTab.LIBRARY)
        home.home.library().cell(PrivacyFixtures.SECOND_TITLE).awaitCover(Await.LONG_TIMEOUT_MS)
        val before = Await.untilValue(
            "the library grid caches its cover for the scanned document",
            Await.LONG_TIMEOUT_MS,
            read = { coverNames(hash) },
        ) { it.isNotEmpty() }
        assertFalse(
            "the grid must not already hold the options sheet cover $sheetCover, otherwise this test proves nothing",
            sheetCover in before,
        )

        home.home.library().cell(PrivacyFixtures.SECOND_TITLE).tapOptions()
        Await.untilNoThrow("the record options dialog offers Open in Incognito") {
            onView(withId(R.id.openIncognitoRow)).perform(click())
        }
        reader.awaitReady()
        reader.awaitIncognitoIcon(visible = true)
        reader.awaitIdentity()
        reader.finishTask()

        PrivacyStores.hold("the options sheet leaves no new cover for the incognito document $hash") {
            coverNames(hash) == before
        }
        assertEquals(
            "opening a document in incognito from its options sheet must not cache the sheet's cover",
            before,
            coverNames(hash),
        )
    }

    private fun coverNames(hash: String): Set<String> =
        PrivacyStores.coverFilesFor(hash).map { it.name }.toSet()

    private fun appTasks(): List<ActivityManager.AppTask> =
        TestEnvironment.targetContext.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()

    private fun taskFor(dataString: String): ActivityManager.AppTask? =
        appTasks().firstOrNull { runCatching { it.taskInfo.baseIntent.dataString }.getOrNull() == dataString }

    private fun taskLabelFor(dataString: String): String? =
        taskFor(dataString)?.taskInfo?.taskDescription?.label

    private fun taskDescriptionLabels(): List<String> {
        val manager = TestEnvironment.targetContext.getSystemService(ActivityManager::class.java)
        return manager?.appTasks.orEmpty().mapNotNull { it.taskInfo.taskDescription?.label }
    }

    private fun dumpTexts(): List<String> {
        val dump = File(TestEnvironment.targetContext.cacheDir, HIERARCHY_FILE)
        runCatching { TestEnvironment.uiDevice.dumpWindowHierarchy(dump) }
        val xml = runCatching { dump.readText() }.getOrDefault("")
        runCatching { dump.delete() }
        return TEXT_ATTRIBUTE.findAll(xml).map { it.groupValues[1] }.filter { it.isNotBlank() }.toList()
    }

    private companion object {
        const val HIERARCHY_FILE = "priv-36-hierarchy.xml"
        const val OPTIONS_SHEET_COVER_WIDTH_PX = 256
        val TEXT_ATTRIBUTE = Regex("text=\"([^\"]*)\"")
        val LAUNCHER_PACKAGE: java.util.regex.Pattern = java.util.regex.Pattern.compile(".*launcher.*")
    }
}
