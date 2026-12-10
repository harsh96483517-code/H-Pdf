// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.resources

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourceQuotesTest {

    private val resDir = File("src/main/res")

    @Test
    fun noStringResourceHasAnUnescapedDoubleQuoteThatAapt2WouldStrip() {
        val files = resDir.listFiles { dir -> dir.isDirectory && dir.name.startsWith("values") }
            .orEmpty()
            .flatMap { dir -> dir.listFiles { file -> file.extension == "xml" }.orEmpty().toList() }
        assertTrue("the string resources must be found under ${resDir.absolutePath}", files.any { it.name == "strings.xml" })

        val offenders = files.sorted().flatMap { file ->
            textValues(file)
                .filter { (_, text) -> losesQuotes(text) }
                .map { (name, text) -> "${file.parentFile.name}/${file.name} $name: $text" }
        }

        assertTrue(
            "aapt2 drops these unescaped double quotes, write them as \\\" instead:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun theCheckFlagsQuotesInsideTheTextAndAllowsEscapedOrWrappingQuotes() {
        assertTrue(losesQuotes("Remove \"%1\$s\" from bookmarks?"))
        assertTrue(losesQuotes("Mostrar \"feito com MJ PDF\""))
        assertTrue(!losesQuotes("Remove \\\"%1\$s\\\" from bookmarks?"))
        assertTrue(!losesQuotes("\"%,d filtered results.\""))
        assertTrue(!losesQuotes("Made by <a href=\"https://mudlej.com\">Mudlej</a>"))
        assertTrue(!losesQuotes("„%1\$s“ aus den Lesezeichen entfernen?"))
    }

    private fun textValues(file: File): List<Pair<String, String>> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        return listOf("string", "item").flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { index ->
                val element = nodes.item(index) as Element
                val parent = element.parentNode as? Element
                val name = element.getAttribute("name").ifEmpty {
                    "${parent?.getAttribute("name")}[${element.getAttribute("quantity").ifEmpty { index.toString() }}]"
                }
                name to element.textContent
            }
        }
    }

    private fun losesQuotes(text: String): Boolean {
        val withoutMarkup = text.replace(Regex("<[^>]*>"), "")
        val quotes = Regex("""(?<!\\)"""").findAll(withoutMarkup).count()
        if (quotes == 0) return false
        val trimmed = withoutMarkup.trim()
        val wrapsWholeValue = quotes == 2 && trimmed.length > 1 && trimmed.startsWith('"') && trimmed.endsWith('"')
        return !wrapsWholeValue
    }
}
