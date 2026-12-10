// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.about

internal const val VERSION_3_VERSION_CODE = 57
internal const val VERSION_3_2_VERSION_CODE = 59

internal enum class WhatsNewRelease {
    VERSION_3,
    VERSION_3_2,
    CURRENT,
}

internal fun whatsNewReleaseForUpgrade(
    lastSeenVersionCode: Int,
    currentVersionCode: Int,
): WhatsNewRelease? {
    if (lastSeenVersionCode >= currentVersionCode) {
        return null
    }
    return when {
        lastSeenVersionCode < VERSION_3_VERSION_CODE -> WhatsNewRelease.VERSION_3
        lastSeenVersionCode < VERSION_3_2_VERSION_CODE -> WhatsNewRelease.VERSION_3_2
        else -> WhatsNewRelease.CURRENT
    }
}
