// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Menu
import androidx.appcompat.view.menu.MenuBuilder
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.color.MaterialColors

@SuppressLint("RestrictedApi")
fun Menu.showOptionalIcons(context: Context? = null) {
    if (this is MenuBuilder) {
        setOptionalIconsVisible(true)
    }
    context?.let(::tintIcons)
}

fun Menu.tintIcons(context: Context) {
    val color = MaterialColors.getColor(context, R.attr.colorOnSurface, 0)
    for (index in 0 until size()) {
        getItem(index).icon?.mutate()?.setTint(color)
    }
}

fun configureSearchIcon(menu: Menu, show: Boolean) {
    val searchItem = menu.findItem(R.id.search_in_search_activity)
    searchItem?.isVisible = show
}

fun copyToClipboard(activity: Activity, label: String, text: String) {
    val clipboard: ClipboardManager = activity.getSystemService(Context.CLIPBOARD_SERVICE)
            as ClipboardManager
    val clip: ClipData = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
}

fun Int.divideToPercent(divideTo: Int): Int {
    return if (divideTo == 0) 0
    else ((this / divideTo.toDouble()) * 100).toInt()
}
