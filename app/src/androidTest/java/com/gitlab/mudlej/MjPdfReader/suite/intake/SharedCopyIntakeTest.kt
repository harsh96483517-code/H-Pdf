// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.intake

import com.gitlab.mudlej.MjPdfReader.suite.core.FixtureResource
import com.gitlab.mudlej.MjPdfReader.suite.core.RequiresFixture
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.robot.DocumentPickerRobot
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.text.format.Formatter
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.filters.SdkSuppress
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentity
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.core.Toasts
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.suite.state.DocumentLoadState
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class SharedCopyIntakeTest {

    private val suite = SuiteRules.standard()
    private val downloads = DownloadsGuardRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(suite).around(downloads)

    private val reader = ReaderRobot()
    private val picker = DocumentPickerRobot()
    private var sharedSizeBytes = 0L

    @After
    fun clearStagedShares() {
        StubSharer.clear()
        Fixtures.stopSimulatingAccess()
    }

    @Test
    @TestId("INTAKE-37")
    @TestDuration(DurationCategory.NORMAL)
    fun aRevokedContentGrantEntersRecoveryInsteadOfFailingBlankly() {
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val fixture = IntakeFixtures.seeded(IntakeFixtures.NORMAL)
        val context = TestEnvironment.targetContext
        val resolver = context.contentResolver
        lateinit var shared: Uri

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            picker.awaitShown()
            picker.pickFromDownloads(fixture.name)
            val loaded = reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            shared = Uri.parse(checkNotNull(loaded.documentUri))
            assertEquals("the system picker supplies a content URI", "content", shared.scheme)
            val provider = checkNotNull(
                context.packageManager.resolveContentProvider(checkNotNull(shared.authority), 0)
            )
            assertTrue(
                "the provider must belong to another UID",
                provider.applicationInfo.uid != Process.myUid(),
            )
            assertTrue(
                "the picker grant is persisted",
                resolver.persistedUriPermissions.any { grant -> grant.uri == shared && grant.isReadPermission },
            )
            resolver.openFileDescriptor(shared, "r").use { descriptor -> assertNotNull(descriptor) }
            IntakeDb.awaitRecordCount(1)
        }
        Screens.awaitGone(MainActivity::class.java, Await.LONG_TIMEOUT_MS)
        val originalHash = IntakeDb.awaitRecordCount(1).single().hash
        resolver.releasePersistableUriPermission(shared, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertTrue("revocation must not delete the source PDF", fixture.isFile)
        val denied = runCatching { resolver.openFileDescriptor(shared, "r").use { } }.exceptionOrNull()
        assertTrue(
            "the revoked provider grant must deny reads, observed $denied",
            denied is SecurityException,
        )

        val intent = Intent(Intent.ACTION_VIEW).setClass(context, MainActivity::class.java)
            .setDataAndType(shared, "application/pdf")
        ActivityScenario.launch<MainActivity>(intent).use {
            Await.until("the revoked document is recovered or relocation is offered", Await.LONG_TIMEOUT_MS) {
                reader.readStateOrNull()?.loadState == DocumentLoadState.LOADED ||
                    IntakeDialogs.isShowing(IntakeDialogs.string(R.string.home_relocate_title))
            }
            if (reader.readStateOrNull()?.loadState == DocumentLoadState.LOADED) {
                assertEquals("recovery reopens the same document", originalHash, reader.awaitFileHashResolved())
                reader.awaitFullQualityRender()
            }
            assertEquals(
                "recovery preserves the original history record",
                originalHash,
                IntakeDb.awaitRecordCount(1).single().hash,
            )
            Toasts.assertNoneWithin(IntakeDialogs.string(R.string.file_opening_error))
        }
    }

    @Test
    @TestId("INTAKE-43")
    fun aTemporarilySharedFileIsCopiedAndTheRecordRepointed() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ALWAYS_COPY.name)
        val shared = shareADocumentFoundNowhereElse()
        val sharedBytes = sharedSizeBytes

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            reader.awaitFullQualityRender()

            Snackbars.awaitText(IntakeDialogs.string(R.string.shared_copy_saved_public), Await.LONG_TIMEOUT_MS)
            IntakeDialogs.holdAbsent(IntakeDialogs.string(R.string.copy_consent_title))

            val copy = IntakeReader.awaitDurableCopy(SHARED_NAME)
            assertEquals(
                "the durable copy must land in the app's copy folder",
                IntakeReader.DURABLE_COPY_PATH,
                copy.relativePath,
            )
            assertEquals("the durable copy must be the whole document", sharedBytes, copy.sizeBytes)

            val record = Await.untilValue(
                "the record is repointed at the durable copy",
                Await.LONG_TIMEOUT_MS,
                read = { IntakeDb.records().singleOrNull() },
            ) { it != null && it.sourceUri == shared.toString() }!!
            assertEquals(
                "the record must point at the durable copy",
                copy.uri,
                record.uri,
            )
        }
    }

    @Test
    @TestId("INTAKE-44")
    fun askModeOffersTheChoiceAndJustReadItCopiesNothing() {
        StubSharer.requireInstalled()
        Fixtures.simulateNoAllFilesAccess()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val shared = shareADocumentFoundNowhereElse()
        val sharedBytes = sharedSizeBytes

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)

            IntakeDialogs.awaitMessageContaining(
                Formatter.formatShortFileSize(TestEnvironment.targetContext, sharedBytes)
            )
            assertTrue(
                "the keep a copy button must be offered",
                IntakeDialogs.isShowing(IntakeDialogs.string(R.string.copy_consent_copy)),
            )
            assertTrue(
                "the grant access button must be offered",
                IntakeDialogs.isShowing(IntakeDialogs.string(R.string.copy_consent_grant)),
            )
            assertTrue(
                "the just read it button must be offered",
                IntakeDialogs.isShowing(IntakeDialogs.string(R.string.copy_consent_just_open)),
            )
            onView(withId(android.R.id.button3)).check(matches(isEnabled()))

            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))

            IntakeReader.holdNoDurableCopy()
            assertTrue(
                "declining the copy must leave the private import folder empty",
                IntakeReader.importedFiles().isEmpty(),
            )

            val record = IntakeDb.awaitRecordCount(1, Await.LONG_TIMEOUT_MS).single()
            assertEquals(
                "the record must still point at the shared URI",
                shared.toString(),
                record.uri.toString(),
            )
            assertNull("nothing was copied, so sourceUri stays null", record.sourceUri)
        }
    }

    @Test
    @TestId("INTAKE-45")
    fun askModeKeepACopySavesTheFileAndRepointsTheRecord() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_copy))

            Snackbars.awaitText(IntakeDialogs.string(R.string.shared_copy_saved_public), Await.LONG_TIMEOUT_MS)
            val copy = IntakeReader.awaitDurableCopy(SHARED_NAME)

            val record = Await.untilValue(
                "the record is repointed at the durable copy",
                Await.LONG_TIMEOUT_MS,
                read = { IntakeDb.records().singleOrNull() },
            ) { it != null && it.sourceUri == shared.toString() }!!
            assertEquals(
                "the record must point at the durable copy",
                copy.uri,
                record.uri,
            )
        }
    }

    @Test
    @TestId("INTAKE-46")
    @RequiresFixture(FixtureResource.HUGE_PDF)
    fun aVeryLargeSharedFileAsksBeforeCopyingEvenInAlwaysCopyMode() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ALWAYS_COPY.name)
        val huge = IntakeFixtures.seeded(HUGE_NAME)
        assertTrue(
            "huge.pdf must exceed the large file threshold, it is ${huge.length()} bytes",
            huge.length() > LARGE_FILE_BYTES,
        )
        val shared = StubSharer.register(HUGE_NAME, huge)
        Fixtures.simulateNoAllFilesAccess()
        assertFalse(
            "the original sits on the device, so the copy question is only reached without file access",
            PermissionManager.hasFullAccess(TestEnvironment.targetContext),
        )

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.VERY_LONG_TIMEOUT_MS)

            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.VERY_LONG_TIMEOUT_MS)
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))

            IntakeReader.holdNoDurableCopy()
        }
    }

    @Test
    @TestId("INTAKE-47")
    @SdkSuppress(minSdkVersion = 30)
    @TestDuration(DurationCategory.NORMAL)
    fun theConsentDialogCanSendTheUserToTheFileAccessSettings() {
        StubSharer.requireInstalled()
        Fixtures.simulateNoAllFilesAccess()
        assertFalse(
            "the app-level storage access override must read as absent before the consent dialog is reached, " +
                "otherwise PermissionManager.requestFullAccess returns early and the rationale dialog " +
                "this test drives never appears",
            PermissionManager.hasFullAccess(TestEnvironment.targetContext),
        )
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val shared = shareADocumentFoundNowhereElse()

        try {
            ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
                reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
                IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
                IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_grant))

                IntakeDialogs.awaitShowing(
                    IntakeDialogs.string(R.string.storage_permission_rationale_title),
                    Await.LONG_TIMEOUT_MS,
                )
                IntakeDialogs.tap(IntakeDialogs.string(R.string.storage_permission_continue))

                Await.until("the system settings screen comes to the foreground", Await.LONG_TIMEOUT_MS) {
                    TestEnvironment.uiDevice.currentPackageName?.contains("settings", ignoreCase = true) == true
                }

                TestEnvironment.uiDevice.pressBack()
                TestEnvironment.uiDevice.pressBack()
                TestEnvironment.uiDevice.waitForIdle()

                IntakeReader.holdNoDurableCopy()
            }
        } finally {
            Fixtures.stopSimulatingAccess()
        }
    }

    @Test
    @TestId("INTAKE-48")
    fun aPickerOpenedDocumentIsNeverTreatedAsATemporaryShare() {
        val picked = Fixtures.pickerFixture(IntakeFixtures.NORMAL).name

        IntakeReader.startFromOutside(IntakeReader.pickerIntent())
        Screens.awaitResumed(MainActivity::class.java, Await.LONG_TIMEOUT_MS)

        picker.pickFromDownloads(picked)
        reader.awaitShown(Await.LONG_TIMEOUT_MS)
        reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
        reader.awaitFullQualityRender()

        val record = IntakeDb.awaitRecordCount(1, Await.LONG_TIMEOUT_MS).single()

        IntakeReader.holdNoDurableCopy()
        assertTrue(
            "a picked document must not be imported into the private copy folder",
            IntakeReader.importedFiles().isEmpty(),
        )
        assertNull("a picked document is not a temporary share, so sourceUri stays null", record.sourceUri)

        val persisted = IntakeReader.persistedPermissions()
        assertEquals("the picked document must leave exactly one persisted grant", 1, persisted.size)
        assertTrue("the persisted grant must carry read permission", persisted.single().isReadPermission)
    }

    @Test
    @TestId("INTAKE-57")
    @TestDuration(DurationCategory.NORMAL)
    fun legacyKeepCopiesOffFallsBackToTheConsentDialog() {
        StubSharer.requireInstalled()
        SettingsSeeder.remove(Preferences.sharedCopyModeKey)
        SettingsSeeder.seed(Preferences.keepSharedCopiesKey, false)
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)

            assertFalse(
                "the explicit replacement mode must stay absent so the legacy fallback remains under test",
                SettingsSeeder.preferences.contains(Preferences.sharedCopyModeKey),
            )
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            IntakeReader.holdNoDurableCopy()

            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))

            IntakeReader.holdNoDurableCopy()
            val record = IntakeDb.awaitRecordCount(1, Await.LONG_TIMEOUT_MS).single()
            assertEquals("just reading keeps the temporary shared URI", shared, record.uri)
            assertNull("the legacy ASK fallback produces no durable source copy", record.sourceUri)
        }
    }

    @Test
    @TestId("INTAKE-58")
    fun defaultSettingsAskBeforeKeepingASharedFile() {
        StubSharer.requireInstalled()
        assertFalse("a clean install has no explicit copy mode", SettingsSeeder.preferences.contains(Preferences.sharedCopyModeKey))
        assertFalse("a clean install has no legacy copy choice", SettingsSeeder.preferences.contains(Preferences.keepSharedCopiesKey))
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            assertFalse("remember starts unchecked", rememberChoiceIsChecked())
            IntakeReader.holdNoDurableCopy()
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))
            assertFalse("an unchecked choice leaves the default intact", SettingsSeeder.preferences.contains(Preferences.sharedCopyModeKey))
            assertSharedRecordWasNotCopied(shared)
        }
    }

    @Test
    @TestId("INTAKE-59")
    fun rememberingJustReadSkipsTheNextSharedCopyAndDialog() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val first = shareADocumentFoundNowhereElse()
        val second = publishAnotherDocument()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(first)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            rememberChoice()
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))
            assertEquals("remembering Just read it disables future copies", SharedCopyMode.NEVER_COPY, Preferences(SettingsSeeder.preferences).getSharedCopyMode())
            assertSharedRecordWasNotCopied(first)
        }
        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(second)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            reader.awaitFileHashResolved()
            IntakeDb.awaitRecordCount(2, Await.LONG_TIMEOUT_MS)
            IntakeDialogs.holdAbsent(IntakeDialogs.string(R.string.copy_consent_title))
            assertSharedRecordWasNotCopied(second)
        }
    }

    @Test
    @TestId("INTAKE-60")
    fun rememberingKeepACopyCopiesTheNextShareWithoutADialog() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val first = shareADocumentFoundNowhereElse()
        val second = publishAnotherDocument()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(first)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            rememberChoice()
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_copy))
            assertEquals("remembering Keep a copy enables automatic copies", SharedCopyMode.ALWAYS_COPY, Preferences(SettingsSeeder.preferences).getSharedCopyMode())
            assertCopiedRecord(first, SHARED_NAME)
        }
        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(second)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            assertCopiedRecord(second, SECOND_SHARED_NAME)
            IntakeDialogs.holdAbsent(IntakeDialogs.string(R.string.copy_consent_title))
            assertEquals("two different shared documents each produce a copy", 2, IntakeReader.durableCopies().size)
        }
    }

    @Test
    @TestId("INTAKE-61")
    fun aCopyWithoutFileAccessExplainsWhyAndOffersAccess() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ALWAYS_COPY.name)
        Fixtures.simulateNoAllFilesAccess()
        assertFalse("the copy must be made while file access is absent", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            Snackbars.awaitText(IntakeDialogs.string(R.string.shared_copy_saved_public_without_access), Await.LONG_TIMEOUT_MS)
            Await.until("the explained snackbar offers Allow access", Await.DEFAULT_TIMEOUT_MS) {
                TestEnvironment.onMainThread {
                    val action = TestEnvironment.resumedActivity()?.findViewById<TextView>(com.google.android.material.R.id.snackbar_action)
                    action?.isShown == true && action.text.toString() == IntakeDialogs.string(R.string.shared_copy_allow_access)
                }
            }
            assertCopiedRecord(shared, SHARED_NAME)
            IntakeDialogs.holdAbsent(IntakeDialogs.string(R.string.copy_consent_title))
        }
    }

    @Test
    @TestId("INTAKE-62")
    fun theConsentDialogDoesNotOfferAccessWhenItIsAlreadyGranted() {
        StubSharer.requireInstalled()
        assertTrue("the suite baseline grants file access", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            assertTrue("with access the dialog explains the unfound original", IntakeDialogs.messageContaining(IntakeDialogs.string(R.string.copy_consent_message_with_access)))
            assertFalse("access is already granted so its button is absent", IntakeDialogs.isShowing(IntakeDialogs.string(R.string.copy_consent_grant)))
            onView(withId(android.R.id.button1)).check(matches(isEnabled()))
            assertTrue("Keep a copy remains available", IntakeDialogs.isShowing(IntakeDialogs.string(R.string.copy_consent_copy)))
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))
            assertSharedRecordWasNotCopied(shared)
        }
    }

    @Test
    @TestId("INTAKE-63")
    fun aSharedFileWhoseOriginalIsOnTheDeviceIsLinkedToItWithoutAsking() {
        StubSharer.requireInstalled()
        assertTrue("the suite baseline grants file access", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val bytes = Fixtures.asDocumentFoundNowhereElse(
            TestEnvironment.testContext.assets.open(ASSET_NAME).use { it.readBytes() }
        )
        val original = Fixtures.pushBytes(bytes, suite.testDirectory.fileNamed("kept-by-another-app.pdf"))
        Fixtures.scanAndWait(original)
        val shared = StubSharer.publish(SHARED_NAME, bytes)

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            val hash = reader.awaitFileHashResolved()

            val record = IntakeDb.awaitRecordUri(hash, Uri.fromFile(original).toString(), Await.LONG_TIMEOUT_MS)
            assertEquals("the record remembers which link it was opened from", shared.toString(), record.sourceUri)
            IntakeDialogs.holdAbsent(IntakeDialogs.string(R.string.copy_consent_title))
            IntakeReader.holdNoDurableCopy()
        }
    }

    @Test
    @TestId("INTAKE-65")
    fun aScannedFileThatChangedSinceItWasIndexedIsNotLinkedToAShare() {
        StubSharer.requireInstalled()
        assertTrue("the suite baseline grants file access", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val asset = TestEnvironment.testContext.assets.open(ASSET_NAME).use { it.readBytes() }
        val bytes = Fixtures.asDocumentFoundNowhereElse(asset)
        val changed = Fixtures.pushBytes(
            Fixtures.asDocumentFoundNowhereElse(asset), suite.testDirectory.fileNamed("changed-since-the-scan.pdf"),
        )
        val identity = DocumentIdentity.fromForwardRead(bytes.inputStream())!!.identity
        IntakeDb.insertScannedEntry(changed.absolutePath, identity, changed)
        val shared = StubSharer.publish(SHARED_NAME, bytes)

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            val hash = reader.awaitFileHashResolved()
            assertEquals("the scan row names the shared document", identity, hash)

            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            assertEquals(
                "the record still points at the share", shared.toString(), IntakeDb.record(hash)?.uri?.toString(),
            )
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_just_open))
        }
    }

    @Test
    @TestId("INTAKE-64")
    fun aCopyKeptWithFileAccessIsNotOfferedForRemovalLater() {
        StubSharer.requireInstalled()
        assertTrue("the suite baseline grants file access", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        SettingsSeeder.remove(KEPT_COPIES_KEY)
        val shared = shareADocumentFoundNowhereElse()

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(shared)).use {
            reader.awaitLoaded(Await.LONG_TIMEOUT_MS)
            val hash = reader.awaitFileHashResolved()
            IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
            IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_copy))

            assertCopiedRecord(shared, SHARED_NAME)
            Await.untilValue(
                "the kept copy is remembered as one to keep",
                read = { SettingsSeeder.preferences.getStringSet(KEPT_COPIES_KEY, emptySet()) },
            ) { it == setOf(hash) }
        }
        SettingsSeeder.remove(KEPT_COPIES_KEY)
    }

    private fun rememberChoice() {
        IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_title), Await.LONG_TIMEOUT_MS)
        assertFalse("remember starts unchecked for each prompt", rememberChoiceIsChecked())
        IntakeDialogs.tap(IntakeDialogs.string(R.string.copy_consent_remember))
        assertTrue("tapping Remember checks the choice", rememberChoiceIsChecked())
    }

    private fun rememberChoiceIsChecked(): Boolean =
        IntakeDialogs.awaitShowing(IntakeDialogs.string(R.string.copy_consent_remember)).isChecked

    private fun publishAnotherDocument(): Uri =
        StubSharer.publish(
            SECOND_SHARED_NAME,
            Fixtures.asDocumentFoundNowhereElse(IntakeFixtures.seeded(IntakeFixtures.SHARED_PREFIX_A).readBytes()),
        )

    private fun assertSharedRecordWasNotCopied(shared: Uri) {
        val hash = reader.awaitFileHashResolved()
        val record = Await.untilValue(
            "the shared document has a history record",
            Await.LONG_TIMEOUT_MS,
            read = { IntakeDb.records().firstOrNull { it.hash == hash } },
        ) { it != null }!!
        IntakeReader.holdNoDurableCopy()
        assertTrue("Just read it leaves private copy storage empty", IntakeReader.importedFiles().isEmpty())
        assertEquals("Just read it keeps the original shared URI", shared, record.uri)
        assertNull("no copy means no source URI is recorded", record.sourceUri)
    }

    private fun assertCopiedRecord(shared: Uri, name: String) {
        val copy = IntakeReader.awaitDurableCopy(name)
        val record = Await.untilValue(
            "the copied document records its source URI",
            Await.LONG_TIMEOUT_MS,
            read = { IntakeDb.records().firstOrNull { it.sourceUri == shared.toString() } },
        ) { it != null }!!
        assertEquals("Recent points at the durable copy", copy.uri, record.uri)
    }

    private fun shareADocumentFoundNowhereElse(): Uri {
        val bytes = Fixtures.asDocumentFoundNowhereElse(
            TestEnvironment.testContext.assets.open(ASSET_NAME).use { it.readBytes() }
        )
        sharedSizeBytes = bytes.size.toLong()
        return StubSharer.publish(SHARED_NAME, bytes)
    }

    private companion object {
        const val SHARED_NAME = "normal.pdf"
        const val ASSET_NAME = "normal.pdf"
        const val SECOND_SHARED_NAME = "second-shared.pdf"
        const val HUGE_NAME = "huge.pdf"
        const val LARGE_FILE_BYTES = 250L * 1024 * 1024
        const val KEPT_COPIES_KEY = "copyCleanupDeclinedHashes"
    }
}
