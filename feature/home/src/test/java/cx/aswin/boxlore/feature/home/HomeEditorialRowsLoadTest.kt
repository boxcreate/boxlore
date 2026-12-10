package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionAnswer
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionHeader
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionIcon
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionRow
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.logic.HomeSectionController
import cx.aswin.boxlore.feature.home.logic.HomeSectionDisplay
import cx.aswin.boxlore.feature.home.logic.HomeSectionPort
import cx.aswin.boxlore.feature.home.logic.buildHomeEditorialRows
import cx.aswin.boxlore.feature.home.logic.editorialRowDefinitionsFor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The production collector behind Home's time-of-day section: header, rows and analytics always
 * come out as one value; a server section draws its own rows with no curated read; the built-in
 * section reads the curated collections as before; and the switch is read only once the section is on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeEditorialRowsLoadTest {
    private val state = MutableStateFlow(HomeEditorialSection())
    private val fetches = mutableListOf<List<String>>()
    private val failures = mutableListOf<Exception>()
    private val morning = HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING)

    @Test
    fun `with the switch off every time of day loads exactly the built-in rows, with no file read or request`() = runTest {
        ContentDaypart.entries.forEach { daypart ->
            fetches.clear()
            val podcasts = editorialRowDefinitionsFor(daypart).associate { it.providerId to listOf(show("${it.providerId}-1"), show("${it.providerId}-2")) }
            val request = HomeSectionRequest("us", listOf("en"), daypart)
            var controllers = 0
            val displays = homeSectionDisplays(flowOf(true), switchOn = { false }, controller = { error("no controller").also { controllers++ } }, keys = emptyFlow(), dayparts = emptyFlow())

            collect(homeEditorialLoads(flowOf(request), displays)) { ids -> podcasts.filterKeys(ids::contains) }

            assertEquals(listOf(editorialRowDefinitionsFor(daypart).map { it.providerId }), fetches, "$daypart requests")
            assertEquals(buildHomeEditorialRows(daypart, podcasts), state.value.rows, "$daypart rows")
            assertNull(state.value.header)
            assertEquals(HomeSectionAnalytics(null, HomeSectionSource.BUILT_IN_SWITCH_OFF), state.value.analytics)
            assertFalse(state.value.loading)
            assertEquals(0, controllers)
        }
    }

    @Test
    fun `the switch isn't read while the section is off`() = runTest {
        var reads = 0
        val displays = homeSectionDisplays(flowOf(false), switchOn = {
            reads++
            true
        }, controller = { error("no controller") }, keys = emptyFlow(), dayparts = emptyFlow())
        state.value = HomeEditorialSection(rows = buildHomeEditorialRows(ContentDaypart.MORNING, mapOf("morning_news" to listOf(show("a")))))

        collect(homeEditorialLoads(flowOf(morning), displays), on = flowOf(false)) { error("no request") }

        assertEquals(0, reads)
        assertEquals(HomeEditorialSection(loading = false), state.value)
        assertTrue(fetches.isEmpty())
    }

    @Test
    fun `a server section draws its header and rows in one value with no curated read`() = runTest {
        collect(homeEditorialLoads(flowOf(morning), flowOf(server(campaign())))) { error("no curated read") }

        val section = state.value
        assertEquals(HomeSectionLeading.Still(HomeEditorialIcon.SPORTS), section.header?.leading)
        assertEquals("Cricket Fanatic", section.header?.titleFallback)
        assertEquals(listOf("cricket_talk", "match_day"), section.rows.map { it.providerId })
        assertEquals(listOf("cricket", "sports_fan"), section.rows.map { it.vibeId })
        assertEquals(HomeSectionAnalytics("cricket_fanatic_2027", HomeSectionSource.SERVER), section.analytics)
        assertFalse(section.loading)
        assertTrue(fetches.isEmpty())
    }

    @Test
    fun `waiting for the first answer shows skeletons under the built-in header and reports nothing yet`() = runTest {
        collect(homeEditorialLoads(flowOf(morning), flowOf(HomeSectionDisplay.Pending))) { error("no curated read yet") }

        assertEquals(HomeEditorialSection(loading = true), state.value)
    }

    @Test
    fun `a server section with fewer than two drawable rows is the built-in section, header and rows together`() = runTest {
        val thin = campaign().let { it.copy(rows = it.rows.take(1)) }
        val podcasts = editorialRowDefinitionsFor(ContentDaypart.MORNING).associate { it.providerId to listOf(show("${it.providerId}-1")) }

        collect(homeEditorialLoads(flowOf(morning), flowOf(server(thin)))) { ids -> podcasts.filterKeys(ids::contains) }

        assertNull(state.value.header)
        assertEquals(buildHomeEditorialRows(ContentDaypart.MORNING, podcasts), state.value.rows)
        assertEquals(HomeSectionSource.BUILT_IN_TOO_FEW_ROWS, state.value.analytics?.source)
    }

    @Test
    fun `switching from a server section to the built-in one never leaves server rows under the built-in header`() = runTest {
        val displays = MutableStateFlow<HomeSectionDisplay>(server(defaultMorning()))
        val values = mutableListOf<HomeEditorialSection>()
        backgroundScope.launch { state.collect { values += it } }
        val job = backgroundScope.launch {
            collectHomeEditorialSection(homeEditorialLoads(flowOf(morning), displays), flowOf(true), state, { ids, _ -> recordFetch(ids) { emptyMap() } }, { _, error -> failures += error })
        }
        runCurrent()
        assertTrue(state.value.header != null)

        displays.value = HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_ERROR)
        runCurrent()
        job.cancel()

        // Server rows carry no app title here (unknown keys); built-in rows always do.
        assertTrue(values.filter { it.header == null }.all { value -> value.rows.all { it.titleRes != null } }, "server rows under the built-in header")
        assertNull(state.value.header)
        assertEquals(HomeSectionSource.BUILT_IN_ERROR, state.value.analytics?.source)
    }

    @Test
    fun `the app's own daypart change doesn't reload a server section`() = runTest {
        val requests = MutableStateFlow(morning)
        val loads = mutableListOf<HomeEditorialLoad>()
        backgroundScope.launch { homeEditorialLoads(requests, flowOf(server(campaign()))).collect { loads += it } }
        runCurrent()
        requests.value = morning.copy(daypart = ContentDaypart.AFTERNOON)
        runCurrent()

        assertEquals(1, loads.size)
    }

    @Test
    fun `with the switch on, the controller sees the keys and the app's daypart changes`() = runTest {
        val port = CountingPort()
        val controller = HomeSectionController(backgroundScope, port, { testScheduler.currentTime }, jitterMs = { 0L })
        val key = HomeSectionKey("Europe/Berlin", 60, "de", "de,en", false, "0.0.36")
        val displays = homeSectionDisplays(flowOf(true), switchOn = { true }, controller = { controller }, keys = flowOf(key), dayparts = flowOf(ContentDaypart.MORNING))
        val seen = mutableListOf<HomeSectionDisplay>()
        backgroundScope.launch { displays.collect { seen += it } }
        runCurrent()

        assertEquals(listOf(key), port.fetched)
        assertTrue(seen.first() == HomeSectionDisplay.Pending)
    }

    @Test
    fun `a failed built-in read is reported and stops loading`() = runTest {
        collect(homeEditorialLoads(flowOf(morning), flowOf(HomeSectionDisplay.BuiltIn(HomeSectionSource.BUILT_IN_TIMEOUT)))) { error("offline") }

        assertEquals(1, failures.size)
        assertFalse(state.value.loading)
        assertEquals(HomeSectionSource.BUILT_IN_TIMEOUT, state.value.analytics?.source)
    }

    private class CountingPort : HomeSectionPort {
        val fetched = mutableListOf<HomeSectionKey>()

        override suspend fun local(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer? = null

        override suspend fun fetch(key: HomeSectionKey, nowMs: Long): HomeSectionAnswer {
            fetched += key
            return kotlinx.coroutines.awaitCancellation()
        }
    }

    private suspend fun collect(loads: Flow<HomeEditorialLoad>, on: Flow<Boolean> = flowOf(true), fetch: suspend (List<String>) -> Map<String, List<Podcast>>,) {
        collectHomeEditorialSection(
            loads = loads,
            on = on,
            state = state,
            fetch = { ids, _ -> recordFetch(ids, fetch) },
            onFailure = { _, error -> failures += error },
        )
    }

    private suspend fun recordFetch(ids: List<String>, fetch: suspend (List<String>) -> Map<String, List<Podcast>>): Map<String, List<Podcast>> {
        fetches += ids
        return fetch(ids)
    }

    private fun server(section: HomeSection) = HomeSectionDisplay.Server(HomeSectionAnswer.Section(section, Long.MAX_VALUE, Long.MAX_VALUE))

    private fun campaign() = HomeSection(
        sectionId = "cricket_fanatic_2027",
        header = HomeSectionHeader("home_section_cricket_fanatic_title", "Cricket Fanatic", null, HomeSectionIcon("sports")),
        maxRows = 3,
        rows = listOf(row("cricket_talk", "cricket", "compact_list"), row("match_day", "sports_fan", "episode_rail")),
    )

    private fun defaultMorning() = HomeSection(
        sectionId = "default_morning",
        header = HomeSectionHeader("home_greeting_morning_title", "Good Morning", "morning", null),
        maxRows = 3,
        rows = listOf(row("morning_news", "morning_news", "episode_rail", "Server title"), row("morning_motivation", "morning_motivation", "episode_rail")),
    )

    private fun row(id: String, vibe: String, layout: String, title: String = id) = HomeSectionRow(
        id = id,
        vibe = vibe,
        titleKey = "unknown_$id",
        titleFallback = title,
        icon = HomeSectionIcon("sports"),
        layout = layout,
        minItems = 3,
        reserve = false,
        podcasts = List(4) { show("$id-$it") },
    )

    private fun show(id: String): Podcast = TestFixtures
        .podcast(id = id)
        .copy(latestEpisode = TestFixtures.episode(id = "ep-$id", podcastId = id, audioUrl = "https://example.com/$id.mp3"))
}
