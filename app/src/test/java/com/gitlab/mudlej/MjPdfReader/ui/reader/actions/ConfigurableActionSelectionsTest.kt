// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigurableActionSelectionsTest {

    @Test
    fun savedOverlayOrderMovesExitFirstAndAppendsMissingDefaults() {
        val saved = listOf("toggle_labels", "exit_fullscreen", "bogus")
        val expected = listOf("exit_fullscreen", "toggle_labels") +
            ConfigurableAction.defaultFullScreenOverlayOrder.map { it.id }
                .filterNot { it in setOf("exit_fullscreen", "toggle_labels") }

        assertEquals(expected, orderedFullScreenOverlayActionIds(saved))
    }

    @Test
    fun bottomBarRejectsExitFullscreenInSelectionsAndOrder() {
        assertEquals(setOf("search"), selectedBottomBarActionIds(setOf("exit_fullscreen", "search")))
        assertEquals(
            ConfigurableAction.defaultBottomBarOrder.map { it.id },
            orderedBottomBarActionIds(listOf("exit_fullscreen")),
        )
    }

    @Test
    fun overlayAlwaysSelectsExitFullscreenAndRejectsUnsupportedActions() {
        assertEquals(setOf("exit_fullscreen"), selectedFullScreenOverlayActionIds(emptySet()))
        assertEquals(
            setOf("exit_fullscreen", "search"),
            selectedFullScreenOverlayActionIds(setOf("search", "settings", "bogus", "none")),
        )
    }

    @Test
    fun bottomBarFilteringPreservesAllowedOrderAndDuplicates() {
        assertEquals(
            listOf("settings", "search", "settings", "table_of_contents"),
            filteredBottomBarActionIds(
                listOf(
                    "settings", "bogus", "exit_fullscreen", "search",
                    "brightness", "settings", "none", "table_of_contents",
                ),
            ),
        )
    }

    @Test
    fun emptySavedOrdersUseTheSurfaceDefaults() {
        assertEquals(
            ConfigurableAction.defaultFullScreenOverlayOrder.map { it.id },
            orderedFullScreenOverlayActionIds(emptyList()),
        )
        assertEquals(
            ConfigurableAction.defaultBottomBarOrder.map { it.id },
            orderedBottomBarActionIds(emptyList()),
        )
    }

    @Test
    fun savedDefaultOrdersKeepTheirOrderWithoutDuplicates() {
        val overlayDefaults = ConfigurableAction.defaultFullScreenOverlayOrder.map { it.id }
        val bottomBarDefaults = ConfigurableAction.defaultBottomBarOrder.map { it.id }

        assertEquals(overlayDefaults, orderedFullScreenOverlayActionIds(overlayDefaults))
        assertEquals(bottomBarDefaults, orderedBottomBarActionIds(bottomBarDefaults))
    }

    @Test
    fun savedBottomBarOrderKeepsFirstOccurrencesAndAppendsMissingDefaults() {
        val saved = listOf("settings", "search", "settings", "bogus")
        val expected = listOf("settings", "search") +
            ConfigurableAction.defaultBottomBarOrder.map { it.id }
                .filterNot { it in setOf("settings", "search") }

        assertEquals(expected, orderedBottomBarActionIds(saved))
    }

    @Test
    fun selectedOverlayActionsKeepExitFirstAndFollowMergedOrder() {
        assertEquals(
            listOf(ConfigurableAction.EXIT_FULLSCREEN, ConfigurableAction.TOGGLE_LABELS, ConfigurableAction.SEARCH),
            orderedSelectedFullScreenOverlayActions(
                setOf("search", "toggle_labels", "settings", "bogus"),
                listOf("toggle_labels", "rotate", "bogus"),
            ),
        )
    }

    @Test
    fun shortMenuDefaultsAreTheTwelveTilesInTheirFormerOrder() {
        assertEquals(
            listOf(
                "search", "go_to_page", "table_of_contents", "switch_theme", "bookmark_page", "user_bookmarks",
                "user_highlights", "user_notes", "add_signature", "text_mode", "share", "settings",
            ),
            orderedSelectedReaderMenuQuickActions(
                ConfigurableAction.defaultReaderMenuQuickActionIds,
                ConfigurableAction.defaultReaderMenuQuickOrder.map { it.id },
            ).map { it.id },
        )
    }

    @Test
    fun shortMenuCandidatesAreTheFullMenuPlainActionsInFullMenuOrder() {
        assertEquals(
            listOf(
                "search", "go_to_page", "table_of_contents", "bookmark_page", "user_bookmarks", "user_highlights",
                "user_notes", "switch_theme", "crop_margins", "text_mode", "fullscreen", "reading_direction",
                "screenshot", "extract_text", "links_in_file", "add_signature", "add_note", "open_local",
                "open_online", "reload", "file_metadata", "share", "save_copy", "print", "add_to_home_screen",
                "incognito", "settings", "about",
            ),
            ConfigurableAction.readerMenuQuickActions.map { it.id },
        )
    }

    @Test
    fun shortMenuDefaultOrderListsEveryCandidateOnceWithDefaultsFirst() {
        val order = ConfigurableAction.defaultReaderMenuQuickOrder

        assertEquals(ConfigurableAction.readerMenuQuickActions.toSet(), order.toSet())
        assertEquals(order.size, order.distinct().size)
        assertEquals(ConfigurableAction.defaultReaderMenuQuickSelectedActions, order.take(12))
    }

    @Test
    fun emptySavedShortMenuOrderUsesTheDefaultOrder() {
        assertEquals(
            ConfigurableAction.defaultReaderMenuQuickOrder.map { it.id },
            orderedReaderMenuQuickActionIds(emptyList()),
        )
    }

    @Test
    fun savedShortMenuOrderKeepsFirstOccurrencesDropsUnknownIdsAndAppendsMissingDefaults() {
        val saved = listOf("about", "search", "about", "bogus", "nav_history", "exit_fullscreen", "none")
        val expected = listOf("about", "search") +
            ConfigurableAction.defaultReaderMenuQuickOrder.map { it.id }
                .filterNot { it in setOf("about", "search") }

        assertEquals(expected, orderedReaderMenuQuickActionIds(saved))
    }

    @Test
    fun shortMenuSelectionDropsUnknownAndFullMenuOnlyIds() {
        assertEquals(
            setOf("search", "about"),
            selectedReaderMenuQuickActionIds(
                setOf("search", "about", "bogus", "nav_history", "exit_fullscreen", "brightness", "none"),
            ),
        )
    }

    @Test
    fun selectedReaderMenuActionsFollowTheSavedOrder() {
        assertEquals(
            listOf(ConfigurableAction.ABOUT, ConfigurableAction.SHARE, ConfigurableAction.SEARCH),
            orderedSelectedReaderMenuQuickActions(
                setOf("search", "share", "about", "bogus"),
                listOf("about", "share", "rotate", "bogus"),
            ),
        )
    }

    @Test
    fun emptyShortMenuSelectionHasNoActions() {
        assertEquals(
            emptyList<ConfigurableAction>(),
            orderedSelectedReaderMenuQuickActions(emptySet(), ConfigurableAction.defaultReaderMenuQuickOrder.map { it.id }),
        )
    }

    @Test
    fun selectedBottomBarActionsFollowMergedOrderAndExcludeExitFullscreen() {
        assertEquals(
            listOf(ConfigurableAction.SETTINGS, ConfigurableAction.SEARCH),
            orderedSelectedBottomBarActions(
                setOf("search", "exit_fullscreen", "settings", "bogus"),
                listOf("settings", "rotate", "exit_fullscreen", "bogus"),
            ),
        )
    }
}
