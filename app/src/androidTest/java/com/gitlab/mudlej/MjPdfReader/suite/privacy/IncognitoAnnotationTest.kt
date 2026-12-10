// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.privacy

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.uiautomator.By
import com.gitlab.mudlej.MjPdfReader.R
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.core.debug.AnnotationTestHooks
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId

import com.gitlab.mudlej.MjPdfReader.suite.rules.IntentStubs
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class IncognitoAnnotationTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val reader = PrivacyReader()

    @After
    fun resetHooks() {
        runCatching { AnnotationTestHooks.reset() }
        runCatching { AnnotationTestHooks.clearSaveFaultMode(TestEnvironment.targetContext) }
    }

    @Test
    @TestId("PRIV-42")
    fun editingInIncognitoIsRefusedWithAnOfferToExitWhileCopyStillWorks() {
        PrivacyFixtures.file(PrivacyFixtures.NORMAL)
        IntentStubs.clearClipboard()

        ActivityScenario.launch<MainActivity>(PrivacyReader.incognitoViewIntent(PrivacyFixtures.NORMAL)).use {
            reader.awaitReady()
            reader.awaitIdentity()
            val documentUri = reader.documentUri()

            reader.selectTextOnCurrentPage()
            reader.tapFirstSwatch()
            awaitEditRefusal()
            onView(withText(string(R.string.cancel))).inRoot(isDialog()).perform(click())
            TestEnvironment.waitForIdleSync()

            assertEquals("a refused highlight must not reach the document", 0, highlightGroups(0))
            assertFalse(
                "a refused edit must leave the session without unsaved changes",
                reader.reader.readState().hasUnsavedAnnotations == true,
            )
            assertFalse("the unsaved annotations indicator must stay hidden", reader.isDirtyFabVisible())
            PrivacyStores.drainJournalWriter(documentUri)
            assertEquals(
                "no journal may be written for a refused incognito edit",
                emptyList<String>(),
                PrivacyStores.journalFiles().map { it.name },
            )

            reader.tapSelectionCopy()
            val copied = Await.untilValue(
                "Copy still places the selection on the clipboard in incognito",
                Await.LONG_TIMEOUT_MS,
                read = { IntentStubs.clipboardText() },
            ) { !it.isNullOrBlank() }
            assertTrue("the clipboard must carry the selected text, it read $copied", !copied.isNullOrBlank())

            reader.selectTextOnCurrentPage()
            reader.tapFirstSwatch()
            awaitEditRefusal()
            onView(withText(string(R.string.incognito_exit))).inRoot(isDialog()).perform(click())

            reader.awaitIncognitoIcon(visible = false, timeoutMs = Await.LONG_TIMEOUT_MS)
            reader.awaitReady()
            assertFalse(
                "the incognito treatment must be gone once the offer is taken",
                reader.isIncognitoIconVisible(),
            )

            reader.createHighlightOnCurrentPage()
            reader.awaitDirtyFab(visible = true)
            assertEquals("the converted session applies the highlight", 1, highlightGroups(0))
        }
    }

    @Test
    @TestId("PRIV-38")
    fun addingASignatureInIncognitoIsRefusedAndStoresNoTemplate() {
        PrivacyFixtures.file(PrivacyFixtures.NORMAL)
        assertFalse(
            "the signature template must be absent before this test runs",
            PrivacyStores.signatureFile.exists(),
        )

        ActivityScenario.launch<MainActivity>(PrivacyReader.incognitoViewIntent(PrivacyFixtures.NORMAL)).use {
            reader.awaitReady()
            reader.awaitIdentity()

            reader.openActions()
            reader.tapTile(string(R.string.add_signature))
            awaitEditRefusal()
            assertFalse(
                "the signature pad must not open in incognito",
                TestEnvironment.uiDevice.hasObject(By.res(TestEnvironment.targetContext.packageName, "signatureView")),
            )
            onView(withText(string(R.string.cancel))).inRoot(isDialog()).perform(click())
            TestEnvironment.waitForIdleSync()

            assertEquals(
                "no stamp placement may start in incognito",
                EMPTY_OBJECT,
                TestEnvironment.onMainThread { readerDebug().dumpPendingStamp() },
            )
            assertFalse("the unsaved annotations indicator must stay hidden", reader.isDirtyFabVisible())
            PrivacyStores.holdNoSignatureTemplate()
            assertEquals(
                "the journal stays off for a refused incognito signature",
                emptyList<String>(),
                PrivacyStores.journalFiles().map { it.name },
            )
        }

        PrivacyStores.holdNoRecords()
        assertEquals("an incognito session must record nothing", 0, PrivacyStores.recordCount())
    }

    private fun awaitEditRefusal() {
        Dialogs.awaitText(string(R.string.edit_incognito_blocked_message))
        onView(withText(string(R.string.bookmark_incognito_blocked_title))).inRoot(isDialog())
            .check(matches(isDisplayed()))
        onView(withText(string(R.string.edit_incognito_blocked_message))).inRoot(isDialog())
            .check(matches(isDisplayed()))
    }

    private fun string(resId: Int): String = TestEnvironment.targetContext.getString(resId)

    private fun highlightGroups(pageIndex: Int): Int =
        JSONArray(readerDebug().dumpPageHighlights(pageIndex)).length()

    private fun readerDebug() = TestEnvironment.onMainThread {
        (TestEnvironment.resumedActivityOfType(MainActivity::class.java) as? MainActivity)
            ?.annotationDebug()
            ?: throw ConditionTimeoutException("No resumed reader debug target")
    }

    private companion object {
        const val EMPTY_OBJECT = "{}"
    }
}
