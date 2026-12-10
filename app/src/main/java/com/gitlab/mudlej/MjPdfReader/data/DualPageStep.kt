// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

enum class DualPageStep(val dualPage: Boolean, val firstPageAlone: Boolean) {
    OFF(dualPage = false, firstPageAlone = false),
    DUAL(dualPage = true, firstPageAlone = false),
    FIRST_PAGE_ALONE(dualPage = true, firstPageAlone = true);

    fun next(): DualPageStep = when (this) {
        OFF -> DUAL
        DUAL -> FIRST_PAGE_ALONE
        FIRST_PAGE_ALONE -> OFF
    }

    companion object {
        fun of(dualPage: Boolean, firstPageAlone: Boolean): DualPageStep = when {
            !dualPage -> OFF
            firstPageAlone -> FIRST_PAGE_ALONE
            else -> DUAL
        }
    }
}

fun Preferences.getDualPageStep(): DualPageStep =
    DualPageStep.of(getDualPageMode(), getDualPageFirstPageAlone())

fun Preferences.setDualPageStep(step: DualPageStep) {
    setDualPageMode(step.dualPage)
    setDualPageFirstPageAlone(step.firstPageAlone)
}
