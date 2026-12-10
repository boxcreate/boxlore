package cx.aswin.boxlore.feature.home.logic

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import cx.aswin.boxlore.core.catalog.R as CatalogR
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.network.model.HomeSectionIconDto
import cx.aswin.boxlore.core.network.model.HomeSectionResponse
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HomeEditorialIcon
import cx.aswin.boxlore.feature.home.HomeEditorialRowLayout
import cx.aswin.boxlore.feature.home.HomeOutlineIcons
import cx.aswin.boxlore.feature.home.HomeSectionLeading
import cx.aswin.boxlore.feature.home.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A section answer from boxlore's server as Home draws it: which rows show, how the header leads
 * (a known mark animates, else an icon draws still, else the closest mark), icons and outlines,
 * and titles through the app's own strings. Built from the server's own answers (fixtures copied
 * from its tests).
 */
class HomeSectionLogicTest {
    @Test
    fun `every default section draws its header mark and three rows with translated titles`() {
        val expected =
            mapOf(
                "default_morning" to ContentDaypart.MORNING,
                "default_afternoon" to ContentDaypart.AFTERNOON,
                "default_evening" to ContentDaypart.EVENING,
                "default_late_night" to ContentDaypart.LATE_NIGHT,
            )
        expected.forEach { (id, daypart) ->
            val ui = requireNotNull(HomeSectionLogic.ui(fixtureSection(id), HomeOutlineIcons::parse)) { id }
            assertEquals(HomeSectionLeading.Mark(daypart), ui.header.leading, id)
            assertNotNull(ui.header.titleRes, id)
            assertEquals(3, ui.rows.size, "$id: three rows, the reserve stays out")
            ui.rows.forEach { row ->
                assertEquals(HomeEditorialRowLayout.EPISODE_RAIL, row.layout)
                assertNotNull(row.titleRes, "${row.providerId} has the app's own title")
                assertEquals(row.providerId, row.vibeId)
            }
        }
        val evening = requireNotNull(HomeSectionLogic.ui(fixtureSection("default_evening"), HomeOutlineIcons::parse))
        assertEquals(R.string.home_greeting_evening_title, evening.header.titleRes)
        assertEquals("Evening Unwind", evening.header.titleFallback)
        assertEquals(listOf(CatalogR.string.mood_comedy_gold_title, CatalogR.string.mood_tv_film_buff_title, CatalogR.string.mood_sports_fan_title), evening.rows.map { it.titleRes })
        assertEquals(listOf(HomeEditorialIcon.COMEDY, HomeEditorialIcon.SCREEN, HomeEditorialIcon.SPORTS), evening.rows.map { it.icon })
    }

    @Test
    fun `the header animates a known mark, else draws its icon still, else takes the closest mark`() {
        val bat = HomeSectionIcon("sports", BAT)
        fun leading(mark: String?, icon: HomeSectionIcon?) = HomeSectionLogic.leading(mark, icon, HomeOutlineIcons::parse)

        assertEquals(HomeSectionLeading.Mark(ContentDaypart.EVENING), leading("evening", null))
        assertEquals(HomeSectionLeading.Mark(ContentDaypart.LATE_NIGHT), leading("late_night", bat), "a known mark wins over an icon")
        val still = leading(null, bat) as HomeSectionLeading.Still
        assertEquals(HomeEditorialIcon.SPORTS, still.icon)
        assertNotNull(still.outline)
        val future = leading("fireworks", HomeSectionIcon("history")) as HomeSectionLeading.Still
        assertEquals(HomeEditorialIcon.HISTORY, future.icon, "a mark this build doesn't know, sent with an icon, draws the icon")
        assertNull(future.outline)
        assertEquals(HomeSectionLeading.Mark(ContentDaypart.EVENING), leading("dusk", null))
        assertEquals(HomeSectionLeading.Mark(ContentDaypart.MORNING), leading("sunrise", null))
        assertEquals(HomeSectionLeading.Mark(ContentDaypart.AFTERNOON), leading("noon", null))
        assertEquals(HomeSectionLeading.Mark(ContentDaypart.LATE_NIGHT), leading("midnight", null))
        assertEquals(HomeSectionLeading.LocalDaypart, leading("fireworks", null))
        assertEquals(HomeSectionLeading.LocalDaypart, leading(null, null))
    }

