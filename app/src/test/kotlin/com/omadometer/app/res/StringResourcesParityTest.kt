package com.omadometer.app.res

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StringResourcesParityTest {

    private fun resolveResDir(): File {
        val direct = File("src/main/res")
        if (direct.isDirectory) return direct
        val nested = File("app/src/main/res")
        if (nested.isDirectory) return nested
        error("Could not locate app/src/main/res from working dir ${File("").absolutePath}")
    }

    private fun extractPlaceholders(text: String): List<String> {
        val tokenRegex = Regex("""%(?:\d+\$)?[sd%]""")
        return tokenRegex.findAll(text).map { it.value }.sorted().toList()
    }

    private fun parseStringsXml(file: File): Pair<Map<String, String>, Map<String, Map<String, String>>> {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(file)
        doc.documentElement.normalize()

        val strings = linkedMapOf<String, String>()
        val stringNodes = doc.getElementsByTagName("string")
        for (i in 0 until stringNodes.length) {
            val el = stringNodes.item(i) as Element
            val name = el.getAttribute("name")
            strings[name] = el.textContent
        }

        val plurals = linkedMapOf<String, Map<String, String>>()
        val pluralNodes = doc.getElementsByTagName("plurals")
        for (i in 0 until pluralNodes.length) {
            val el = pluralNodes.item(i) as Element
            val name = el.getAttribute("name")
            val itemMap = linkedMapOf<String, String>()
            val items = el.getElementsByTagName("item")
            for (j in 0 until items.length) {
                val itemEl = items.item(j) as Element
                itemMap[itemEl.getAttribute("quantity")] = itemEl.textContent
            }
            plurals[name] = itemMap
        }
        return strings to plurals
    }

    @Test
    fun allTwelveLocales_haveValidXmlZeroEmDashesAndFullKeyPlaceholderParity() {
        val resDir = resolveResDir()
        assertFalse(
            "Do not create values-he alongside values-iw (causes duplicate resources in AAPT2)",
            File(resDir, "values-he").exists()
        )

        val expectedDirs = listOf(
            "values",
            "values-iw",
            "values-ar",
            "values-es",
            "values-pt-rBR",
            "values-de",
            "values-fr",
            "values-ru",
            "values-it",
            "values-ja",
            "values-ko",
            "values-zh-rCN"
        )

        val baseFile = File(resDir, "values/strings.xml")
        assertTrue("Missing base strings.xml at ${baseFile.absolutePath}", baseFile.isFile)
        val (baseStrings, basePlurals) = parseStringsXml(baseFile)
        assertTrue("Expected >500 base strings", baseStrings.size > 500)
        assertTrue("Expected >=6 base plurals", basePlurals.size >= 6)

        for (dirName in expectedDirs) {
            val file = File(resDir, "$dirName/strings.xml")
            assertTrue("Missing $dirName/strings.xml", file.isFile)
            val rawText = file.readText(Charsets.UTF_8)
            assertFalse(
                "Found forbidden em dash (\\u2014) in $dirName/strings.xml",
                rawText.contains('\u2014')
            )

            val (strings, plurals) = parseStringsXml(file)
            assertEquals("String key set mismatch in $dirName", baseStrings.keys, strings.keys)
            assertEquals("Plurals key set mismatch in $dirName", basePlurals.keys, plurals.keys)

            for ((key, baseVal) in baseStrings) {
                val localizedVal = strings[key].orEmpty()
                assertTrue("Blank string '$key' in $dirName", localizedVal.isNotBlank())
                assertEquals(
                    "Placeholder mismatch for '$key' in $dirName",
                    extractPlaceholders(baseVal),
                    extractPlaceholders(localizedVal)
                )
            }

            for ((key, baseItems) in basePlurals) {
                val locItems = plurals[key].orEmpty()
                assertTrue("Missing 'other' quantity for plural '$key' in $dirName", locItems.containsKey("other"))
                val expectedPlaceholders = extractPlaceholders(baseItems["other"].orEmpty())
                for ((qty, valText) in locItems) {
                    assertTrue("Blank plural item '$key[$qty]' in $dirName", valText.isNotBlank())
                    assertEquals(
                        "Placeholder mismatch for plural '$key[$qty]' in $dirName",
                        expectedPlaceholders,
                        extractPlaceholders(valText)
                    )
                }
            }
        }
    }
}
