// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLEncoder

class WebSearchEngineTest {

    private val encode: (String) -> String = { URLEncoder.encode(it, "UTF-8") }

    @Test
    fun builtInEnginesPutTheEncodedTextInTheirUrl() {
        assertEquals("https://www.google.com/search?q=a+b%26c", url(WebSearchEngine.GOOGLE, "a b&c"))
        assertEquals("https://duckduckgo.com/?q=pdf", url(WebSearchEngine.DUCKDUCKGO, "pdf"))
        assertEquals("https://www.bing.com/search?q=pdf", url(WebSearchEngine.BING, "pdf"))
        assertEquals("https://www.startpage.com/do/search?q=pdf", url(WebSearchEngine.STARTPAGE, "pdf"))
        assertEquals("https://search.brave.com/search?q=pdf", url(WebSearchEngine.BRAVE, "pdf"))
    }

    @Test
    fun systemEngineHasNoUrl() {
        assertNull(url(WebSearchEngine.SYSTEM, "pdf"))
    }

    @Test
    fun customEngineUsesTheSavedTemplate() {
        assertEquals(
            "https://example.com/find?lang=en&q=pdf",
            WebSearchEngine.searchUrl(WebSearchEngine.CUSTOM, " https://example.com/find?lang=en&q={text} ", "pdf", encode),
        )
    }

    @Test
    fun customEngineWithoutPlaceholderHasNoUrl() {
        assertNull(WebSearchEngine.searchUrl(WebSearchEngine.CUSTOM, "https://example.com/", "pdf", encode))
        assertNull(WebSearchEngine.searchUrl(WebSearchEngine.CUSTOM, "", "pdf", encode))
    }

    @Test
    fun textIsTrimmedAndCappedAtOneThousandCharacters() {
        val result = url(WebSearchEngine.DUCKDUCKGO, "  " + "a".repeat(1500) + "  ")
        assertEquals("https://duckduckgo.com/?q=" + "a".repeat(1000), result)
    }

    @Test
    fun unknownIdFallsBackToSystem() {
        assertEquals(WebSearchEngine.SYSTEM, WebSearchEngine.fromId("altavista"))
        assertEquals(WebSearchEngine.SYSTEM, WebSearchEngine.fromId(null))
        assertEquals(WebSearchEngine.BRAVE, WebSearchEngine.fromId("brave"))
    }

    private fun url(engine: WebSearchEngine, text: String): String? {
        return WebSearchEngine.searchUrl(engine, "", text, encode)
    }
}
