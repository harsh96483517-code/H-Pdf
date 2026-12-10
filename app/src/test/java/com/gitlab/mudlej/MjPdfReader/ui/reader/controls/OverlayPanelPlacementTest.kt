// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPanelPlacementTest {

    @Test
    fun withoutASearchBarAtTheTopThePanelKeepsItsUsualMargin() {
        assertEquals(
            "no search bar at the top means the panel stays where it always was",
            70,
            OverlayPanelPlacement.topMargin(baseTopMargin = 70, cutoutClearance = 0, searchBarBottomInParent = 0, gap = 44),
        )
    }

    @Test
    fun aSearchBarAtTheTopPushesThePanelBelowItSoExitFullscreenStaysReachable() {
        assertEquals(
            "the panel must start one gap below the bar that ends at 192 px",
            192 + 44,
            OverlayPanelPlacement.topMargin(baseTopMargin = 70, cutoutClearance = 0, searchBarBottomInParent = 192, gap = 44),
        )
    }

    @Test
    fun aDeeperCutoutClearanceStillWins() {
        assertEquals(
            "a cutout reaching further down than the bar decides the margin",
            300,
            OverlayPanelPlacement.topMargin(baseTopMargin = 70, cutoutClearance = 300, searchBarBottomInParent = 192, gap = 44),
        )
    }

    @Test
    fun aBarThatEndsAboveTheUsualMarginDoesNotMoveThePanelUp() {
        assertEquals(
            "the panel never moves above its usual margin",
            70,
            OverlayPanelPlacement.topMargin(baseTopMargin = 70, cutoutClearance = 0, searchBarBottomInParent = 10, gap = 44),
        )
    }

    @Test
    fun aCutoutInsideAnEdgeToEdgeParentIsClearedByItsFullDepth() {
        assertEquals(
            "a parent starting at the window top must clear the whole 118 px cutout plus the gap",
            118 + 22,
            OverlayPanelPlacement.cutoutClearance(cutoutBottomInWindow = 118, parentTopInWindow = 0, gap = 22),
        )
    }

    @Test
    fun aParentAlreadyPushedBelowTheCutoutOnlyAddsTheGap() {
        assertEquals(
            "a parent that starts below the cutout must not clear it a second time",
            22,
            OverlayPanelPlacement.cutoutClearance(cutoutBottomInWindow = 118, parentTopInWindow = 118, gap = 22),
        )
    }
}
