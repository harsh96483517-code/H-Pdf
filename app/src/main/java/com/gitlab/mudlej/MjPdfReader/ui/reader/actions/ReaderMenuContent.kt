// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

data class ReaderAction(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val checked: Boolean = false,
    val onClick: () -> Unit,
)

data class ReaderMenuSection(
    @StringRes val titleRes: Int,
    val actions: List<ReaderAction>,
)

data class ReaderMenuContent(
    val sections: List<ReaderMenuSection>,
    val quickActions: List<ReaderAction>,
    val alwaysOpenFull: Boolean,
    val setAlwaysOpenFull: (Boolean) -> Unit,
)
