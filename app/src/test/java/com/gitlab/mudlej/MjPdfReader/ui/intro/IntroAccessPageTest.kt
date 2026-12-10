// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.intro

import com.gitlab.mudlej.MjPdfReader.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroAccessPageTest {
    @Test
    fun theAccessPageShowsTheButtonWithoutAccess() {
        val state = IntroAccessPage.state(hasAccess = false)

        assertTrue("Without access the user must be offered the access action", state.buttonVisible)
        assertFalse("Without access the page must not claim access is allowed", state.stateVisible)
    }

    @Test
    fun theAccessPageShowsTheGrantedStateWithAccess() {
        val state = IntroAccessPage.state(hasAccess = true)

        assertFalse("Granted access must hide the redundant access action", state.buttonVisible)
        assertTrue("Granted access must be acknowledged on the page", state.stateVisible)
    }

    @Test
    fun leavingTheAccessPageWithoutAccessNeedsConfirmation() {
        assertTrue(
            "Leaving the access page without access must ask the user first",
            IntroAccessPage.leavingNeedsConfirmation(IntroAccessPage.INDEX, hasAccess = false),
        )
    }

    @Test
    fun leavingTheAccessPageWithAccessNeedsNoConfirmation() {
        assertFalse(
            "With access granted the access page must let the user move on",
            IntroAccessPage.leavingNeedsConfirmation(IntroAccessPage.INDEX, hasAccess = true),
        )
    }

    @Test
    fun leavingAnyOtherPageNeedsNoConfirmation() {
        val others = introPages().indices.filter { it != IntroAccessPage.INDEX }

        assertEquals(
            "Only the access page may ask before the user moves on",
            emptyList<Int>(),
            others.filter { IntroAccessPage.leavingNeedsConfirmation(it, hasAccess = false) },
        )
    }

    @Test
    fun theAccessPageIsSecondInTheFivePageIntro() {
        val pages = introPages()

        assertEquals("The intro must keep all five pages in order for first run and replay", listOf(
            R.string.intro_welcome_title,
            R.string.intro_access_title,
            R.string.intro_reading_title,
            R.string.intro_annotate_title,
            R.string.intro_custom_title,
        ), pages.map { it.titleRes })
        assertEquals("The rebind index must identify the second page", 1, IntroAccessPage.INDEX)
        val action = pages[IntroAccessPage.INDEX].action
        assertEquals("The access page offers the Allow access label", R.string.intro_access_allow, action?.buttonLabelRes)
        assertEquals("The access page confirms Access allowed", R.string.intro_access_allowed, action?.grantedLabelRes)
        assertEquals("Only the access page offers a permission action", listOf(IntroAccessPage.INDEX),
            pages.indices.filter { pages[it].action?.kind == IntroActionKind.FILE_ACCESS })
    }

    @Test
    fun theLastPageOffersTheThemePicker() {
        val pages = introPages()

        assertEquals("Only the Make it yours page offers the theme picker", listOf(pages.lastIndex),
            pages.indices.filter { pages[it].action?.kind == IntroActionKind.COLOR_THEME })
        assertEquals("The theme button reads Pick a theme", R.string.intro_custom_pick_theme,
            pages.last().action?.buttonLabelRes)
        assertEquals("Picking a theme has no granted state", 0, pages.last().action?.grantedLabelRes)
    }

    @Test
    fun skipIsHiddenOnTheFirstTwoPagesWithoutAccess() {
        val last = introPages().lastIndex

        assertEquals("Without access Skip must stay hidden until the access page is passed",
            listOf(false, false, true, true, false),
            (0..last).map { IntroAccessPage.skipVisible(it, last, hasAccess = false) })
    }

    @Test
    fun skipShowsOnEveryPageButTheLastWithAccess() {
        val last = introPages().lastIndex

        assertEquals("With access Skip must show everywhere except the last page",
            listOf(true, true, true, true, false),
            (0..last).map { IntroAccessPage.skipVisible(it, last, hasAccess = true) })
    }
}
