package cx.aswin.boxlore.feature.history

import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.domain.ports.ListeningHistoryPort
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningHistoryRemoval
import cx.aswin.boxlore.core.model.ListeningInsightSummary
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import cx.aswin.boxlore.feature.history.story.StoryFixtures
import cx.aswin.boxlore.feature.history.story.StoryInsight
import cx.aswin.boxlore.feature.history.timeline.TimelineEntry
import cx.aswin.boxlore.feature.history.timeline.TimelineFilter
import cx.aswin.boxlore.feature.history.timeline.TimelineGrouping
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Listening history's selections live in the ViewModel, so the tab, filter, grouping and search
 * survive rotation, resizing and folding (the screen is recreated; the ViewModel is not), and
 * Jump to a day resets them before asking the Timeline to scroll.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val history = MutableStateFlow(listOf(item("a", completed = false), item("b", completed = true)))

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    private val created = mutableListOf<HistoryViewModel>()

    @AfterEach
    fun tearDown() {
        // Stop each ViewModel's work while the test Main dispatcher is still set.
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    @Test
    fun selectionsAreKeptForTheNextScreen() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(HistoryTab.INSIGHTS)
        vm.setFilter(TimelineFilter.FINISHED)
        vm.setGrouping(TimelineGrouping.SHOWS)
        vm.setQuery("b")

        // A recreated screen reads the same ViewModel; the Timeline works again once it is open.
        assertEquals(HistoryTab.INSIGHTS, vm.selectedTab.value)
        vm.selectTab(HistoryTab.TIMELINE)
        val timeline = vm.timelineState.first { it is TimelineUiState.Ready && it.query == "b" } as TimelineUiState.Ready
        assertEquals(TimelineFilter.FINISHED, timeline.filter)
        assertEquals(TimelineGrouping.SHOWS, timeline.grouping)
        assertEquals("b", timeline.query)
        assertEquals(listOf("Show b"), timeline.content.months.single().shows.map { it.podcastName })
    }

    @Test
    fun allInProgressOpensTheTimelineFilteredByDay() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setQuery("no such episode")
        vm.selectTab(HistoryTab.INSIGHTS)
        vm.setGrouping(TimelineGrouping.SHOWS)

        vm.showAllInProgress()

        val timeline = vm.timelineState.first { it is TimelineUiState.Ready && it.filter == TimelineFilter.IN_PROGRESS } as TimelineUiState.Ready
        assertEquals(HistoryTab.TIMELINE, vm.selectedTab.value)
        assertEquals(TimelineGrouping.DAYS, timeline.grouping)
        // An earlier search doesn't hide the in-progress episodes.
        assertEquals("", timeline.query)
        assertEquals(listOf("a"), timeline.content.months.flatMap { month -> month.days.flatMap { day -> day.episodes.map { it.item.episodeId } } })
        // The chip alone is easy to miss: the screen is asked to scroll to the filters.
        assertEquals(TimelineScrollTarget.InProgress, vm.scrollRequests.first())
    }

    @Test
    fun aJumpResetsTheTimelineAndAsksForTheDay() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(HistoryTab.TIMELINE)
        vm.setFilter(TimelineFilter.LIKED)
        vm.setGrouping(TimelineGrouping.SHOWS)
        vm.setQuery("nothing")

        vm.jumpTo(LocalDate.of(2026, 10, 3))

        assertEquals(TimelineScrollTarget.Day(LocalDate.of(2026, 10, 3)), vm.scrollRequests.first())
        val timeline = vm.timelineState.first { it is TimelineUiState.Ready } as TimelineUiState.Ready
        assertEquals(TimelineFilter.ALL, timeline.filter)
        assertEquals(TimelineGrouping.DAYS, timeline.grouping)
        assertTrue(timeline.query.isEmpty())
    }

    @Test
    fun theTimelineFollowsTheHistory() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectTab(HistoryTab.TIMELINE)
        val before = vm.timelineState.first { it is TimelineUiState.Ready } as TimelineUiState.Ready
        assertEquals(1, before.content.inProgressCount)

        history.value = history.value + item("c", completed = false)

        val after = vm.timelineState.first { it is TimelineUiState.Ready && it.content.inProgressCount == 2 } as TimelineUiState.Ready
        assertEquals(2, after.content.jumpBackIn.size)
    }

    @Test
    fun insightsOpenFirstAndWorkOnlyWhileTheirTabIsOpen() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(HistoryTab.INSIGHTS, vm.selectedTab.value)

        val insights = vm.insightsState.first { it is InsightsUiState.Ready } as InsightsUiState.Ready

        assertEquals(1, insights.content.leftHanging.count)
        assertEquals(LocalDate.of(2026, 10, 30), insights.today)
    }

    @Test
    fun theHoursAreReadForTheChosenPeriod() = runTest(dispatcher) {
        val port = FakeHistory(history)
        val vm = HistoryViewModel(port, zoneId = { ZoneOffset.UTC }, now = { LocalDate.of(2026, 10, 30) }).also { created += it }
        vm.insightsState.first { it is InsightsUiState.Ready }

        vm.setPeriod(ListeningPeriod.DAYS_7)
        vm.insightsState.first { it is InsightsUiState.Ready && it.period == ListeningPeriod.DAYS_7 }

        assertEquals(LocalDate.of(2026, 10, 24).toEpochDay() to LocalDate.of(2026, 10, 30).toEpochDay(), port.hoursAsked.last())
    }

    @Test
    fun anOpenedRunStaysOpenForTheNextScreen() = runTest(dispatcher) {
        history.value = (1..4).map { item("e$it", completed = true).copy(lastPlayedAt = 1_793_000_000_000L + it) }
        val vm = viewModel()
        vm.selectTab(HistoryTab.TIMELINE)
        val folded = vm.timelineState.first { it is TimelineUiState.Ready } as TimelineUiState.Ready
        val run = folded.entries.filterIsInstance<TimelineEntry.Run>().single()
        assertTrue(folded.entries.none { it is TimelineEntry.Episode })

        vm.toggleRun(run.key)

        val open = vm.timelineState.first { it is TimelineUiState.Ready && it.openRuns.isNotEmpty() } as TimelineUiState.Ready
        assertEquals(4, open.entries.count { it is TimelineEntry.Episode })
        vm.toggleRun(run.key)
        assertTrue((vm.timelineState.first { it is TimelineUiState.Ready && it.openRuns.isEmpty() } as TimelineUiState.Ready).entries.none { it is TimelineEntry.Episode })
    }

    @Test
    fun lastMonthsStoryIsNewUntilItIsOpened() = runTest(dispatcher) {
        val seen = MutableStateFlow<String?>(null)
        val vm = storyViewModel(seen = seen) { seen.value = it }

        val shelf = (vm.insightsState.first { it is InsightsUiState.Ready } as InsightsUiState.Ready).stories
        assertEquals(YearMonth.of(2026, 12), shelf.latest!!.month)
        assertTrue(shelf.latestIsNew)
        // Regression: a month that wasn't compared with one before it had no story, though much was played.
        assertEquals(listOf(YearMonth.of(2026, 11)), shelf.earlier.map { it.month })

        vm.openStory(YearMonth.of(2026, 12))

        val open = vm.storyState.first { it is StoryUiState.Open } as StoryUiState.Open
        assertEquals(YearMonth.of(2026, 12), open.story.month)
        assertFalse(open.atShare)
        // The binge has its clock times, from that day's single plays.
        assertTrue(open.story.insight<StoryInsight.Binge>()!!.times!!.oneTap)
        assertEquals("2026-12", seen.value)
        val after = vm.insightsState.first { it is InsightsUiState.Ready && !it.stories.latestIsNew } as InsightsUiState.Ready
        assertEquals(YearMonth.of(2026, 12), after.stories.latest!!.month)

        vm.closeStory()
        assertEquals(StoryUiState.Closed, vm.storyState.first { it == StoryUiState.Closed })
    }

    @Test
    fun aFailedSeenWriteLeavesTheStoryOpenAtItsShareCard() = runTest(dispatcher) {
        val vm = storyViewModel { throw IOException("disk full") }

        vm.openStory(YearMonth.of(2026, 12), atShare = true)

        assertTrue((vm.storyState.first { it is StoryUiState.Open } as StoryUiState.Open).atShare)
    }

    private fun storyViewModel(seen: Flow<String?> = flowOf(null), markSeen: suspend (String) -> Unit) = HistoryViewModel(
        FakeHistory(
            flowOf(StoryFixtures.history),
            StoryFixtures.listening,
            StoryFixtures.nightPlays(StoryFixtures.night.atTime(1, 41).toInstant(ZoneOffset.UTC).toEpochMilli()),
        ),
        zoneId = { ZoneOffset.UTC },
        now = { StoryFixtures.today },
        storySeen = seen,
        markStorySeen = markSeen,
    ).also { created += it }

    private fun viewModel() = HistoryViewModel(FakeHistory(history), zoneId = { ZoneOffset.UTC }, now = { LocalDate.of(2026, 10, 30) }).also { created += it }

    private fun item(id: String, completed: Boolean) = ListeningHistoryItem(
        episodeId = id,
        podcastId = "show",
        episodeTitle = "Episode $id",
        episodeImageUrl = null,
        podcastImageUrl = null,
        episodeAudioUrl = null,
        podcastName = "Show $id",
        progressMs = 60_000L,
        durationMs = 600_000L,
        isCompleted = completed,
        isLiked = false,
        lastPlayedAt = 1_793_000_000_000L,
    )

    private class FakeHistory(
        private val history: Flow<List<ListeningHistoryItem>>,
        private val listening: List<ListeningDayEpisode> = emptyList(),
        private val plays: List<ListeningPlay> = emptyList(),
    ) : ListeningHistoryPort {
        override fun observeHistoryTimeline(): Flow<List<ListeningHistoryItem>> = history

        override fun observeFullHistoryTimeline(): Flow<List<ListeningHistoryItem>> = history

        override fun observeListeningByDay(): Flow<List<ListeningDayEpisode>> = flowOf(listening)

        override suspend fun playsOnDay(localDay: Long): List<ListeningPlay> = plays.takeIf { localDay == StoryFixtures.night.toEpochDay() }.orEmpty()

        override suspend fun listeningByHour(fromDay: Long, toDay: Long): List<Long> {
            hoursAsked += fromDay to toDay
            return List(24) { 0L }
        }

        val hoursAsked = mutableListOf<Pair<Long, Long>>()

        override fun observePlayedShows(): Flow<List<ListeningPlayedShow>> = flowOf(emptyList())

        override fun observeInsights(period: ListeningPeriod): Flow<ListeningInsightSummary> = flowOf()

        override suspend fun removeHistoryItem(episodeId: String): ListeningHistoryRemoval? = null

        override suspend fun restoreHistoryRemoval(removal: ListeningHistoryRemoval) = Unit

        override suspend fun clearHistory() = Unit

        override suspend fun maintainListeningAnalytics() = Unit
    }
}
