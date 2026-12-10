// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.annotations

import android.graphics.PointF
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewConfiguration
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.baseline.BaselineCapture
import com.gitlab.mudlej.MjPdfReader.suite.baseline.PixelRegions
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.GestureLayouts
import com.gitlab.mudlej.MjPdfReader.suite.core.LayoutCount
import com.gitlab.mudlej.MjPdfReader.suite.core.RawInput
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class PageNoteTest : AnnotationTestCase() {

    @Test
    @TestId("ANN-75")
    fun tappingAStickyNoteFromAnotherAppShowsItsTextAndSelectsIt() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            tapPdfRect(AnnotationFixtures.figureNoteRect)

            AnnotationCard.awaitShown()
            val selected = AnnotationDump.awaitSelectedNote()
            assertTrue("a sticky note is editable", selected.editable)
            assertEquals("the selection targets the tapped note", AnnotationFixtures.FIGURE_NOTE_INDEX, selected.index)
            assertEquals(
                "the card offers to view the note",
                AnnotationDialogs.string(R.string.view_note),
                AnnotationCard.buttonDescription(R.id.textSelectionNoteButton),
            )
            assertTrue("delete is offered", AnnotationCard.isButtonShown(R.id.textSelectionDeleteHighlightButton))
            assertTrue("colors are offered", AnnotationCard.swatchCount() > 0 && swatchesVisible())

            AnnotationCard.tapButton(R.id.textSelectionNoteButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.note))
            assertEquals("the dialog shows the note text", AnnotationFixtures.FIGURE_NOTE_TEXT, AnnotationDialogs.editorText())
            assertFalse("the details stay hidden until asked for", AnnotationDialogs.areNoteDetailsShown())
            val details = AnnotationDialogs.openNoteDetails()
            assertTrue("the details name the author, read $details", details.contains(AnnotationFixtures.FIGURE_NOTE_AUTHOR))
            AnnotationDialogs.pressNegative()
            AnnotationJournalFile.assertStaysAbsent(journal())
        }
    }

    @Test
    @TestId("ANN-76")
    fun draggingASelectedNoteMovesItAndJournalsItsIndex() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val journal = journal()
            val before = selectFigureNote()
            val page = frame()
            val step = page.viewBounds.width() * MOVE_FRACTION

            dragView(page.toViewRect(before.rect).let { PointF(it.centerX(), it.centerY()) }, step, step)

            val after = awaitSelectedRectChange(before.rect)
            assertEquals("a move keeps the width", before.rect.width, after.width, ONE_PDF_UNIT)
            assertEquals("a move keeps the height", before.rect.height, after.height, ONE_PDF_UNIT)
            assertTrue("dragging right moves the note right, read ${before.rect} then $after", after.left > before.rect.left)
            assertTrue("dragging down moves the note down the page, read ${before.rect} then $after", after.top < before.rect.top)

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals(AnnotationJournalFile.OP_MOVE_PAGE_NOTE, line.op)
            assertEquals("a note from another app has no group", "", line.group)
            assertEquals("the move targets the note by index", AnnotationFixtures.FIGURE_NOTE_INDEX, line.index)
            assertEquals("the journalled left edge", after.left, line.rect[0], ONE_PDF_UNIT)
            AnnotationDump.awaitNote(0, "the live note sits at the new spot") {
                it.index == AnnotationFixtures.FIGURE_NOTE_INDEX && kotlin.math.abs(it.rect.left - after.left) < ONE_PDF_UNIT
            }
            AnnotationReaderUi.awaitSaveFabVisible()
        }
    }

    @Test
    @TestId("ANN-77")
    fun draggingACornerResizesTheNoteAndKeepsItSquare() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val before = selectFigureNote()
            val page = frame()
            val view = page.toViewRect(before.rect)
            val corner = PointF(
                view.right + FRAME_MARGIN_FRACTION * view.width(),
                view.bottom + FRAME_MARGIN_FRACTION * view.height(),
            )
            val step = page.viewBounds.width() * RESIZE_FRACTION

            dragView(corner, step, step)

            val after = awaitSelectedRectChange(before.rect)
            assertTrue("the note grows, read ${before.rect} then $after", after.width > before.rect.width + ONE_PDF_UNIT)
            assertEquals("the note stays square", after.width, after.height, ONE_PDF_UNIT)
            assertEquals("the top left corner stays put", before.rect.left, after.left, ONE_PDF_UNIT)
            assertEquals("the top edge stays put", before.rect.top, after.top, ONE_PDF_UNIT)
            val line = AnnotationJournalFile.awaitLineCount(journal(), 1).single()
            assertEquals(AnnotationJournalFile.OP_MOVE_PAGE_NOTE, line.op)
        }
    }

    @Test
    @TestId("ANN-78")
    fun aSwatchRecolorsTheSelectedNoteAndKeepsTheCardOpen() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val journal = journal()
            selectFigureNote()

            AnnotationCard.tapSwatch(HighlightPalette.BLUE)

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals(AnnotationJournalFile.OP_RECOLOR_PAGE_NOTE, line.op)
            assertEquals(HighlightPalette.BLUE.colorValue, line.color)
            assertEquals(AnnotationFixtures.FIGURE_NOTE_INDEX, line.index)
            AnnotationDump.awaitNote(0, "the live note turns blue") {
                it.index == AnnotationFixtures.FIGURE_NOTE_INDEX && it.color == HighlightPalette.BLUE.colorValue
            }
            assertTrue("the card stays open for further edits", AnnotationCard.isShown())
            AnnotationDump.awaitSelectedNote()
        }
    }

    @Test
    @TestId("ANN-79")
    fun editingTheNoteTextUpdatesTheCardAndTheJournal() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val journal = journal()
            selectFigureNote()

            AnnotationCard.tapButton(R.id.textSelectionNoteButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.note))
            AnnotationDialogs.typeIntoEditor(EDITED_TEXT)
            AnnotationDialogs.pressPositive()

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals(AnnotationJournalFile.OP_SET_PAGE_NOTE_TEXT, line.op)
            assertEquals(EDITED_TEXT, line.text)
            assertTrue("a text edit carries its modification date", !line.modified.isNullOrBlank())
            AnnotationDump.awaitNote(0, "the live note carries the new text") { it.text == EDITED_TEXT }

            AnnotationCard.tapButton(R.id.textSelectionNoteButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.note))
            assertEquals("the dialog shows the new text", EDITED_TEXT, AnnotationDialogs.editorText())
            AnnotationDialogs.pressNegative()
        }
    }

    @Test
    @TestId("ANN-80")
    fun deletingANoteAfterConfirmingRemovesIt() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val journal = journal()
            selectFigureNote()
            val notesBefore = AnnotationDump.notes(0).size

            AnnotationCard.tapButton(R.id.textSelectionDeleteHighlightButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.delete_note_title))
            AnnotationDialogs.pressPositive()

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals(AnnotationJournalFile.OP_DELETE_PAGE_NOTE, line.op)
            assertEquals(AnnotationFixtures.FIGURE_NOTE_INDEX, line.index)
            Await.until("the live dump loses one note") { AnnotationDump.notes(0).size == notesBefore - 1 }
            assertFalse(
                "the deleted note text is gone",
                AnnotationDump.notes(0).any { it.text == AnnotationFixtures.FIGURE_NOTE_TEXT },
            )
            AnnotationCard.awaitGone()
            AnnotationDump.awaitNoSelectedNote()
        }
    }

    @Test
    @TestId("ANN-81")
    fun addNoteFromTheReaderActionsPlacesASelectedNoteAtTheViewCentre() {
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            openAddNoteFromReaderActions()
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.add_note))
            AnnotationDialogs.typeIntoEditor(ADDED_TEXT)
            AnnotationDialogs.pressPositive()

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals(AnnotationJournalFile.OP_ADD_PAGE_NOTE, line.op)
            assertEquals(ADDED_TEXT, line.text)
            assertTrue("an added note carries a group key", !line.group.isNullOrBlank())
            assertEquals("an added note is yellow", HighlightPalette.YELLOW.colorValue, line.color)
            val note = AnnotationDump.awaitNote(line.page, "the live dump holds the added note") { it.group == line.group }
            assertEquals(ADDED_TEXT, note.text)
            assertEquals("the note is square", note.rect.width, note.rect.height, ONE_PDF_UNIT)
            val selected = AnnotationDump.awaitSelectedNote()
            assertEquals("the new note is selected for moving", line.group, selected.group)
            AnnotationCard.awaitShown()
            assertEquals(
                "the card offers to view the new note",
                AnnotationDialogs.string(R.string.view_note),
                AnnotationCard.buttonDescription(R.id.textSelectionNoteButton),
            )
        }
    }

    @Test
    @TestId("ANN-85")
    fun aNoteAddedAndThenDeletedLeavesNothingToSave() {
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            openAddNoteFromReaderActions()
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.add_note))
            AnnotationDialogs.typeIntoEditor(ADDED_TEXT)
            AnnotationDialogs.pressPositive()
            AnnotationJournalFile.awaitLineCount(journal, 1)
            AnnotationReaderUi.awaitSaveFabVisible()
            AnnotationCard.awaitShown()
            Snackbars.awaitGone()

            AnnotationCard.tapSwatch(HighlightPalette.GREEN)
            AnnotationJournalFile.awaitLineCount(journal, 2)
            AnnotationCard.tapButton(R.id.textSelectionDeleteHighlightButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.delete_note_title))
            AnnotationDialogs.pressPositive()

            AnnotationReaderUi.awaitSaveFabGone()
            AnnotationJournalFile.awaitAbsent(journal)
            AnnotationReaderUi.assertBothFabsStayGone()
        }
    }

    @Test
    @TestId("ANN-88")
    fun aNoteInTheDarkPdfThemeIsPaintedInItsOwnColor() {
        SettingsSeeder.seedAll(
            mapOf(
                Preferences.pdfPagesThemeKey to Preferences.themeDark,
                Preferences.pdfDarkThemeKey to true,
                Preferences.pdfFollowSystemThemeKey to false,
            )
        )
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            openAddNoteFromReaderActions()
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.add_note))
            AnnotationDialogs.typeIntoEditor(ADDED_TEXT)
            AnnotationDialogs.pressPositive()
            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            val note = AnnotationDump.awaitNote(line.page, "the live dump holds the added note") { it.group == line.group }
            AnnotationCard.awaitShown()
            Snackbars.awaitGone()
            awaitNotePaintedYellow("while the note is selected", note.rect)

            tapBlankSpot()
            AnnotationCard.awaitGone()
            awaitNotePaintedYellow("after the selection is cleared", note.rect)
        }
    }

    @Test
    @TestId("ANN-82")
    fun cancellingOrLeavingTheNewNoteBlankAddsNothing() {
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            openAddNoteFromReaderActions()
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.add_note))
            AnnotationDialogs.typeIntoEditor(ADDED_TEXT)
            AnnotationDialogs.pressNegative()

            openAddNoteFromReaderActions()
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.add_note))
            AnnotationDialogs.typeIntoEditor("   ")
            AnnotationDialogs.pressPositive()

            AnnotationJournalFile.assertStaysAbsent(journal)
            assertTrue("no note was added", AnnotationDump.notes(reader.readState().page ?: 0).isEmpty())
            AnnotationReaderUi.assertBothFabsStayGone()
        }
    }

    @Test
    @TestId("ANN-83")
    fun aCommentOnAnotherKindOfAnnotationIsShownReadOnly() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { scenario, _ ->
            tapPdfRect(AnnotationFixtures.boxCommentRect)

            AnnotationCard.awaitShown()
            val selected = AnnotationDump.awaitSelectedNote()
            assertFalse("a commented box is not editable", selected.editable)
            assertTrue("copy is offered", AnnotationCard.isButtonShown(R.id.textSelectionCopyButton))
            assertFalse("delete is not offered", AnnotationCard.isButtonShown(R.id.textSelectionDeleteHighlightButton))
            assertFalse("colors are not offered", swatchesVisible())

            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            TestEnvironment.waitForIdleSync()
            assertTrue("the card stays open after the reader resumes", AnnotationCard.isShown())
            assertFalse("colors stay hidden after the reader resumes", swatchesVisible())

            AnnotationCard.tapButton(R.id.textSelectionNoteButton)
            AnnotationDialogs.awaitTitle(AnnotationDialogs.string(R.string.note))
            assertTrue("the dialog shows the comment", AnnotationDialogs.noteText().startsWith(AnnotationFixtures.BOX_COMMENT_TEXT))
            assertFalse("a read only comment offers no edit", AnnotationDialogs.hasButton(android.R.id.button1))
            assertFalse("a read only comment offers no delete", AnnotationDialogs.hasButton(android.R.id.button3))
            AnnotationDialogs.pressNegative()
            AnnotationJournalFile.assertStaysAbsent(journal())
        }
    }

    @Test
    @TestId("ANN-84")
    fun aStickyNoteOnAHighlightIsSelectedByATapOnTheNote() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            tapPdfRect(AnnotationFixtures.marginHighlightRect, horizontalFraction = HIGHLIGHT_BESIDE_NOTE_FRACTION)
            AnnotationCard.awaitShown()
            assertEquals("a tap beside the note opens the highlight", null, AnnotationDump.selectedNote())
            assertTrue("the highlight card offers colors", swatchesVisible())
            SystemClock.sleep(ViewConfiguration.getDoubleTapTimeout() * 2L)

            tapPdfRect(AnnotationFixtures.marginNoteRect)

            val selected = AnnotationDump.awaitSelectedNote()
            assertEquals("the tap on the note selects it", AnnotationFixtures.MARGIN_NOTE_INDEX, selected.index)
            assertTrue("the note on the highlight is editable", selected.editable)
            assertEquals(
                "the card offers to view the note",
                AnnotationDialogs.string(R.string.view_note),
                AnnotationCard.buttonDescription(R.id.textSelectionNoteButton),
            )
            AnnotationJournalFile.assertStaysAbsent(journal())
        }
    }

    @Test
    @TestId("ANN-93")
    fun movingASelectedNoteDoesNotLayOutTheReaderScreen() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val before = selectFigureNote()
            val page = frame()
            val view = page.toViewRect(before.rect)
            val step = page.viewBounds.width() * LAYOUT_STEP_FRACTION

            val layouts = countedDrag(PointF(view.centerX(), view.centerY()), step)

            val after = awaitSelectedRectChange(before.rect)
            assertTrue("the drag must move the note right, read ${before.rect} then $after", after.left > before.rect.left)
            assertEquals(
                "moving a sticky note laid the reader screen out again: ${layouts.describe()}",
                0,
                layouts.passes,
            )
        }
    }

    @Test
    @TestId("ANN-94")
    fun resizingASelectedNoteDoesNotLayOutTheReaderScreen() {
        openReader(AnnotationFixtures.NOTES_FOREIGN) { _, _ ->
            val before = selectFigureNote()
            val page = frame()
            val view = page.toViewRect(before.rect)
            val corner = PointF(
                view.right + FRAME_MARGIN_FRACTION * view.width(),
                view.bottom + FRAME_MARGIN_FRACTION * view.height(),
            )
            val step = page.viewBounds.width() * LAYOUT_STEP_FRACTION

            val layouts = countedDrag(corner, step)

            val after = awaitSelectedRectChange(before.rect)
            assertTrue("the drag must grow the note, read ${before.rect} then $after", after.width > before.rect.width + ONE_PDF_UNIT)
            assertEquals("the top left corner stays put", before.rect.left, after.left, ONE_PDF_UNIT)
            assertEquals(
                "resizing a sticky note laid the reader screen out again: ${layouts.describe()}",
                0,
                layouts.passes,
            )
        }
    }

    private fun countedDrag(viewPoint: PointF, step: Float): LayoutCount {
        val from = selection.toScreen(viewPoint)
        val engage = PointF(from.x + step * LAYOUT_ENGAGE_SHARE, from.y + step * LAYOUT_ENGAGE_SHARE)
        return GestureLayouts.drag(
            from = from,
            engage = engage,
            legs = listOf(
                PointF(engage.x + step, engage.y + step),
                PointF(engage.x + step * LAYOUT_BACK_SHARE, engage.y + step),
                PointF(engage.x + step, engage.y + step * LAYOUT_BACK_SHARE),
            ),
        )
    }

    private fun selectFigureNote(): SelectedNote {
        tapPdfRect(AnnotationFixtures.figureNoteRect)
        AnnotationCard.awaitShown()
        return AnnotationDump.awaitSelectedNote()
    }

    private fun awaitSelectedRectChange(previous: PdfRect): PdfRect =
        Await.untilValue(
            "the selected note rectangle changes from $previous",
            Await.DEFAULT_TIMEOUT_MS,
            read = { AnnotationDump.selectedNote()?.rect },
        ) { it != null && it != previous }!!

    private fun dragView(viewPoint: PointF, dx: Float, dy: Float) {
        val from = selection.toScreen(viewPoint)
        RawInput.dragAlongLine(from, PointF(from.x + dx, from.y + dy))
        TestEnvironment.waitForIdleSync()
    }

    private fun awaitNotePaintedYellow(what: String, rect: PdfRect) {
        val yellow = HighlightPalette.YELLOW.colorValue
        Await.until("$what, most of the note is painted yellow") {
            val area = frame().toViewRect(rect)
            val origin = selection.readerViewOriginOnScreen()
            val region = Rect(
                (origin.x + area.left).toInt(), (origin.y + area.top).toInt(),
                (origin.x + area.right).toInt(), (origin.y + area.bottom).toInt(),
            )
            val screen = BaselineCapture.screen()
            try {
                val painted = PixelRegions.countMatching(screen, region) { PixelRegions.isNear(it, yellow, NOTE_COLOR_TOLERANCE) }
                painted >= NOTE_FILL_SHARE * region.width() * region.height()
            } finally {
                screen.recycle()
            }
        }
    }

    private fun openAddNoteFromReaderActions() {
        SignaturePad.tapToolbarActions()
        AnnotationDialogs.awaitTextShown(AnnotationDialogs.string(R.string.menu_more))
        onView(withText(AnnotationDialogs.string(R.string.menu_more))).inRoot(isDialog()).perform(ViewActions.click())
        TestEnvironment.waitForIdleSync()
        onView(withContentDescription(AnnotationDialogs.string(R.string.add_note)))
            .inRoot(isDialog())
            .perform(ViewActions.scrollTo(), ViewActions.click())
        TestEnvironment.waitForIdleSync()
    }

    private fun swatchesVisible(): Boolean = TestEnvironment.onMainThread {
        val activity = TestEnvironment.resumedActivityOfType(MainActivity::class.java) ?: return@onMainThread false
        val flow = activity.findViewById<androidx.constraintlayout.helper.widget.Flow>(R.id.textSelectionSwatchFlow)
        val content = activity.findViewById<View>(R.id.textSelectionActionContent)
        flow.referencedIds.any { id -> content.findViewById<View>(id)?.visibility == View.VISIBLE }
    }

    private companion object {
        const val ONE_PDF_UNIT = 1f
        const val HIGHLIGHT_BESIDE_NOTE_FRACTION = 0.9f
        const val MOVE_FRACTION = 0.15f
        const val RESIZE_FRACTION = 0.08f
        const val FRAME_MARGIN_FRACTION = 0.2f
        const val LAYOUT_STEP_FRACTION = 0.1f
        const val LAYOUT_ENGAGE_SHARE = 0.25f
        const val LAYOUT_BACK_SHARE = 0.5f
        const val EDITED_TEXT = "Figure checked, matches the scan."
        const val ADDED_TEXT = "Remember to compare this page."
        const val NOTE_COLOR_TOLERANCE = 24
        const val NOTE_FILL_SHARE = 0.25f
    }
}
