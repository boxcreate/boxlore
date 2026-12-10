package cx.aswin.boxlore.core.catalog.content

import cx.aswin.boxlore.core.catalog.R
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row titles Home's section answer names resolve through [SectionRowStrings], an explicit table
 * that survives resource shrinking, to strings that exist in every app language.
 */
class SectionRowStringsTest {
    @Test
    fun `every key names the string it resolves to`() {
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        SectionRowStrings.byKey.forEach { (key, res) -> assertEquals(key, names[res]) }
        assertEquals(CuratedMoods.all.size, SectionRowStrings.byKey.size)
    }

    @Test
    fun `every row key the server's default schedule sends resolves in all five languages`() {
        val rowKeys = fixtureKeys().filter { it.startsWith("mood_") }
        assertEquals(12, rowKeys.size)
        val missing = rowKeys.filter { SectionRowStrings.forKey(it) == null }
        assertTrue("Row keys the app can't resolve: $missing", missing.isEmpty())
        LOCALES.forEach { folder ->
            val defined = stringNames(File("src/main/res/$folder/strings_moods.xml"))
            assertTrue("$folder lacks ${rowKeys - defined}", defined.containsAll(rowKeys))
        }
    }

    /** The title keys the server may send, from its contract file (`app-contract.json`, copied from the server). */
    private fun fixtureKeys(): List<String> {
        val text = requireNotNull(javaClass.classLoader?.getResource("fixtures/home_section/app-contract.json")).readText()
        return Json.parseToJsonElement(text).jsonObject.getValue("stringKeys").jsonArray.map { it.jsonPrimitive.content }
    }

    private fun stringNames(file: File): Set<String> {
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until strings.length).map { strings.item(it).attributes.getNamedItem("name").nodeValue }.toSet()
    }

    private companion object {
        val LOCALES = listOf("values", "values-de", "values-es", "values-fr", "values-pt-rBR")
    }
}
