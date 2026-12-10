// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.privacy

import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationCard
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationDialogs
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationDump
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationFixtures
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationJournalFile
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationReaderUi
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationTestCase
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class IncognitoEditRefusalTest : AnnotationTestCase() {

    @Test
    @TestId("PRIV-42-note")
    fun aNoteOnASelectionIsRefusedInIncognitoBeforeTheEditorOpens() {
        openReader(AnnotationFixtures.NORMAL, incognito = true) { _, _ ->
            findSelectionPointOnNormalPage()
            AnnotationCard.tapButton(R.id.textSelectionNoteButton)

            awaitEditRefusal()
            assertFalse("the note editor must not open in incognito", editorShown())
            AnnotationDialogs.pressNegative()

            assertEquals("a refused note must not anchor a highlight", 0, AnnotationDump.highlights(0).size)
            assertNothingUnsavedOrJournaled()
        }
    }

    @Test
    @TestId("PRIV-42-form")
    fun formFillingIsRefusedInIncognitoAndTheFieldsKeepTheirValues() {
        openReader(AnnotationFixtures.FORMS, incognito = true) { _, _ ->
            val nameBefore = AnnotationDump.formFieldNamed(0, AnnotationFixtures.FIELD_FULL_NAME).value
            val subscribeBefore = AnnotationDump.formFieldNamed(0, AnnotationFixtures.FIELD_SUBSCRIBE).checked

            tapPdfRect(AnnotationFixtures.fullNameRect)
            awaitEditRefusal()
            assertFalse(
                "the text field dialog must not open in incognito",
                AnnotationDialogs.isTitleShown(AnnotationFixtures.FULL_NAME_ALTERNATE),
            )
            AnnotationDialogs.pressNegative()

            tapPdfRect(AnnotationFixtures.subscribeRect)
            awaitEditRefusal()
            AnnotationDialogs.pressNegative()

            assertEquals(
                "a refused text entry must leave the field as it was",
                nameBefore,
                AnnotationDump.formFieldNamed(0, AnnotationFixtures.FIELD_FULL_NAME).value,
            )
            assertEquals(
                "a refused checkbox tap must leave the box as it was",
                subscribeBefore,
                AnnotationDump.formFieldNamed(0, AnnotationFixtures.FIELD_SUBSCRIBE).checked,
            )
            assertNothingUnsavedOrJournaled()
        }
    }

    private fun awaitEditRefusal() {
        AnnotationDialogs.awaitTitle(string(R.string.bookmark_incognito_blocked_title))
        AnnotationDialogs.awaitTextShown(string(R.string.edit_incognito_blocked_message))
        assertTrue(
            "the refusal offers Exit Incognito",
            AnnotationDialogs.isTitleShown(string(R.string.incognito_exit)),
        )
    }

    private fun editorShown(): Boolean = TestEnvironment.uiDevice.hasObject(By.clazz(EditText::class.java))

    private fun assertNothingUnsavedOrJournaled() {
        assertFalse(
            "a refused edit must leave the session without unsaved changes",
            reader.readState().hasUnsavedAnnotations == true,
        )
        AnnotationReaderUi.assertBothFabsStayGone()
        assertTrue(
            "incognito must leave no journal behind, found ${AnnotationJournalFile.files().map { it.name }}",
            AnnotationJournalFile.files().isEmpty(),
        )
    }

    private fun string(resId: Int): String = TestEnvironment.targetContext.getString(resId)
}
