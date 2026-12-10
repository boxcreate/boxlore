package cx.aswin.boxlore.feature.home.logic

import cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentDaypartWindow
import cx.aswin.boxlore.core.catalog.content.ContentDiversityConstraints
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.core.catalog.content.ContentLayout
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HomeEditorialIcon
import cx.aswin.boxlore.feature.home.HomeEditorialRow
import cx.aswin.boxlore.feature.home.HomeEditorialRowLayout
import cx.aswin.boxlore.feature.home.toHomeEditorialIcon
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HomeEditorialRowsLogicTest {
    @Test
    fun `every daypart has three stable editorial definitions without internal terminology`() {
        val definitions = ContentDaypart.entries.associateWith(::editorialRowDefinitionsFor)

        definitions.values.forEach { rows ->
            assertEquals(3, rows.size)
            assertEquals(3, rows.map { it.providerId }.distinct().size)
            assertFalse(
                rows.any { row ->
                    row.title.contains("vibe", ignoreCase = true) ||
                        row.subtitle.contains("vibe", ignoreCase = true)
                },
            )
        }
        assertEquals(
            listOf("morning_news", "morning_motivation", "business_insider"),
            definitions.getValue(ContentDaypart.MORNING).map { it.providerId },
        )
        assertEquals(
            listOf("true_crime_sleep", "history_buff", "mystery_thriller"),
            definitions.getValue(ContentDaypart.LATE_NIGHT).map { it.providerId },
        )
    }

    @Test
    fun `rows preserve order cap items and remove unplayable or repeated content`() {
        val first = podcast(id = "pod-1", episodeId = "ep-1")
        val second = podcast(id = "pod-2", episodeId = "ep-2")
        val overCap = podcast(id = "pod-3", episodeId = "ep-3")
        val nextRow = podcast(id = "pod-4", episodeId = "ep-4")
        val repeatedEpisode = podcast(id = "pod-5", episodeId = "ep-4")
        val noEpisode = TestFixtures.podcast(id = "no-episode")
        val noAudio = podcast(id = "no-audio", episodeId = "ep-no-audio", audioUrl = "")

        val rows =
            buildHomeEditorialRows(
                daypart = ContentDaypart.MORNING,
                podcastsByProvider =
                mapOf(
                    "morning_news" to
                        listOf(
                            first,
                            first,
                            noEpisode,
                            noAudio,
                            second,
                            overCap,
                        ),
                    "morning_motivation" to listOf(first, nextRow, repeatedEpisode),
                    "business_insider" to emptyList(),
                ),
                maximumItemsPerRow = 2,
            )

        assertEquals(listOf("morning_news", "morning_motivation"), rows.map { it.providerId })
        assertEquals(listOf("pod-1", "pod-2"), rows[0].podcasts.map { it.id })
        assertEquals(listOf("pod-4"), rows[1].podcasts.map { it.id })
    }

    @Test
    fun `non-positive row cap returns no rows`() {
        assertEquals(
            emptyList<HomeEditorialRow>(),
            buildHomeEditorialRows(
                daypart = ContentDaypart.EVENING,
                podcastsByProvider = emptyMap(),
                maximumItemsPerRow = 0,
            ),
        )
    }

    @Test
    fun `server rows keep the catalog's order, wording and icons, use a fallback Home can draw and leave out the rest`() {
        val plan =
            HomeServerRows.plan(
                serverIntents =
                listOf(
                    serverIntent("quick_update", "morning_news", ContentLayout.COMPACT_LIST, icon = "news", titleKey = "local_quick_title", maximum = 3),
                    serverIntent("deep_story", "true_crime_sleep", ContentLayout.PROTECTED_CARD, icon = "moon"),
                    serverIntent("tech_now", "tech_culture", ContentLayout.EPISODE_RAIL, icon = "not_an_icon"),
                    serverIntent("big_conversations", "long_form_interview", ContentLayout.PODCAST_RAIL, icon = "record_voice_over"),
                    serverIntent("spotlight", "comedy_gold", ContentLayout.HERO_CAROUSEL),
                    // Home draws neither a carousel nor a masonry, so these use their fallback rail
                    // or list; a fallback Home can't draw either leaves the row out.
                    serverIntent("spotlight_rail", "comedy_gold", ContentLayout.HERO_CAROUSEL, fallback = ContentLayout.EPISODE_RAIL),
                    serverIntent("masonry_list", "science_now", ContentLayout.MIXED_MASONRY, fallback = ContentLayout.COMPACT_LIST),
                    serverIntent("spotlight_card", "true_crime_sleep", ContentLayout.HERO_CAROUSEL, fallback = ContentLayout.PROTECTED_CARD),
                    serverIntent("no_query", null, ContentLayout.EPISODE_RAIL),
                    serverIntent("mystery", "anything_new", ContentLayout.EPISODE_RAIL, icon = null),
                ),
                daypart = ContentDaypart.MORNING,
                stringForKey = { key -> if (key == "local_quick_title") "Quick update, from the app" else null },
            )

        val rows = plan.definitions
        assertEquals(listOf("quick_update", "tech_now", "big_conversations", "spotlight_rail", "masonry_list", "mystery"), rows.map { it.providerId })
        assertEquals(listOf("morning_news", "tech_culture", "long_form_interview", "comedy_gold", "science_now", "anything_new"), plan.queryIds)
        assertEquals(
            listOf("Quick update, from the app", "tech_now title", "big_conversations title", "spotlight_rail title", "masonry_list title", "mystery title"),
            rows.map { it.title },
        )
        assertEquals("tech_now subtitle", rows[1].subtitle)
        // A known key maps to its icon; an unknown one keeps the bundled row's icon for the same
        // collection, and with no bundled row the headlines icon.
        assertEquals(
            listOf(
                HomeEditorialIcon.HEADLINES,
                HomeEditorialIcon.TECHNOLOGY,
                HomeEditorialIcon.CONVERSATION,
                HomeEditorialIcon.HEADLINES,
                HomeEditorialIcon.HEADLINES,
                HomeEditorialIcon.HEADLINES,
            ),
            rows.map { it.icon },
        )
        assertEquals(
            listOf(
                HomeEditorialRowLayout.COMPACT_LIST,
                HomeEditorialRowLayout.EPISODE_RAIL,
                HomeEditorialRowLayout.PODCAST_RAIL,
                HomeEditorialRowLayout.EPISODE_RAIL,
                HomeEditorialRowLayout.COMPACT_LIST,
                HomeEditorialRowLayout.EPISODE_RAIL,
            ),
            rows.map { it.layout },
        )
        // Every icon a row can carry draws.
        HomeEditorialIcon.entries.forEach { icon -> icon.toHomeEditorialIcon() }
        assertEquals(rows.map { it.providerId }, plan.skeletons?.map { it.providerId })
        assertEquals(HomeEditorialRowLayout.COMPACT_LIST, plan.skeletons?.first()?.layout)
        // A list's skeleton holds as many rows as the list can show, so it keeps its height.
        assertEquals(3, plan.skeletons?.first()?.listRows)
    }

    @Test
    fun `no usable catalog or fewer than two drawable rows means today's bundled rows`() {
        val bundled = HomeServerRows.plan(serverIntents = null, daypart = ContentDaypart.LATE_NIGHT) { null }
        assertNull(bundled.serverRows)
        assertNull(bundled.skeletons)
        assertEquals(editorialRowDefinitionsFor(ContentDaypart.LATE_NIGHT), bundled.definitions)

        // Late at night the server sends one rail and two cards Home can't draw.
        val lateNight =
            HomeServerRows.plan(
                serverIntents =
                listOf(
                    serverIntent("history_rabbit_hole", "history_buff", ContentLayout.EPISODE_RAIL),
                    serverIntent("deep_story", "true_crime_sleep", ContentLayout.PROTECTED_CARD),
                    serverIntent("mystery_after_dark", "mystery_thriller", ContentLayout.PROTECTED_CARD),
                ),
                daypart = ContentDaypart.LATE_NIGHT,
            ) { null }
        assertEquals(bundled, lateNight)
    }

    @Test
    fun `the catalog's intents are used only while it is current and supported`() {
        val windows = listOf(ContentDaypartWindow("early_morning", 300, 420), ContentDaypartWindow("morning", 420, 660))
        val catalog =
            ContentCatalogSnapshot(
                schemaVersion = ContentCatalogSnapshot.SUPPORTED_SCHEMA_VERSION,
                catalogVersion = "3",
                validUntil = 2_000L,
                intents = listOf(serverIntent("quick_update", "morning_news", window = "early_morning"), serverIntent("tech_now", "tech_culture", window = "morning")),
                dayparts = windows,
            )

        assertEquals(listOf("quick_update"), HomeServerRows.intentsFor(catalog, nowMs = 1_000L, minuteOfDay = 390, daypart = ContentDaypart.MORNING)?.map { it.id })
        assertEquals(listOf("tech_now"), HomeServerRows.intentsFor(catalog, nowMs = 1_000L, minuteOfDay = 450, daypart = ContentDaypart.MORNING)?.map { it.id })
        assertNull(HomeServerRows.intentsFor(catalog, nowMs = 2_000L, minuteOfDay = 390, daypart = ContentDaypart.MORNING), "expired")
        assertNull(HomeServerRows.intentsFor(catalog.copy(schemaVersion = 0), nowMs = 1_000L, minuteOfDay = 390, daypart = ContentDaypart.MORNING), "unsupported")
        assertNull(HomeServerRows.intentsFor(null, nowMs = 1_000L, minuteOfDay = 390, daypart = ContentDaypart.MORNING), "missing")
    }

    @Test
    fun `server rows keep to each row's limits and freshness and never repeat a show`() {
        val nowMs = 100L * DAY_MS
        val fresh = { id: String -> podcast(id = id, episodeId = "ep-$id", publishedDate = nowMs / 1_000L - 2 * DAY_S) }
        val stale = podcast(id = "stale", episodeId = "ep-stale", publishedDate = nowMs / 1_000L - 40 * DAY_S)
        val undated = podcast(id = "undated", episodeId = "ep-undated")
        val plan =
            HomeServerRows.plan(
                serverIntents =
                listOf(
                    serverIntent("rail", "rail_q", ContentLayout.EPISODE_RAIL, minimum = 2, maximum = 3, freshnessDays = 30),
                    serverIntent("short", "short_q", ContentLayout.EPISODE_RAIL, minimum = 3, maximum = 5, distinctShows = 3),
                    serverIntent("list", "list_q", ContentLayout.COMPACT_LIST, minimum = 1, maximum = 12),
                    // A compact list shows at most four, so a minimum of six can never be met.
                    serverIntent("big_list", "big_q", ContentLayout.COMPACT_LIST, minimum = 6, maximum = 8, distinctShows = 6),
                ),
                daypart = ContentDaypart.MORNING,
            ) { null }

        val rows =
            plan.rows(
                mapOf(
                    "rail_q" to listOf(stale, undated, fresh("a"), fresh("a"), fresh("b"), fresh("c"), fresh("d")),
                    // Only two shows not already shown: fewer than the row's three, so it stays out
                    // and leaves its shows for the rows after it.
                    "short_q" to listOf(fresh("a"), fresh("e"), fresh("f")),
                    "list_q" to listOf(fresh("b"), fresh("e"), fresh("f"), fresh("g"), fresh("h"), fresh("i")),
                    "big_q" to listOf("j", "k", "l", "m", "n", "o").map(fresh),
                ),
                nowMs,
            )!!

        assertEquals(listOf("rail", "list"), rows.map { it.providerId })
        assertEquals(listOf("a", "b", "c"), rows[0].podcasts.map { it.id })
        assertEquals(listOf("e", "f", "g", "h"), rows[1].podcasts.map { it.id })
        assertEquals(HomeEditorialRowLayout.COMPACT_LIST, rows[1].layout)

        // When fewer than two server rows fill, the plan hands over to the bundled rows.
        assertNull(plan.rows(mapOf("rail_q" to listOf(fresh("a"), fresh("b"))), nowMs))
        assertEquals(
            buildHomeEditorialRows(ContentDaypart.MORNING, emptyMap()),
            plan.bundled().rows(emptyMap(), nowMs),
        )
    }

    @Suppress("LongParameterList")
    private fun serverIntent(
        id: String,
        query: String?,
        layout: ContentLayout = ContentLayout.EPISODE_RAIL,
        fallback: ContentLayout? = null,
        icon: String? = "news",
        titleKey: String? = null,
        window: String = "morning",
        minimum: Int = 1,
        maximum: Int = 10,
        freshnessDays: Int? = null,
        distinctShows: Int = 1,
    ): ContentIntent = ContentIntent(
        id = id,
        objective = RankingObjective.DISCOVERY,
        eligibleSurfaces = setOf(RankingSurface.HOME),
        eligibleDayparts = setOf(ContentDaypart.MORNING),
        title = "$id title",
        subtitle = "$id subtitle",
        titleKey = titleKey,
        icon = icon,
        daypartIds = listOf(window),
        providerQueryRef = query,
        layout = layout,
        fallbackLayout = fallback,
        minimumItems = minimum,
        maximumItems = maximum,
        freshnessDays = freshnessDays,
        diversity = ContentDiversityConstraints(maximumItemsPerShow = 1, minimumDistinctShows = distinctShows),
    )

    private fun podcast(
        id: String,
        episodeId: String,
        audioUrl: String = "https://example.com/$episodeId.mp3",
        publishedDate: Long = 0L,
    ): Podcast = TestFixtures
        .podcast(id = id)
        .copy(
            latestEpisode =
            TestFixtures.episode(
                id = episodeId,
                podcastId = id,
                audioUrl = audioUrl,
                publishedDate = publishedDate,
            ),
        )

    private companion object {
        const val DAY_S = 24L * 60L * 60L
        const val DAY_MS = DAY_S * 1_000L
    }
}
