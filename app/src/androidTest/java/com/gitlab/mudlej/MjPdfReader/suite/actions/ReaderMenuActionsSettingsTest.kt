// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.actions

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class ReaderMenuActionsSettingsTest {

    private val suite = SuiteRules.standard()
    private val cleanup = ActionsCleanupRule.forFixtures(ActionsFixtures.NORMAL)

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(suite).around(cleanup)

    private val act = ActionsRobot()
    private val dialog = act.actionsDialog

    @Test
    @TestId("ACT-61")
    fun hidingAnActionInReaderMenuActionsRemovesItsTileFromTheShortMenu() {
        openReaderMenuActionsDialog {
            ActionSelectionDialog.setChecked(row(ConfigurableAction.SHARE), false)
            ActionSelectionDialog.apply()
            ActionSelectionDialog.awaitDismissed()
        }

        assertEquals(
            "the stored selection is the shipped one without Share",
            ConfigurableAction.defaultReaderMenuQuickActionIds - ConfigurableAction.SHARE.id,
            ActionsPreferences.readerMenuQuickActionIds(),
        )

        act.openReader {
            dialog.open(expand = false)

            assertEquals(
                "the short menu keeps the other eleven tiles in order and drops Share",
                defaultShortMenuTiles() - ActionLabels.of(ConfigurableAction.SHARE),
                dialog.tileLabels(),
            )
            assertTrue("the short menu still offers More", dialog.hasMoreButton())

            dialog.expand()
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.SHARE))
        }
    }

    @Test
    @TestId("ACT-62")
    fun draggingARowInReaderMenuActionsReordersTheShortMenuTiles() {
        openReaderMenuActionsDialog {
            ActionSelectionDialog.dragRowToTop(row(ConfigurableAction.USER_HIGHLIGHTS))
            assertEquals(
                "the dragged row must come to rest at the top of the list",
                row(ConfigurableAction.USER_HIGHLIGHTS),
                ActionSelectionDialog.firstVisibleRow().label,
            )
            ActionSelectionDialog.apply()
            ActionSelectionDialog.awaitDismissed()
        }

        ActionsPreferences.awaitOrderStartsWith(
            Preferences.readerMenuQuickActionOrderKey,
            listOf(ConfigurableAction.USER_HIGHLIGHTS.id),
        )

        act.openReader {
            dialog.open(expand = false)

            val highlights = ActionLabels.of(ConfigurableAction.USER_HIGHLIGHTS)
            assertEquals(
                "the short menu shows the same twelve tiles with User Highlights moved first",
                listOf(highlights) + (defaultShortMenuTiles() - highlights),
                dialog.tileLabels(),
            )
        }
    }

    @Test
    @TestId("ACT-63")
    @TestDuration(DurationCategory.SHORT)
    fun resetInReaderMenuActionsRestoresTheTwelveShippedTiles() {
        ActionsPreferences.seedReaderMenuQuickActions(
            selected = listOf(ConfigurableAction.ABOUT, ConfigurableAction.SETTINGS),
            order = listOf(ConfigurableAction.ABOUT, ConfigurableAction.PRINT, ConfigurableAction.SETTINGS),
        )

        openReaderMenuActionsDialog {
            assertEquals(
                "the seeded order puts About first before Reset",
                row(ConfigurableAction.ABOUT),
                ActionSelectionDialog.firstVisibleRow().label,
            )

            ActionSelectionDialog.reset()

            assertEquals(
                "Reset scrolls the list back to the top, so the first shipped row is the one on screen",
                row(ConfigurableAction.SEARCH),
                ActionSelectionDialog.firstVisibleRow().label,
            )

            ActionSelectionDialog.apply()
            ActionSelectionDialog.awaitDismissed()
        }

        assertEquals(
            "Reset then Apply restores exactly the shipped selection",
            ConfigurableAction.defaultReaderMenuQuickActionIds,
            ActionsPreferences.readerMenuQuickActionIds(),
        )
        ActionsPreferences.awaitOrderStartsWith(
            Preferences.readerMenuQuickActionOrderKey,
            ActionsPreferences.ids(ConfigurableAction.defaultReaderMenuQuickSelectedActions),
        )

        act.openReader {
            dialog.open(expand = false)
            assertEquals("the short menu shows the twelve shipped tiles in order", defaultShortMenuTiles(), dialog.tileLabels())
        }
    }

    @Test
    @TestId("ACT-64")
    fun hidingEveryActionInReaderMenuActionsOpensTheFullMenu() {
        openReaderMenuActionsDialog {
            ActionSelectionDialog.checkOnly(emptySet())
            ActionSelectionDialog.apply()
            ActionSelectionDialog.awaitDismissed()
        }

        assertEquals(
            "the stored selection is empty",
            emptySet<String>(),
            ActionsPreferences.readerMenuQuickActionIds(),
        )

        act.openReader {
            dialog.open(expand = false)

            assertFalse("with no short menu actions the menu opens without a More button", dialog.hasMoreButton())
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.ABOUT))
            assertEquals("the full menu shows all five groups at once", 5, dialog.sections().size)
        }
    }

    private fun openReaderMenuActionsDialog(body: () -> Unit) {
        ActivityScenario.launch<SettingsActivity>(ActionsSettings.customizeControlsIntent()).use {
            ActionsSettings.awaitResumed()
            ActionsSettings.openRow(TestEnvironment.targetString(R.string.reader_menu_actions))
            ActionSelectionDialog.awaitShown()
            body()
        }
    }

    private fun defaultShortMenuTiles(): List<String> = listOf(
        R.string.search,
        R.string.go_to_page,
        R.string.table_of_contents,
        R.string.switch_to_dark_mode,
        R.string.add_bookmark,
        R.string.bookmarks,
        R.string.user_highlights_title,
        R.string.user_notes_title,
        R.string.add_signature,
        R.string.text_mode,
        R.string.share_file,
        R.string.settings,
    ).map { ActionLabels.string(it) }

    private fun row(action: ConfigurableAction): String = ActionLabels.row(action)
}