    @Test
    fun `every built-in icon name maps to its icon and anything else to explore`() {
        HomeEditorialIcon.entries.forEach { icon -> assertEquals(icon, HomeSectionLogic.iconFor(icon.name.lowercase())) }
        assertEquals(16, HomeEditorialIcon.entries.size)
        assertEquals(HomeEditorialIcon.EXPLORE, HomeSectionLogic.iconFor("sports_cricket"))
        assertEquals(HomeEditorialIcon.EXPLORE, HomeSectionLogic.iconFor(null))
    }

    @Test
    fun `an outline in the server's form parses and anything else falls back to the icon's name`() {
        assertNotNull(HomeOutlineIcons.parse(BAT))
        assertNull(HomeOutlineIcons.parse("M 2 2 L"), "malformed")
        assertNull(HomeOutlineIcons.parse("M 2 2" + " L 3 3".repeat(1_000)), "over 4096 characters")
        assertNull(HomeOutlineIcons.parse("m 2 2 l 3 3 z"), "relative commands")
        assertNull(HomeOutlineIcons.parse("M 2 2 A 4 4 0 0 1 8 8 Z"), "arcs")
        assertNull(HomeOutlineIcons.parse("M 2 2 L 30 30 Z"), "outside the 24x24 box")
        assertNull(HomeOutlineIcons.parse("M 2 2"), "nothing drawn")
        assertNull(HomeOutlineIcons.parse(null))

        val row = sectionRow("cricket_talk", "compact_list", shows = 4).copy(icon = HomeSectionIcon("sports", "M 1 1 L"))
        val drawn = requireNotNull(HomeSectionLogic.ui(section(row, sectionRow("history_buff", "episode_rail", 4)), HomeOutlineIcons::parse))
        assertNull(drawn.rows.first().outline, "a broken outline keeps the icon's name")
        assertEquals(HomeEditorialIcon.SPORTS, drawn.rows.first().icon)
    }

    @Test
    fun `every outline the server ships parses into nodes inside the box`() {
        val outlines = Json.parseToJsonElement(fixture("app-contract.json")).jsonObject.getValue("outlines").jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertTrue("cricket_bat_ball" in outlines, "the contract lists the shipped outlines")
        (outlines.values + BAT).forEach { path ->
            val nodes = addPathNodes(path)
            assertTrue(nodes.isNotEmpty(), path)
            assertTrue(nodes.all(::insideBox), path)
            assertNotNull(HomeOutlineIcons.parse(path), path)
        }
    }

    @Test
    fun `rows Home can't draw or fill step aside for the reserve, and fewer than two means built-in`() {
        val rows =
            listOf(
                sectionRow("protected", "protected_card", shows = 8),
                sectionRow("thin", "episode_rail", shows = 2),
                sectionRow("list", "compact_list", shows = 8),
                sectionRow("rail", "podcast_rail", shows = 3),
                sectionRow("reserve", "episode_rail", shows = 5, reserve = true),
            )
        val ui = requireNotNull(HomeSectionLogic.ui(HomeSection("s", header(), 3, rows), HomeOutlineIcons::parse))
        assertEquals(listOf("list", "rail", "reserve"), ui.rows.map { it.providerId })
        assertEquals(4, ui.rows.first().podcasts.size, "a compact list shows at most four")
        assertEquals(listOf(HomeEditorialRowLayout.COMPACT_LIST, HomeEditorialRowLayout.PODCAST_RAIL, HomeEditorialRowLayout.EPISODE_RAIL), ui.rows.map { it.layout })

        // A hidden show (already left out of the row) takes a row under its minimum: the reserve steps in.
        val evening = fixtureSection("default_evening")
        val hidden = evening.copy(rows = evening.rows.mapIndexed { index, row -> if (index == 1) row.copy(podcasts = row.podcasts.take(2)) else row })
        assertEquals(listOf("comedy_gold", "sports_fan", "history_buff"), HomeSectionLogic.ui(hidden, HomeOutlineIcons::parse)?.rows?.map { it.providerId })

        val thin = HomeSection("s", header(), 3, listOf(sectionRow("one", "episode_rail", 3), sectionRow("two", "episode_rail", 1)))
        assertNull(HomeSectionLogic.ui(thin, HomeOutlineIcons::parse))
    }

