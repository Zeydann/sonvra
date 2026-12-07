package app.sonvra

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * English is the source of truth; Indonesian must stay in step. A missing
 * translation silently falls back to English on device, so the build catches
 * the drift here instead.
 */
class StringResourceParityTest {

    private val english: Map<String, String> = read("values")
    private val indonesian: Map<String, String> = read("values-in")

    @Test
    fun bothLocalesDeclareTheSameStrings() {
        assertEquals(english.keys.sorted(), indonesian.keys.sorted())
    }

    @Test
    fun translatedStringsKeepTheSameFormatArguments() {
        val mismatched = english.keys
            .filter { it in indonesian }
            .filter { placeholders(english.getValue(it)) != placeholders(indonesian.getValue(it)) }
        assertTrue("format arguments differ in $mismatched", mismatched.isEmpty())
    }

    @Test
    fun pluralsKeepTheSharedQuantities() {
        val englishPlurals = readPlurals("values")
        val indonesianPlurals = readPlurals("values-in")
        assertEquals(englishPlurals.keys.sorted(), indonesianPlurals.keys.sorted())
        indonesianPlurals.forEach { (name, quantities) ->
            // Indonesian has no one/other distinction, so it may omit "one";
            // every quantity it does declare must exist in English and both
            // locales must answer the generic "other" case.
            assertTrue("missing other for $name", "other" in quantities)
            assertTrue(
                "unknown quantity for $name",
                englishPlurals.getValue(name).containsAll(quantities),
            )
        }
    }

    private fun read(qualifier: String): Map<String, String> {
        val document = document(qualifier)
        val nodes = document.getElementsByTagName("string")
        return buildMap {
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as Element
                put(element.getAttribute("name"), element.textContent)
            }
        }
    }

    private fun readPlurals(qualifier: String): Map<String, List<String>> {
        val document = document(qualifier)
        val nodes = document.getElementsByTagName("plurals")
        return buildMap {
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as Element
                val items = element.getElementsByTagName("item")
                put(
                    element.getAttribute("name"),
                    (0 until items.length).map { items.item(it).let { item -> (item as Element).getAttribute("quantity") } },
                )
            }
        }
    }

    private fun document(qualifier: String) = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(resourceFile("$qualifier/strings.xml"))

    private fun resourceFile(relative: String): File {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "src/main/res/$relative")
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        error("Could not find src/main/res/$relative above ${System.getProperty("user.dir")}")
    }

    /**
     * Positional and bare markers are compared separately: `%1$s` must keep its
     * index, while a bare `%d` only has to appear the same number of times.
     */
    private fun placeholders(text: String): List<String> {
        val withoutEscapedPercent = text.replace("%%", "")
        val positional = Regex("""%(\d+)\$[a-zA-Z]""")
            .findAll(withoutEscapedPercent)
            .map { "positional:${it.groupValues[1]}" }
            .toList()
        val bare = Regex("""%[a-zA-Z]""")
            .findAll(withoutEscapedPercent)
            .map { "bare:${it.value.last()}" }
            .toList()
        return (positional + bare).sorted()
    }
}
