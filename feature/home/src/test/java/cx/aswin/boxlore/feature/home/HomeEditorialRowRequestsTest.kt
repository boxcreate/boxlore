package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentDaypartWindow
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.core.catalog.content.ContentLayout
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * When Home's time-of-day rows read boxlore's content catalog: never with the switch or the section
 * off, and otherwise only at Home's load, an app daypart change or a catalog window change.
 */
class HomeEditorialRowRequestsTest {
    private var switchReads = 0
    private var cachedReads = 0
    private var refreshes = 0

    // 06:30, inside the catalog's early-morning window, which ends at 07:00.
    private val start = ZonedDateTime.of(2026, 12, 10, 6, 30, 0, 0, ZoneOffset.UTC)
    private val windows = listOf(ContentDaypartWindow("early_morning", 300, 420), ContentDaypartWindow("morning", 420, 660))
    private val catalog =
        ContentCatalogSnapshot(
            schemaVersion = ContentCatalogSnapshot.SUPPORTED_SCHEMA_VERSION,
            catalogVersion = "3",
            validUntil = Long.MAX_VALUE,
            intents = listOf(intent("quick_update", "early_morning"), intent("tech_now", "morning")),
            dayparts = windows,
        )
    private val morning = HomeSectionRequest("us", listOf("en"), ContentDaypart.MORNING)

    @Test
    fun `with the switch or the section off the requests are today's, and the catalog is never read`() = runTest {
        val off = homeEditorialRowRequests(flowOf(morning), flowOf(true), source(switchOn = false, cached = catalog)).toList()
        assertEquals(listOf(morning), off)
        assertEquals(1, switchReads)

        // A listener who turned the section off is never asked about the switch.
        switchReads = 0
        val sectionOff = homeEditorialRowRequests(flowOf(morning), flowOf(false), source(switchOn = true, cached = catalog)).toList()
        assertEquals(listOf(morning), sectionOff)
        assertEquals(0, switchReads)
        assertEquals(0, cachedReads)
        assertEquals(0, refreshes)
    }

    @Test
    fun `with the switch on the saved catalog is read at load and again when its window changes`() = runTest {
        val intents = collectIntents(source(switchOn = true, cached = catalog))

        assertEquals(listOf(listOf("quick_update")), intents)
        assertEquals(1, cachedReads)

        // The next read waits exactly for the early-morning window to end at 07:00.
        advanceTimeBy(Duration.ofMinutes(30).toMillis() - 1)
        assertEquals(1, cachedReads)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(2, cachedReads)
        assertEquals(listOf(listOf("quick_update"), listOf("tech_now")), intents)
        assertEquals(0, refreshes)
    }

    @Test
    fun `without a catalog Home loads at once, fetches it once and switches at its next window`() = runTest {
        var saved: ContentCatalogSnapshot? = null
        val intents =
            collectIntents(
                source(switchOn = true, cachedRead = { saved }) {
                    delay(5_000)
                    saved = catalog
                    catalog
                },
            )

        // The bundled rows load straight away; the slow fetch doesn't hold them up.
        assertEquals(listOf<List<String>?>(null), intents)
        advanceTimeBy(Duration.ofMinutes(30).toMillis() + 1)
        assertEquals(1, refreshes)
        assertEquals(listOf(null, listOf("tech_now")), intents)
    }

    @Test
    fun `a catalog that can't be read is tried once, and not again until the daypart changes`() = runTest {
        val dayparts = MutableStateFlow(ContentDaypart.MORNING)
        val intents = mutableListOf<List<String>?>()
        backgroundScope.launch { homeServerIntents(dayparts, source(switchOn = true, cached = null)).collect { intents += it?.map(ContentIntent::id) } }
        runCurrent()

        advanceTimeBy(Duration.ofDays(1).toMillis())
        assertEquals(listOf<List<String>?>(null), intents)
        assertEquals(1, cachedReads)
        assertEquals(1, refreshes)

        // A later read happens before answering, since rows are already on screen.
        dayparts.value = ContentDaypart.AFTERNOON
        runCurrent()
        assertEquals(2, cachedReads)
        assertEquals(2, refreshes)
    }

    @Test
    fun `a window that starts while the catalog is fetched is read as soon as the fetch ends`() = runTest {
        var saved: ContentCatalogSnapshot? = null
        val intents =
            collectIntents(
                source(switchOn = true, cachedRead = { saved }) {
                    // Picked at 06:30; the fetch ends at 07:01, after the morning window began.
                    delay(Duration.ofMinutes(31).toMillis())
                    saved = catalog
                    catalog
                },
            )

        advanceTimeBy(Duration.ofMinutes(31).toMillis() + 1)
        runCurrent()
        assertEquals(listOf(null, listOf("tech_now")), intents)
    }

    @Test
    fun `an app daypart change loads again, so rows the catalog falls back to follow the time of day`() = runTest {
        val base = MutableStateFlow(morning)
        val requests = mutableListOf<HomeSectionRequest>()
        backgroundScope.launch { homeEditorialRowRequests(base, flowOf(true), source(switchOn = true, cached = catalog)).collect { requests += it } }
        runCurrent()

        base.value = morning.copy(daypart = ContentDaypart.AFTERNOON)
        runCurrent()
        assertEquals(listOf(ContentDaypart.MORNING, ContentDaypart.AFTERNOON), requests.map(HomeSectionRequest::daypart))
        assertEquals(listOf(listOf("quick_update"), listOf("quick_update")), requests.map { request -> request.serverIntents?.map(ContentIntent::id) })

        // A region change reloads too, with the same intents.
        base.value = base.value.copy(region = "gb")
        runCurrent()
        assertEquals(listOf("us", "us", "gb"), requests.map(HomeSectionRequest::region))
        assertEquals(0, refreshes)
    }

    private fun TestScope.collectIntents(source: HomeCatalogSource): List<List<String>?> {
        val intents = mutableListOf<List<String>?>()
        backgroundScope.launch {
            homeServerIntents(MutableStateFlow(ContentDaypart.MORNING), source).collect { intents += it?.map(ContentIntent::id) }
        }
        runCurrent()
        return intents
    }

    private fun TestScope.source(
        switchOn: Boolean,
        cached: ContentCatalogSnapshot? = null,
        cachedRead: () -> ContentCatalogSnapshot? = { cached },
        refresh: suspend () -> ContentCatalogSnapshot? = { null },
    ) = HomeCatalogSource(
        switchOn = {
            switchReads++
            switchOn
        },
        cached = {
            cachedReads++
            cachedRead()
        },
        refresh = {
            refreshes++
            refresh()
        },
        now = { start.plus(Duration.ofMillis(testScheduler.currentTime)) },
    )

    private fun intent(id: String, window: String) = ContentIntent(
        id = id,
        objective = RankingObjective.DISCOVERY,
        eligibleSurfaces = setOf(RankingSurface.HOME),
        eligibleDayparts = setOf(ContentDaypart.MORNING),
        title = id,
        daypartIds = listOf(window),
        providerQueryRef = id,
        layout = ContentLayout.EPISODE_RAIL,
    )
}
