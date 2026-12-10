// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.home

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.ScanLifecycle
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.core.Toasts
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.intake.IntakeFixtures
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomeRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeActivity
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class CopyCleanupTest {
    @get:Rule val rules = SuiteRules.standard()
    @get:Rule val homeCleanup = HomeCleanupRule()

    private val home = HomeRobot()
    private val ownedDirectories = mutableListOf<File>()
    private var seeded: SeededCopy? = null

    @After fun removeFixtures() {
        Screens.finishAppTask()
        Fixtures.ensureAllFilesAccess()
        seeded?.let {
            HomeLibrary.deleteRecords(listOf(it.record.hash))
            HomeLibrary.deleteScannedEntries(listOf(it.original.absolutePath, it.copy.absolutePath))
        }
        ownedDirectories.forEach { Fixtures.delete(it) }
        SettingsSeeder.remove(DECLINED_KEY)
    }

    @Test
    @TestId("HOME-80")
    fun removingCopiesRelinksTheRecordAndDeletesTheCopy() {
        val seed = seedCopy("HOME-80")
        launchWithCleanupDialog()

        assertEquals(
            "the cleanup title explains why MJ PDF can remove this copy",
            "Remove copies MJ PDF no longer needs?", HomeDialogs.dialogTitle(),
        )
        assertTrue(
            "the cleanup message identifies the matching document",
            HomeDialogs.confirmationMessage().contains(seed.original.name),
        )
        HomeDialogs.tapPositive()

        HomeLibrary.awaitRecordUri(seed.record.hash, Uri.fromFile(seed.original).toString())
        Await.until("the redundant public copy is removed after the record is repaired") { !seed.copy.exists() }
        assertEquals(
            "repair changes only the identity destination and keeps reading progress and source",
            seed.record.copy(uri = Uri.fromFile(seed.original), fileName = seed.original.nameWithoutExtension),
            HomeLibrary.requireRecord(seed.record.hash),
        )
        assertFalse("Remove copies deletes the duplicate from Documents/MJ PDF", seed.copy.exists())
        assertTrue("the original must remain readable after cleanup", seed.original.canRead())
        Toasts.awaitText("Removed 1 copy")
    }

    @Test
    @TestId("HOME-81")
    fun keepingCopiesRemembersTheChoiceAcrossAHomeRelaunch() {
        val seed = seedCopy("HOME-81")
        launchWithCleanupDialog()
        HomeDialogs.tapNegative()
        Dialogs.awaitDialogTitleGone(R.string.copy_cleanup_title)
        Await.untilValue(
            "Keep copies records the offered hash before Home is relaunched",
            read = { SettingsSeeder.preferences.getStringSet(DECLINED_KEY, emptySet()) },
        ) { it == setOf(seed.record.hash) }
        assertTrue("Keep copies leaves the public copy in place", seed.copy.isFile)
        assertEquals("Keep copies leaves the entire record unchanged", seed.record, HomeLibrary.requireRecord(seed.record.hash))

        Screens.finishAppTask()
        Screens.awaitGone(HomeActivity::class.java)
        val generation = ScanLifecycle.generation()
        home.startFromLauncher()
        home.awaitScanCommitted(ScanLifecycle.awaitCompletedAfter(generation))
        Await.assertThroughout(
            "a settled scan must not offer a previously declined copy again",
            windowMs = Await.SHORT_TIMEOUT_MS,
        ) { !Dialogs.hasDialogTitled(R.string.copy_cleanup_title) }
        assertTrue("the retained copy survives the relaunch", seed.copy.isFile)
        assertEquals("the retained record survives the relaunch unchanged", seed.record, HomeLibrary.requireRecord(seed.record.hash))
        assertEquals(
            "the declined set remains stored after Home is relaunched",
            setOf(seed.record.hash), SettingsSeeder.preferences.getStringSet(DECLINED_KEY, emptySet()),
        )
    }

    @Test
    @TestId("HOME-82")
    fun anOriginalChangedWhileTheOfferIsOpenKeepsTheCopy() {
        val seed = seedCopy("HOME-82")
        launchWithCleanupDialog()
        val copyBytes = seed.copy.readBytes()
        Fixtures.pushBytes(copyBytes + ByteArray(1), seed.original)

        HomeDialogs.tapPositive()

        Toasts.awaitText("Removed 0, kept 1 that could not be removed safely")
        assertTrue("a copy whose original changed after the scan must stay on disk", seed.copy.isFile)
        assertArrayEquals("the kept copy must hold its original bytes", copyBytes, seed.copy.readBytes())
        assertEquals(
            "the record must keep pointing at the copy when the original no longer matches",
            seed.record, HomeLibrary.requireRecord(seed.record.hash),
        )
        assertEquals(
            "the changed original must be left as the other app wrote it",
            copyBytes.size + 1L, seed.original.length(),
        )
    }

    private fun launchWithCleanupDialog() {
        val generation = ScanLifecycle.generation()
        home.startFromLauncher()
        home.awaitScanCommitted(ScanLifecycle.awaitCompletedAfter(generation))
        Dialogs.awaitDialogTitled(R.string.copy_cleanup_title)
    }

    private fun seedCopy(testId: String): SeededCopy {
        HomeBaselines.grantAccess()
        HomeLibrary.clearRecords()
        SettingsSeeder.seed(Preferences.historyEnabledKey, true)
        SettingsSeeder.remove(DECLINED_KEY)
        val originalDirectory = File(Fixtures.seededRoot, testId)
        val copyDirectory = File(Fixtures.externalRoot, "Documents/MJ PDF/$testId")
        ownedDirectories += listOf(originalDirectory, copyDirectory)
        val library = HomeBaselines.scopedLibrary(
            originalDirectory,
            BookSeed(IntakeFixtures.NORMAL, record = false, pages = IntakeFixtures.NORMAL_PAGES),
        )
        val original = library.books.single().file
        val copy = Fixtures.pushBytes(original.readBytes(), File(copyDirectory, original.name))
        Fixtures.scanAndWait(original, copy)
        assertEquals("the cleanup fixture must be byte identical to its original", library.hashes.single(), HomeLibrary.identityOf(copy))
        val record = PdfRecord(
            hash = library.hashes.single(),
            pageNumber = 4,
            uri = Uri.fromFile(copy),
            length = IntakeFixtures.NORMAL_PAGES,
            fileName = copy.nameWithoutExtension,
            password = null,
            lastOpened = daysAgo(0),
            reading = ReadingStatus.READING,
            favorite = true,
            sourceUri = "content://shared/normal.pdf",
        )
        return SeededCopy(original, copy, record).also {
            seeded = it
            AppDatabase.getInstance(TestEnvironment.targetContext).pdfRecordDao().insert(record)
        }
    }

    private data class SeededCopy(val original: File, val copy: File, val record: PdfRecord)

    private companion object {
        const val DECLINED_KEY = "copyCleanupDeclinedHashes"
    }
}
