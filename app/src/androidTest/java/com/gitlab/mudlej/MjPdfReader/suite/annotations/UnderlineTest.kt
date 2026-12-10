// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.annotations

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class UnderlineTest : AnnotationTestCase() {

    @Test
    @TestId("ANN-69")
    fun aSwatchInUnderlineStyleWritesAnUnderlineAndRecordsItsStyle() {
        SettingsSeeder.seed(Preferences.underlineStyleKey, true)
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            startSelectionOnNormalPage()
            AnnotationCard.awaitShown()
            assertEquals(
                "the style button shows the remembered underline style",
                string(R.string.annotation_style_underline),
                AnnotationCard.buttonDescription(R.id.textSelectionStyleButton),
            )
            AnnotationCard.tapSwatch(AnnotationCard.indexOfSwatch(underlineDescriptionOf(HighlightPalette.BLUE)))

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals("the journalled operation", AnnotationJournalFile.OP_ADD, line.op)
            assertEquals("the journalled style", true, line.underline)
            assertEquals("the journalled colour", HighlightPalette.BLUE.colorValue, line.color)

            val group = AnnotationDump.requireHighlightGroup(0, line.group!!)
            assertTrue("the live annotation must be an underline", group.underline)
            assertEquals("the live underline keeps the palette colour", HighlightPalette.BLUE.colorValue, group.color)
        }
    }

    @Test
    @TestId("ANN-70")
    fun theStyleButtonSwitchesTheSwatchesAndIsRemembered() {
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            startSelectionOnNormalPage()
            AnnotationCard.awaitShown()
            assertEquals(
                "a fresh install starts in highlight style",
                string(R.string.annotation_style_highlight),
                AnnotationCard.buttonDescription(R.id.textSelectionStyleButton),
            )

            AnnotationCard.tapButton(R.id.textSelectionStyleButton)

            assertEquals(
                "the style button now shows underline",
                string(R.string.annotation_style_underline),
                AnnotationCard.buttonDescription(R.id.textSelectionStyleButton),
            )
            assertEquals(
                "every swatch now names the underline it writes",
                HighlightPalette.defaultSelection.map(::underlineDescriptionOf),
                AnnotationCard.swatchDescriptions(),
            )
            assertTrue("the style is stored for the next selection", Preferences(SettingsSeeder.preferences).getUnderlineStyle())
            AnnotationJournalFile.assertStaysAbsent(journal)
        }
    }

    @Test
    @TestId("ANN-71")
    fun switchingTheStyleOfAnExistingHighlightKeepsItsColourAndNote() {
        openReader(AnnotationFixtures.MJ_AUTHORED) { _, _ ->
            val journal = journal()
            val before = AnnotationDump.requireHighlightGroup(0, AnnotationFixtures.SINGLE_LINE_GROUP)
            assertFalse("the fixture highlight starts as a highlight", before.underline)

            tapPdfRect(AnnotationFixtures.singleLineRect)
            AnnotationCard.awaitShown()
            AnnotationCard.tapButton(R.id.textSelectionStyleButton)

            val line = AnnotationJournalFile.awaitLineCount(journal, 1).single()
            assertEquals("the journalled operation", AnnotationJournalFile.OP_SET_STYLE, line.op)
            assertEquals("the journalled group", AnnotationFixtures.SINGLE_LINE_GROUP, line.group)
            assertEquals("the journalled style", true, line.underline)

            val after = AnnotationDump.awaitHighlightGroup(0, AnnotationFixtures.SINGLE_LINE_GROUP) { it.underline }
            assertEquals("the colour survives the switch", before.color, after.color)
            assertEquals("the note survives the switch", before.note, after.note)
            assertEquals("the quote survives the switch", before.quote, after.quote)
            assertEquals("every rectangle survives the switch", before.rects, after.rects)
            assertTrue("the card stays open on the switched mark", AnnotationCard.isShown())
            assertEquals(
                "the style button follows the switched mark",
                string(R.string.annotation_style_underline),
                AnnotationCard.buttonDescription(R.id.textSelectionStyleButton),
            )
            assertFalse(
                "switching one mark must leave the style for new marks unchanged",
                Preferences(SettingsSeeder.preferences).getUnderlineStyle(),
            )
        }
    }

    @Test
    @TestId("ANN-72")
    fun switchingTwiceRecordsBothStylesInOrder() {
        openReader(AnnotationFixtures.MJ_AUTHORED) { _, _ ->
            val journal = journal()

            tapPdfRect(AnnotationFixtures.singleLineRect)
            AnnotationCard.awaitShown()
            AnnotationCard.tapButton(R.id.textSelectionStyleButton)
            AnnotationJournalFile.awaitLineCount(journal, 1)
            AnnotationCard.tapButton(R.id.textSelectionStyleButton)

            val lines = AnnotationJournalFile.awaitLineCount(journal, 2)
            assertEquals(
                "both edits are style switches",
                listOf(AnnotationJournalFile.OP_SET_STYLE, AnnotationJournalFile.OP_SET_STYLE),
                lines.map { it.op },
            )
            assertEquals("the styles are journalled in order", listOf(true, false), lines.map { it.underline })
            AnnotationDump.awaitHighlightGroup(0, AnnotationFixtures.SINGLE_LINE_GROUP) { !it.underline }
        }
    }

    @Test
    @TestId("ANN-73")
    fun aNoteOnABareSelectionInUnderlineStyleCreatesAGrayUnderline() {
        SettingsSeeder.seed(Preferences.underlineStyleKey, true)
        openReader(AnnotationFixtures.NORMAL) { _, _ ->
            val journal = journal()

            findSelectionPointOnNormalPage()
            AnnotationCard.tapButton(R.id.textSelectionNoteButton)
            AnnotationDialogs.awaitTitle(string(R.string.note))
            AnnotationDialogs.typeIntoEditor(NOTE_TEXT)
            AnnotationDialogs.pressPositive()

            val lines = AnnotationJournalFile.awaitLineCount(journal, 2)
            assertEquals(
                "the note is anchored by an add followed by a setNote",
                listOf(AnnotationJournalFile.OP_ADD, AnnotationJournalFile.OP_SET_NOTE),
                lines.map { it.op },
            )
            assertEquals("the anchor follows the underline style", true, lines[0].underline)
            assertEquals("the anchor uses the reserved note colour", HighlightPalette.GRAY.colorValue, lines[0].color)

            val group = AnnotationDump.awaitHighlightGroups(0, 1).single()
            assertTrue("the anchor is an underline", group.underline)
            assertEquals("the anchor carries the note", NOTE_TEXT, group.note)
        }
    }

    @Test
    @TestId("ANN-74")
    fun aThirdPartyHighlightOffersNoStyleSwitch() {
        openReader(AnnotationFixtures.FOREIGN) { _, _ ->
            tapPdfRect(AnnotationFixtures.foreignRect)

            AnnotationCard.awaitShown()
            assertFalse(
                "a mark written by another app cannot be switched, so the style button is hidden",
                AnnotationCard.isButtonShown(R.id.textSelectionStyleButton),
            )
            assertTrue(
                "the card still offers delete",
                AnnotationCard.isButtonShown(R.id.textSelectionDeleteHighlightButton),
            )
            AnnotationJournalFile.assertStaysAbsent(journal())
        }
    }

    @Test
    @TestId("ANN-89")
    fun switchingAHighlightWithoutThePaletteKeyToUnderlineAndBackKeepsItsColour() {
        openReader(AnnotationFixtures.WITHOUT_PALETTE_KEY) { _, _ ->
            val journal = journal()
            val before = AnnotationDump.requireHighlightGroup(0, AnnotationFixtures.KEYLESS_HIGHLIGHT_GROUP)
            assertFalse("the fixture mark starts as a highlight", before.underline)
            assertEquals("the highlight reads its colour from C", HighlightPalette.ORANGE.colorValue, before.color)

            tapPdfRect(AnnotationFixtures.keylessHighlightRect)
            AnnotationCard.awaitShown()
            AnnotationCard.tapButton(R.id.textSelectionStyleButton)
            AnnotationJournalFile.awaitLineCount(journal, 1)

            val underline = AnnotationDump.awaitHighlightGroup(0, AnnotationFixtures.KEYLESS_HIGHLIGHT_GROUP) { it.underline }
            assertEquals("the underline keeps the palette colour, not its ink", HighlightPalette.ORANGE.colorValue, underline.color)

            AnnotationCard.tapButton(R.id.textSelectionStyleButton)
            AnnotationJournalFile.awaitLineCount(journal, 2)

            val highlight = AnnotationDump.awaitHighlightGroup(0, AnnotationFixtures.KEYLESS_HIGHLIGHT_GROUP) { !it.underline }
            assertEquals("the highlight switched back keeps the palette colour", HighlightPalette.ORANGE.colorValue, highlight.color)
        }
    }

    @Test
    @TestId("ANN-90")
    fun anUnderlineThatLostThePaletteKeyReadsItsPaletteColourFromItsInk() {
        openReader(AnnotationFixtures.WITHOUT_PALETTE_KEY) { _, _ ->
            val journal = journal()
            val before = AnnotationDump.requireHighlightGroup(0, AnnotationFixtures.KEYLESS_UNDERLINE_GROUP)
            assertTrue("the fixture mark starts as an underline", before.underline)
            assertEquals("the ink in C is read back as its palette colour", HighlightPalette.YELLOW.colorValue, before.color)

            tapPdfRect(AnnotationFixtures.keylessUnderlineRect)
            AnnotationCard.awaitShown()
            AnnotationCard.tapButton(R.id.textSelectionStyleButton)
            AnnotationJournalFile.awaitLineCount(journal, 1)

            val highlight = AnnotationDump.awaitHighlightGroup(0, AnnotationFixtures.KEYLESS_UNDERLINE_GROUP) { !it.underline }
            assertEquals("the highlight takes the palette colour, not the ink", HighlightPalette.YELLOW.colorValue, highlight.color)
        }
    }

    private fun underlineDescriptionOf(palette: HighlightPalette): String =
        TestEnvironment.targetContext.getString(
            R.string.underline_color,
            TestEnvironment.targetContext.getString(palette.nameRes),
        )

    private fun string(resId: Int): String = TestEnvironment.targetContext.getString(resId)

    private companion object {
        const val NOTE_TEXT = "underline anchor note"
    }
}