    @Test
    fun `the server's campaign answer draws its header icon still with its outline, over a compact list of four`() {
        val ui = requireNotNull(HomeSectionLogic.ui(fixtureSection("campaign_example"), HomeOutlineIcons::parse))

        val still = ui.header.leading as HomeSectionLeading.Still
        assertEquals(HomeEditorialIcon.SPORTS, still.icon)
        assertNotNull(still.outline, "the outline the answer sent once parses")
        assertNull(ui.header.titleRes, "a campaign title this build doesn't ship")
        assertEquals("Cricket Fanatic", ui.header.titleFallback)
        assertEquals(listOf("match_talk", "comedy_gold", "tv_film_buff"), ui.rows.map { it.providerId }, "three rows; the reserve stays out")
        val list = ui.rows.first()
        assertEquals(HomeEditorialRowLayout.COMPACT_LIST, list.layout)
        assertEquals(4, list.podcasts.size)
        assertEquals("sports_fan", list.vibeId)
        assertNotNull(list.outline)
    }

    @Test
    fun `a title the app doesn't ship shows the English fallback`() {
        val campaign = sectionRow("cricket_talk", "episode_rail", 3).copy(titleKey = "home_section_cricket_talk_title", titleFallback = "Cricket talk")
        val ui = requireNotNull(HomeSectionLogic.ui(section(campaign, sectionRow("history_buff", "episode_rail", 3)), HomeOutlineIcons::parse))
        assertNull(ui.rows.first().titleRes)
        assertEquals("Cricket talk", ui.rows.first().title)
        assertEquals("cricket", ui.rows.first().vibeId)
        assertNull(HomeSectionLogic.header(HomeSectionHeader("home_section_cricket_fanatic_title", "Cricket Fanatic", null, null), HomeOutlineIcons::parse).titleRes)
    }

    private fun insideBox(node: PathNode): Boolean {
        val points =
            when (node) {
                is PathNode.MoveTo -> listOf(node.x, node.y)
                is PathNode.LineTo -> listOf(node.x, node.y)
                is PathNode.CurveTo -> listOf(node.x1, node.y1, node.x2, node.y2, node.x3, node.y3)
                is PathNode.QuadTo -> listOf(node.x1, node.y1, node.x2, node.y2)
                PathNode.Close -> emptyList()
                else -> return false
            }
        return points.all { it in -1f..25f }
    }

    private fun section(vararg rows: HomeSectionRow) = HomeSection("cricket_fanatic_2027", header(), 3, rows.toList())

    private fun header() = HomeSectionHeader("home_greeting_evening_title", "Evening Unwind", "evening", null)

    private fun sectionRow(id: String, layout: String, shows: Int, reserve: Boolean = false) = HomeSectionRow(
        id = id,
        vibe = if (id == "cricket_talk") "cricket" else id,
        titleKey = "mood_${id}_title",
        titleFallback = id,
        icon = HomeSectionIcon("sports"),
        layout = layout,
        minItems = 3,
        reserve = reserve,
        podcasts = List(shows) { show("$id-$it") },
    )

    private fun show(id: String): Podcast = TestFixtures.podcast(id = id).copy(latestEpisode = TestFixtures.episode(id = "ep-$id", podcastId = id))

    private fun fixture(name: String): String = requireNotNull(javaClass.classLoader?.getResource("fixtures/home_section/$name")) { name }.readText()

    /** One of the server's answers (copied from its tests) as the repository maps it, its shows as plain test shows. */
    private fun fixtureSection(id: String): HomeSection {
        val response = json.decodeFromString(HomeSectionResponse.serializer(), fixture("$id.json"))
        fun HomeSectionIconDto.toIcon() = HomeSectionIcon(name, outline?.let(response.outlines::get))
        return HomeSection(
            sectionId = response.sectionId.orEmpty(),
            header = response.header!!.let { HomeSectionHeader(it.titleKey, it.titleFallback, it.mark, it.icon?.toIcon()) },
            maxRows = response.maxRows,
            rows =
            response.rows.map { row ->
                HomeSectionRow(
                    id = row.id,
                    vibe = row.vibe,
                    titleKey = row.titleKey,
                    titleFallback = row.titleFallback,
                    icon = row.icon?.toIcon(),
                    layout = row.layout,
                    minItems = row.minItems,
                    reserve = row.reserve,
                    podcasts = row.feeds.map { feed -> show(feed.id.toString()) },
                )
            },
        )
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        /** A bat-like outline in the server's normalized form. */
        const val BAT = "M 7.25 3 L 9.5 3 C 10 3 10.5 3.5 10.5 4 L 10.5 15 Q 10.5 16 9.5 16 L 7.25 16 Z M 6 17 L 11.5 17 L 11.5 21 L 6 21 Z"
    }
}
