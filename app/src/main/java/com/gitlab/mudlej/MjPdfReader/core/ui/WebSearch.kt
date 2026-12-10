// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.WebSearchEngine

object WebSearch {

    fun open(context: Context, text: String): Boolean {
        val preferences = Preferences(PreferenceManager.getDefaultSharedPreferences(context))
        val engine = WebSearchEngine.fromId(preferences.getWebSearchEngine())
        val url = WebSearchEngine.searchUrl(engine, preferences.getWebSearchCustomUrl(), text, Uri::encode)
        if (url != null && startActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            return true
        }
        if (startActivity(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text))) {
            return true
        }
        val fallback = WebSearchEngine.searchUrl(WebSearchEngine.GOOGLE, "", text, Uri::encode) ?: return false
        return startActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(fallback)))
    }

    private fun startActivity(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
