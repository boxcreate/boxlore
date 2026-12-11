package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.R as CatalogR
import cx.aswin.boxlore.core.catalog.content.SectionRowStrings
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every title key the server's default schedule sends resolves in all five app languages through
 * explicit tables ([HomeHeaderStrings] for headers, [SectionRowStrings] for rows), which release
 * builds keep when they shrink resources. Together the tables name exactly the server's list.
 */
class HomeSectionStringsTest {
    /** The title keys the server may send, from its contract file (`app-contract.json`, copied from the server). */
    private val fixtureKeys: Set<String> by lazy {
        val text = requireNotNull(javaClass.classLoader?.getResource("fixtures/home_section/app-contract.json")).readText()
        Json.parseToJsonElement(text).jsonObject.getValue("stringKeys").jsonArray.map { it.jsonPrimitive.content }.toSet()
    }

    @Test
    fun `the app's two tables together name exactly the keys the server sends`() {
        assertEquals(fixtureKeys, HomeHeaderStrings.byKey.keys + SectionRowStrings.byKey.keys)
    }

    @Test
    fun `every header key names its string and is translated in all five languages`() {
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        HomeHeaderStrings.byKey.forEach { (key, res) -> assertEquals(key, names[res]) }
        LOCALES.forEach { folder ->
            val defined = strings(File("src/main/res/$folder/strings_feed.xml")).keys
            assertTrue(defined.containsAll(HomeHeaderStrings.byKey.keys), "$folder lacks ${HomeHeaderStrings.byKey.keys - defined}")
        }
    }

    @Test
    fun `German shows Feierabend over the evening rows, not the English fallback`() {
        val headerName = R.string::class.java.fields.single { it.getInt(null) == HomeHeaderStrings.forKey("home_greeting_evening_title") }.name
        assertEquals("Feierabend", strings(File("src/main/res/values-de/strings_feed.xml"))[headerName])
        val rowName = CatalogR.string::class.java.fields.single { it.getInt(null) == SectionRowStrings.forKey("mood_comedy_gold_title") }.name
        assertEquals("Was zum Lachen", strings(File("../../core/catalog/src/main/res/values-de/strings_moods.xml"))[rowName])
    }

    private fun strings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
    }

    private companion object {
        val LOCALES = listOf("values", "values-de", "values-es", "values-fr", "values-pt-rBR")
    }
}
