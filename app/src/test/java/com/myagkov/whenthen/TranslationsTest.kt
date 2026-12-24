package com.myagkov.whenthen

import com.myagkov.whenthen.data.RuleLogic
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Кожна мова має ті самі рядки й ті самі підстановки, що й англійська. */
class TranslationsTest {
    private fun strings(folder: String): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    private val english = strings("values") - "app_name"
    private val others = Language.ALL.map { it.first }.filter { it != "en" }

    @Test fun complete() = others.forEach { lang ->
        val texts = strings("values-$lang")
        assertEquals(lang, english.keys, texts.keys)
        assertEquals(lang, texts["lang"])
        english.forEach { (key, text) ->
            assertEquals("$lang $key", marks(text), marks(texts.getValue(key)))
        }
    }

    @Test fun ruleMarksAreKnown() = (listOf("values") + others.map { "values-$it" }).forEach { folder ->
        val texts = strings(folder)
        listOf("mark_device", "mark_network", "mark_place").forEach {
            assertTrue("$folder $it", texts.getValue(it) in RuleLogic.DEVICE_MARKS)
        }
        assertTrue(folder, texts.getValue("mark_time") in RuleLogic.TIME_MARKS)
    }

    private fun marks(text: String) = Regex("%\\d\\$s|%%").findAll(text).map { it.value }.sorted().toList()
}
