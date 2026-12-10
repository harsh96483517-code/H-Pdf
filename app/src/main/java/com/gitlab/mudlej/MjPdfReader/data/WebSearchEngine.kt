// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R

enum class WebSearchEngine(
    val id: String,
    @StringRes val titleRes: Int,
    val urlTemplate: String?,
) {
    SYSTEM("system", R.string.web_search_engine_system, null),
    GOOGLE("google", R.string.web_search_engine_google, "https://www.google.com/search?q={text}"),
    DUCKDUCKGO("duckduckgo", R.string.web_search_engine_duckduckgo, "https://duckduckgo.com/?q={text}"),
    BING("bing", R.string.web_search_engine_bing, "https://www.bing.com/search?q={text}"),
    STARTPAGE("startpage", R.string.web_search_engine_startpage, "https://www.startpage.com/do/search?q={text}"),
    BRAVE("brave", R.string.web_search_engine_brave, "https://search.brave.com/search?q={text}"),
    CUSTOM("custom", R.string.translation_engine_custom, null);

    companion object {
        const val textPlaceholder = "{text}"
        private const val maxTextLength = 1000

        fun fromId(id: String?): WebSearchEngine = entries.firstOrNull { it.id == id } ?: SYSTEM

        fun searchUrl(engine: WebSearchEngine, customTemplate: String, text: String, encode: (String) -> String): String? {
            val template = if (engine == CUSTOM) customTemplate.trim() else engine.urlTemplate
            if (template.isNullOrBlank() || !template.contains(textPlaceholder)) {
                return null
            }
            return template.replace(textPlaceholder, encode(text.trim().take(maxTextLength)))
        }
    }
}
