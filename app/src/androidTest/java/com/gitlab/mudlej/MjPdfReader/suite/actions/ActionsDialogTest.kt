// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.actions

import com.gitlab.mudlej.MjPdfReader.data.DualPageStep
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.robot.DocumentPickerRobot
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class ActionsDialogTest {

    private val suite = SuiteRules.standard()
    private val cleanup = ActionsCleanupRule.forFixtures(ActionsFixtures.NORMAL)

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(suite).around(cleanup)

    private val act = ActionsRobot()
    private val reader = act.reader()
    private val dialog = act.actionsDialog
    private val picker = DocumentPickerRobot()

    @Test
    @TestId("ACT-12")
    fun moreShowsTheWholeActionSurfaceInFiveGroups() {
        act.openReader {
            dialog.open()

            listOf(
                ConfigurableAction.OPEN_LOCAL,
                ConfigurableAction.SHARE,
                ConfigurableAction.PRINT,
                ConfigurableAction.SCREENSHOT,
                ConfigurableAction.TABLE_OF_CONTENTS,
                ConfigurableAction.SETTINGS,
                ConfigurableAction.ABOUT,
            ).forEach { action -> dialog.awaitTile(ActionLabels.of(action)) }

            dialog.awaitTile(ActionLabels.toggleBottomBar())

            assertEquals(
                "the full menu is built as five groups: Read, View, Tools, File and App",
                5,
                dialog.sections().size,
            )
        }
    }

    @Test
    @TestId("ACT-13")
    fun aTileDismissesTheDialogBeforeItsActionPutsAnythingOnScreen() {
        act.openReader {
            dialog.open()
            dialog.tap(ActionLabels.of(ConfigurableAction.FILE_METADATA))

            MetadataDialog.awaitShown()
            dialog.assertNoTile(ActionLabels.of(ConfigurableAction.FILE_METADATA))

            assertEquals(
                "the file properties dialog reports the fixture's real page count",
                ActionsFixtures.NORMAL_PAGES.toString(),
                MetadataDialog.pageCountText(),
            )
        }
    }

    @Test
    @TestId("ACT-14")
    @TestDuration(DurationCategory.NORMAL)
    fun withNothingOpenTheDialogOffersOnlyWaysToOpenSomething() {
        ActivityScenario.launch<MainActivity>(ActionsRobot.launchWithoutDocument()).use {
            picker.awaitShown()
            picker.cancel()
            act.awaitReaderWithoutDocument()

            dialog.open(expand = false)
            assertFalse("with nothing open the menu opens with every group and no More button", dialog.hasMoreButton())

            listOf(
                ConfigurableAction.OPEN_LOCAL,
                ConfigurableAction.OPEN_ONLINE,
                ConfigurableAction.SETTINGS,
                ConfigurableAction.ABOUT,
            ).forEach { action -> dialog.awaitTile(ActionLabels.of(action)) }

            listOf(
                ConfigurableAction.SCREENSHOT,
                ConfigurableAction.SHARE,
                ConfigurableAction.PRINT,
                ConfigurableAction.TABLE_OF_CONTENTS,
                ConfigurableAction.EXTRACT_TEXT,
            ).forEach { action -> dialog.assertNoTile(ActionLabels.of(action)) }

            dialog.assertNoTile(ActionLabels.toggleBottomBar())
            BottomBar.assertStaysHidden()
        }
    }

    @Test
    @TestId("ACT-15")
    fun theMenuOpensShortAndMoreRevealsEverythingElse() {
        act.openReader {
            dialog.open(expand = false)

            val quick = listOf(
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
            assertEquals("the short menu holds the twelve most used actions in order", quick, dialog.tileLabels())
            assertTrue("the short menu offers a More button", dialog.hasMoreButton())

            dialog.expand()

            assertFalse("More is gone once the menu is expanded", dialog.hasMoreButton())
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.ABOUT))
        }
    }

    @Test
    @TestId("ACT-16")
    @TestDuration(DurationCategory.NORMAL)
    fun dualPageAndReadingDirectionAreNeverBothOffered() {
        ActionsPreferences.seedBottomBar(
            selected = listOf(ConfigurableAction.DUAL_PAGE, ConfigurableAction.READING_DIRECTION),
            order = listOf(ConfigurableAction.DUAL_PAGE, ConfigurableAction.READING_DIRECTION),
        )
        SettingsSeeder.seedReadingMode(singlePage = false, horizontalScroll = false, dualPage = false)

        act.openReader {
            dialog.open()
            dialog.assertNoTile(ActionLabels.of(ConfigurableAction.READING_DIRECTION))
            dialog.dismiss()

            BottomBar.awaitLabels(listOf(ActionLabels.dualPage(DualPageStep.OFF)))
            BottomBar.assertNoLabel(ActionLabels.of(ConfigurableAction.READING_DIRECTION))
        }

        SettingsSeeder.seedReadingMode(singlePage = false, horizontalScroll = true, dualPage = false)

        act.openReader {
            dialog.open()
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.READING_DIRECTION))
            dialog.dismiss()

            BottomBar.awaitLabels(listOf(ActionLabels.of(ConfigurableAction.READING_DIRECTION)))
            DualPageStep.values().forEach { BottomBar.assertNoLabel(ActionLabels.dualPage(it)) }
        }
    }

    @Test
    @TestId("ACT-17")
    fun theToggleBottomBarTileWritesTheSamePreferenceTheSettingsScreenUses() {
        act.openReader {
            dialog.open()
            dialog.tap(ActionLabels.toggleBottomBar())

            BottomBar.awaitVisible()
            ActionsPreferences.awaitBoolean(Preferences.bottomBarEnabledKey, true)

            dialog.open()
            dialog.tap(ActionLabels.toggleBottomBar())

            BottomBar.awaitHidden()
            ActionsPreferences.awaitBoolean(Preferences.bottomBarEnabledKey, false)
        }
    }

    @Test
    @TestId("ACT-54")
    fun theActionGridStaysUsableAcrossARotationBecauseTheReaderHandlesTheChangeItself() {
        act.openReader {
            dialog.open()
            val labelsBefore = dialog.tileLabels()
            val activityBefore = act.activity()

            TestEnvironment.uiDevice.setOrientationLeft()
            reader.awaitState("the reader reports a landscape viewport") { state ->
                val width = state.viewWidth
                val height = state.viewHeight
                width != null && height != null && width > height
            }
            Await.until("the rotated actions dialog settles with its tiles measured") {
                runCatching { dialog.tileLabels().isNotEmpty() }.getOrDefault(false)
            }

            assertTrue(
                "MainActivity declares configChanges for orientation, so the same instance must answer after the turn",
                act.activity() === activityBefore,
            )
            assertTrue("the dialog must still be showing after the turn", dialog.isShown())
            assertEquals(
                "the already inflated grid must be re-measured, not rebuilt with different contents",
                labelsBefore,
                dialog.tileLabels(),
            )

            val decor = dialog.dialogDecorBounds()
            labelsBefore.forEach { label ->
                val tile = dialog.tileBounds(label)
                assertTrue(
                    "the tile \"$label\" at $tile is clipped by the dialog bounds $decor after the rotation",
                    decor.contains(tile),
                )
            }

            dialog.tap(ActionLabels.of(ConfigurableAction.GO_TO_PAGE))
            GoToPageEntry.awaitShown()
            assertEquals(
                "the go to page entry opens on the page the reader is showing, one based",
                (reader.readState().page ?: -1) + 1,
                GoToPageEntry.currentEntryPage(),
            )
        }
    }

    @Test
    @TestId("ACT-56")
    fun theDualPageActionWritesTheGlobalPreferenceUsedByTheNextDocument() {
        ActionsPreferences.seedBottomBar(
            selected = listOf(ConfigurableAction.DUAL_PAGE),
        )
        SettingsSeeder.seedReadingMode(singlePage = false, horizontalScroll = false, dualPage = false)

        ActivityScenario.launch<MainActivity>(ReaderRobot.viewIntent(ActionsFixtures.uri(ActionsFixtures.NORMAL))).use {
            act.awaitReady()
            assertEquals("the first document starts with one page per row", 1 as Int?, reader.readState().pagesPerRow)

            BottomBar.awaitLabels(listOf(ActionLabels.dualPage(DualPageStep.OFF)))
            BottomBar.tap(ActionLabels.dualPage(DualPageStep.OFF))

            ActionsPreferences.awaitBoolean(Preferences.dualPageModeKey, true)
            reader.awaitState("the first document reloads into dual-page mode") { state ->
                state.pagesPerRow == 2
            }
        }

        ActivityScenario.launch<MainActivity>(ReaderRobot.viewIntent(ActionsFixtures.uri(ActionsFixtures.EIGHT_PAGE))).use {
            val ready = act.awaitReady()
            assertEquals(
                "a different document inherits the global dual-page preference without another action",
                2 as Int?,
                ready.pagesPerRow,
            )
        }
    }

    @Test
    @TestId("ACT-59")
    fun theDualPageActionCyclesThroughDualPageFirstPageAloneAndSinglePage() {
        ActionsPreferences.seedBottomBar(
            selected = listOf(ConfigurableAction.DUAL_PAGE),
        )
        SettingsSeeder.seedReadingMode(singlePage = false, horizontalScroll = false, dualPage = false)
        SettingsSeeder.seed(Preferences.dualPageFirstPageAloneKey, false)

        act.openReader {
            BottomBar.tap(ActionLabels.dualPage(DualPageStep.OFF))
            ActionsPreferences.awaitBoolean(Preferences.dualPageModeKey, true)
            ActionsPreferences.awaitBoolean(Preferences.dualPageFirstPageAloneKey, false)
            reader.awaitState("the reader reloads with pages one and two side by side") {
                it.pagesPerRow == 2 && it.firstPageAlone == false && it.rowFirstPage == 0 && it.rowLastPage == 1
            }

            BottomBar.tap(ActionLabels.dualPage(DualPageStep.DUAL))
            ActionsPreferences.awaitBoolean(Preferences.dualPageFirstPageAloneKey, true)
            ActionsPreferences.awaitBoolean(Preferences.dualPageModeKey, true)
            reader.awaitState("the reader reloads with the first page alone") {
                it.pagesPerRow == 2 && it.firstPageAlone == true && it.rowFirstPage == 0 && it.rowLastPage == 0
            }

            BottomBar.tap(ActionLabels.dualPage(DualPageStep.FIRST_PAGE_ALONE))
            ActionsPreferences.awaitBoolean(Preferences.dualPageModeKey, false)
            ActionsPreferences.awaitBoolean(Preferences.dualPageFirstPageAloneKey, false)
            reader.awaitState("the reader reloads with one page per row") { it.pagesPerRow == 1 }
            BottomBar.awaitLabels(listOf(ActionLabels.dualPage(DualPageStep.OFF)))
        }
    }

    @Test
    @TestId("ACT-58")
    fun longPressingMoreTurnsOnTheFullMenuAndExpandsIt() {
        act.openReader {
            dialog.open(expand = false)

            dialog.turnOnAlwaysOpenFullFromMore()

            ActionsPreferences.awaitBoolean(Preferences.openFullMenuKey, true)
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.ABOUT))
            assertFalse("the menu that was open expands at once", dialog.hasMoreButton())

            dialog.dismiss()
            dialog.open(expand = false)
            assertFalse("the next open goes straight to the full menu", dialog.hasMoreButton())
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.ABOUT))
        }
    }

    @Test
    @TestId("ACT-57")
    fun alwaysOpenTheFullMenuSkipsTheShortMenu() {
        SettingsSeeder.seed(Preferences.openFullMenuKey, true)
        act.openReader {
            dialog.open(expand = false)

            assertFalse("the full menu opens without a More button", dialog.hasMoreButton())
            dialog.awaitTile(ActionLabels.of(ConfigurableAction.ABOUT))
            assertEquals("the full menu shows all five groups at once", 5, dialog.sections().size)
        }
    }
}
