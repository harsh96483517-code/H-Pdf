// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchBarPlacementTest {

    @Test
    fun theBarClearsTheToolbarWhenTheToolbarReachesFurtherThanTheStatusBar() {
        assertEquals(
            "a bar at the top of an edge to edge window must sit below the 308 px toolbar",
            44 + 308,
            SearchBarPlacement.topMargin(baseMargin = 44, parentTopInWindow = 0, statusBarBottom = 132, appBarBottom = 308),
        )
    }

    @Test
    fun theBarClearsTheStatusBarWhenTheToolbarIsHidden() {
        assertEquals(
            "with the toolbar hidden the status bar is the only thing drawn over the bar",
            44 + 132,
            SearchBarPlacement.topMargin(baseMargin = 44, parentTopInWindow = 0, statusBarBottom = 132, appBarBottom = 0),
        )
    }

    @Test
    fun aParentThatAlreadyStartsBelowTheBarsKeepsTheBaseMargin() {
        assertEquals(
            "nothing covers a parent that starts below the bars, so only the base margin applies",
            44,
            SearchBarPlacement.topMargin(baseMargin = 44, parentTopInWindow = 400, statusBarBottom = 132, appBarBottom = 308),
        )
    }

    @Test
    fun onlyThePartOfTheBarsInsideTheParentIsAdded() {
        assertEquals(
            "a parent starting at 132 px is covered only by the toolbar part below it",
            44 + 176,
            SearchBarPlacement.topMargin(baseMargin = 44, parentTopInWindow = 132, statusBarBottom = 132, appBarBottom = 308),
        )
    }

    @Test
    fun fullscreenWithNothingDrawnOverTheTopKeepsTheBaseMargin() {
        assertEquals(
            "hidden bars leave nothing to clear",
            44,
            SearchBarPlacement.topMargin(baseMargin = 44, parentTopInWindow = 0, statusBarBottom = 0, appBarBottom = 0),
        )
    }
}
