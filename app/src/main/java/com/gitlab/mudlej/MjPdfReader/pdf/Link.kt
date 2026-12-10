// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import android.graphics.RectF

data class Link(
    val text: String,
    val url: String,
    val pageNumber: Int,
    val bounds: RectF? = null,
)