// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

internal class JumpBackPopupSession {
    private var shownCount = 0
    private var hiddenForSession = false

    fun nextShow(enabled: Boolean): JumpBackPopupShow {
        if (!enabled || hiddenForSession) return JumpBackPopupShow.NONE
        shownCount++
        return if (shownCount >= SHOWS_BEFORE_HIDE_OFFER) JumpBackPopupShow.WITH_HIDE else JumpBackPopupShow.PLAIN
    }

    fun hideForSession() {
        hiddenForSession = true
    }

    companion object {
        const val SHOWS_BEFORE_HIDE_OFFER = 2
        val current = JumpBackPopupSession()
    }
}

internal enum class JumpBackPopupShow { NONE, PLAIN, WITH_HIDE }
