package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.core.catalog.content.ContentLayout
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.logic.HomeServerRows
import cx.aswin.boxlore.feature.home.logic.buildHomeEditorialRows
import cx.aswin.boxlore.feature.home.logic.editorialRowDefinitionsFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Exercises the production collector behind Home's time-of-day rows, with the switch off and on. */
class HomeEditorialRowsLoadTest {
    private val rows = MutableStateFlow<List<HomeEditorialRow>>(emptyList())
    private val loading = MutableStateFlow(true)
    private val skeletons = MutableStateFlow<List<HomeEditorialRow>?>(null)
    private val fetches = mutableListOf<List<String>>()
    private val failures = mutableListOf<Exception>()
    private val switchOff = HomeCatalogSource(switchOn = { false }, cached = { error("catalog read") }, refresh = { error("catalog fetched") })

    @Test
    fun `with the switch off every time of day loads exactly today's bundled rows`() = runTest {
        ContentDaypart.entries.forEach { daypart ->
            fetches.clear()
            val podcasts = editorialRowDefinitionsFor(daypart).associate { it.providerId to listOf(show("${it.providerId}-1"), show("${it.providerId}-2")) }

            // Home's own request path with the switch off: the catalog is never read.
            val requests = homeEditorialRowRequests(flowOf(HomeSectionRequest("us", listOf("en"), daypart)), flowOf(true), switchOff)
            collect(requests) { ids -> podcasts.filterKeys(ids::contains) }

            assertEquals(listOf(editorialRowDefinitionsFor(daypart).map { it.providerId }), fetches, "$daypart requests")
            assertEquals(buildHomeEditorialRows(daypart, podcasts), rows.value, "$daypart rows")
            assertNull(skeletons.value, "$daypart skeletons")
            assertFalse(loading.value)
        }
    }

    @Test
    fun `with the switch on the catalog's rows load in its order behind their own skeletons`() = runTest {
        var skeletonsWhileLoading: List<HomeEditorialRow>? = null
        val request = HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING, serverIntents = morningIntents)

        collect(flowOf(request)) { ids ->
            skeletonsWhileLoading = skeletons.value
            ids.associateWith { id -> List(5) { show("$id-$it") } }
        }

        assertEquals(listOf(listOf("morning_news", "business_insider", "tech_culture")), fetches)
        assertEquals(listOf("quick_update", "commute_ideas", "tech_now"), rows.value.map { it.providerId })
        assertEquals(listOf("Quick update", "Ideas for the commute", "Tech right now"), rows.value.map { it.title })
        assertEquals(
            listOf(HomeEditorialRowLayout.COMPACT_LIST, HomeEditorialRowLayout.COMPACT_LIST, HomeEditorialRowLayout.EPISODE_RAIL),
            rows.value.map { it.layout },
        )
        assertEquals(rows.value.map { it.providerId to it.layout }, skeletonsWhileLoading?.map { it.providerId to it.layout })
        assertFalse(loading.value)
    }

    @Test
    fun `server rows that come out too few hand over to the bundled rows, reading only what is missing`() = runTest {
        val request = HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING, serverIntents = morningIntents)
        // Only the news collection has shows, so one server row fills.
        val podcasts = mapOf("morning_news" to List(4) { show("news-$it") }, "morning_motivation" to listOf(show("lift")))

        collect(flowOf(request)) { ids -> podcasts.filterKeys(ids::contains) }

        // A collection whose read brought nothing is read again; the news shows are not.
        assertEquals(listOf(listOf("morning_news", "business_insider", "tech_culture"), listOf("morning_motivation", "business_insider")), fetches)
        assertEquals(buildHomeEditorialRows(ContentDaypart.MORNING, podcasts), rows.value)
        assertEquals(listOf("morning_news", "morning_motivation"), rows.value.map { it.providerId })
    }

    @Test
    fun `a failed load is reported and stops loading`() = runTest {
        collect(flowOf(HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING, morningIntents))) { error("offline") }

        assertEquals(1, failures.size)
        assertEquals(emptyList<HomeEditorialRow>(), rows.value)
        assertFalse(loading.value)
    }

    @Test
    fun `switching the section off clears the rows and their skeletons without a request`() = runTest {
        rows.value = buildHomeEditorialRows(ContentDaypart.MORNING, mapOf("morning_news" to listOf(show("a"))))
        skeletons.value = rows.value

        collect(flowOf(HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING, morningIntents)), on = flowOf(false)) { error("no request") }

        assertEquals(emptyList<HomeEditorialRow>(), rows.value)
        assertNull(skeletons.value)
        assertEquals(emptyList<List<String>>(), fetches)
    }

    private suspend fun collect(
        requests: Flow<HomeSectionRequest>,
        on: Flow<Boolean> = flowOf(true),
        fetch: suspend (List<String>) -> Map<String, List<Podcast>>,
    ) {
        collectHomeEditorialRows(
            requests = requests,
            on = on,
            state = HomeEditorialRowsState(rows, loading, skeletons),
            // The production plan, without the app's string lookup.
            planFor = { request -> HomeServerRows.plan(request.serverIntents, request.daypart) { null } },
            fetch = { ids, _ ->
                fetches += ids
                fetch(ids)
            },
            onFailure = { _, error -> failures += error },
            nowMs = { 0L },
        )
    }

    private fun show(id: String): Podcast = TestFixtures
        .podcast(id = id)
        .copy(latestEpisode = TestFixtures.episode(id = "ep-$id", podcastId = id, audioUrl = "https://example.com/$id.mp3"))

    private val morningIntents =
        listOf(
            intent("quick_update", "Quick update", "morning_news", ContentLayout.COMPACT_LIST),
            intent("commute_ideas", "Ideas for the commute", "business_insider", ContentLayout.COMPACT_LIST),
            intent("tech_now", "Tech right now", "tech_culture", ContentLayout.EPISODE_RAIL),
        )

    private fun intent(id: String, title: String, query: String, layout: ContentLayout) = ContentIntent(
        id = id,
        objective = RankingObjective.DISCOVERY,
        eligibleSurfaces = setOf(RankingSurface.HOME),
        title = title,
        providerQueryRef = query,
        layout = layout,
        minimumItems = 1,
        maximumItems = 10,
    )
}
