// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class JumpBackPopupSessionTest {

    @Test
    fun firstShowIsPlainAndLaterShowsOfferHide() {
        val session = JumpBackPopupSession()
        assertEquals(JumpBackPopupShow.PLAIN, session.nextShow(enabled = true))
        assertEquals(JumpBackPopupShow.WITH_HIDE, session.nextShow(enabled = true))
        assertEquals(JumpBackPopupShow.WITH_HIDE, session.nextShow(enabled = true))
    }

    @Test
    fun hidingStopsEveryLaterShow() {
        val session = JumpBackPopupSession()
        session.nextShow(enabled = true)
        session.nextShow(enabled = true)
        session.hideForSession()
        assertEquals(JumpBackPopupShow.NONE, session.nextShow(enabled = true))
        assertEquals(JumpBackPopupShow.NONE, session.nextShow(enabled = true))
    }

    @Test
    fun disabledSettingShowsNothingAndDoesNotCount() {
        val session = JumpBackPopupSession()
        assertEquals(JumpBackPopupShow.NONE, session.nextShow(enabled = false))
        assertEquals(JumpBackPopupShow.NONE, session.nextShow(enabled = false))
        assertEquals(JumpBackPopupShow.PLAIN, session.nextShow(enabled = true))
    }
}
