package cx.aswin.boxlore.feature.explore.logic

import cx.aswin.boxlore.core.catalog.R as CatalogR
import cx.aswin.boxlore.core.catalog.content.CuratedMoods
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.core.testing.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExploreBrowseLogicTest {
    @Test
    fun `without a server section the moods lead with the time of day, under their translated titles`() {
        val morning = ExploreBrowseLogic.moodChips(8)
        assertEquals("morning_news", morning.first().vibeId)
        assertEquals(CatalogR.string.mood_morning_news_title, morning.first().titleRes)
        assertEquals(CuratedMoods.all.size, morning.size)
        assertTrue(morning.all { it.titleRes != null && it.iconName == null })
        assertEquals("true_crime_sleep", ExploreBrowseLogic.moodChips(1).first().vibeId)
    }

    @Test
    fun `a stored server section's drawable rows lead, so Home's See all lands on its rows`() {
        val section =
            HomeSection(
                sectionId = "cricket_fanatic_2027",
                header = HomeSectionHeader("home_section_cricket_fanatic_title", "Cricket Fanatic", null, HomeSectionIcon("sports")),
                maxRows = 3,
                rows =
                listOf(
                    row("cricket_talk", "cricket", "home_section_cricket_talk_title", "Cricket talk", "compact_list"),
                    row("unknown_layout", "history_buff", "mood_history_buff_title", "Stories from history", "story_wall"),
                    row("match_day", "sports_fan", "mood_sports_fan_title", "Game time", "episode_rail"),
                ),
            )

        val chips = ExploreBrowseLogic.moodChips(19, section)

        assertEquals(listOf("cricket", "sports_fan", "comedy_gold", "tv_film_buff"), chips.take(4).map { it.vibeId })
        assertEquals(ExploreMoodChip("cricket", null, "Cricket talk", "sports"), chips[0])
        assertEquals(CatalogR.string.mood_sports_fan_title, chips[1].titleRes)
        assertEquals(chips.size, chips.map { it.vibeId }.distinct().size)
        assertEquals(CuratedMoods.all.size + 1, chips.size)
    }

    private fun row(id: String, vibe: String, titleKey: String, title: String, layout: String) = HomeSectionRow(
        id = id,
        vibe = vibe,
        titleKey = titleKey,
        titleFallback = title,
        icon = HomeSectionIcon("sports"),
        layout = layout,
        minItems = 3,
        reserve = false,
        podcasts = List(4) { TestFixtures.podcast(id = "$id-$it") },
    )

    @Test
    fun `substring filter matches title or artist case-insensitively`() {
        val podcasts =
            listOf(
                TestFixtures.podcast(id = "1", title = "Alpha Show", artist = "Zed"),
                TestFixtures.podcast(id = "2", title = "Beta", artist = "Alpha Artist"),
                TestFixtures.podcast(id = "3", title = "Gamma", artist = "Other"),
            )
        val matches = ExploreBrowseLogic.filterPodcastsBySubstring("alpha", podcasts)
        assertEquals(listOf("1", "2"), matches.map { it.id })
    }

    @Test
    fun `mergeUniqueById appends only new ids`() {
        val existing = listOf(TestFixtures.podcast(id = "a"), TestFixtures.podcast(id = "b"))
        val incoming = listOf(TestFixtures.podcast(id = "b"), TestFixtures.podcast(id = "c"))
        val merged = ExploreBrowseLogic.mergeUniqueById(existing, incoming) { it.id }
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun `episodeToSearchPodcast maps podcast fields`() {
        val episode =
            TestFixtures
                .episode(
                    id = "e",
                    podcastId = "p",
                    podcastTitle = "Show",
                ).copy(podcastArtist = "Host", podcastImageUrl = "img", podcastGenre = "News")
        val podcast = ExploreBrowseLogic.episodeToSearchPodcast(episode)
        assertEquals("p", podcast.id)
        assertEquals("Show", podcast.title)
        assertEquals("Host", podcast.artist)
        assertEquals("img", podcast.imageUrl)
        assertEquals("News", podcast.genre)
        assertTrue(podcast.latestEpisode === episode)
    }

    @Test
    fun `projectDisplayList removes duplicates and drops blank ids`() {
        val podcasts = listOf(
            TestFixtures.podcast(id = "show-1", title = "First"),
            TestFixtures.podcast(id = "show-1", title = "Duplicate First"),
            TestFixtures.podcast(id = "  ", title = "Blank ID"),
            TestFixtures.podcast(id = "show-2", title = "Second"),
        )
        val projected = ExploreBrowseLogic.projectDisplayList(podcasts)
        assertEquals(listOf("show-1", "show-2"), projected.map { it.id })
        assertEquals("First", projected[0].title)
    }

    @Test
    fun `projectGridItems drops hero when browsing without vibe`() {
        val displayList = listOf(
            TestFixtures.podcast(id = "hero"),
            TestFixtures.podcast(id = "grid-1"),
            TestFixtures.podcast(id = "grid-2"),
        )
        val gridItems = ExploreBrowseLogic.projectGridItems(
            displayList = displayList,
            isSearching = false,
            hasCurrentVibe = false,
        )
        assertEquals(listOf("grid-1", "grid-2"), gridItems.map { it.id })
    }

    @Test
    fun `projectGridItems retains hero when searching or when vibe is active`() {
        val displayList = listOf(
            TestFixtures.podcast(id = "hero"),
            TestFixtures.podcast(id = "grid-1"),
        )
        val searchingGrid = ExploreBrowseLogic.projectGridItems(
            displayList = displayList,
            isSearching = true,
            hasCurrentVibe = false,
        )
        assertEquals(listOf("hero", "grid-1"), searchingGrid.map { it.id })

        val vibeGrid = ExploreBrowseLogic.projectGridItems(
            displayList = displayList,
            isSearching = false,
            hasCurrentVibe = true,
        )
        assertEquals(listOf("hero", "grid-1"), vibeGrid.map { it.id })
    }

    @Test
    fun `filterAlsoFound drops items present in catalog with whitespace normalization`() {
        val catalog = listOf(
            TestFixtures.podcast(id = " show-1 "),
            TestFixtures.podcast(id = "show-2"),
        )
        val alsoFound = listOf(
            TestFixtures.podcast(id = "show-1"),
            TestFixtures.podcast(id = "show-3"),
            TestFixtures.podcast(id = "show-3"),
            TestFixtures.podcast(id = "   "),
        )
        val filtered = ExploreBrowseLogic.filterAlsoFound(alsoFound, catalog)
        assertEquals(listOf("show-3"), filtered.map { it.id })
    }
}
