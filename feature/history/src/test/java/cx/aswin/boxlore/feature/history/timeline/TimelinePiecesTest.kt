package cx.aswin.boxlore.feature.history.timeline

import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Jump to a day's calendar (A2), the fast scroller, the Timeline's words for time and its list entries. */
class TimelinePiecesTest {
    @Test
    fun `the Days and Shows toggle keeps its 40dp height only when both halves fit side by side`() {
        assertEquals(40.dp, groupingToggleHeight(available = 300.dp, wanted = 180.dp))
        assertEquals(40.dp, groupingToggleHeight(available = 180.dp, wanted = 180.dp))
        // Narrower than it asks for, the selector may stack its options; a fixed height would hide the second.
        assertNull(groupingToggleHeight(available = 179.dp, wanted = 180.dp))
    }

    @Test
    fun calendarShadesFollowTheBoardsDays() {
        assertEquals(0, HistoryCalendarLogic.level(0L, played = false))
        assertEquals(1, HistoryCalendarLogic.level(0L, played = true))
        assertEquals(1, HistoryCalendarLogic.level(30 * MINUTE, played = true))
        assertEquals(2, HistoryCalendarLogic.level(35 * MINUTE, played = true))
        assertEquals(2, HistoryCalendarLogic.level(55 * MINUTE, played = true))
        assertEquals(3, HistoryCalendarLogic.level(60 * MINUTE, played = true))
        assertEquals(3, HistoryCalendarLogic.level(168 * MINUTE, played = true))
    }

    @Test
    fun october2026StartsOnThursdayInAMondayFirstWeek() {
        val cells = HistoryCalendarLogic.cells(YearMonth.of(2026, 10))

        assertEquals(3, cells.takeWhile { it == null }.size)
        assertEquals(LocalDate.of(2026, 10, 1), cells[3])
        assertEquals(34, cells.size)
    }

    @Test
    fun theCalendarGoesBackToTheFirstListen() {
        val current = YearMonth.of(2026, 10)

        assertEquals(YearMonth.of(2026, 3), HistoryCalendarLogic.earliestMonth(LocalDate.of(2026, 3, 9), current))
        assertEquals(current, HistoryCalendarLogic.earliestMonth(null, current))
    }

    @Test
    fun theThumbFollowsTheListAndADragReachesEveryItem() {
        assertEquals(0f, TimelineScrollerLogic.fraction(0, 100, 10))
        assertEquals(0.5f, TimelineScrollerLogic.fraction(45, 100, 10))
        assertEquals(1f, TimelineScrollerLogic.fraction(95, 100, 10))
        assertEquals(0, TimelineScrollerLogic.indexAt(0f, 100, 10))
        assertEquals(90, TimelineScrollerLogic.indexAt(1f, 100, 10))
        assertFalse(TimelineScrollerLogic.isLongEnough(20, 10))
        assertTrue(TimelineScrollerLogic.isLongEnough(30, 10))
    }

    @Test
    fun lengthsReadInWholeMinutesAndDaysByName() {
        assertNull(TimelineTime.hoursMinutes(59_000L))
        assertEquals(0L to 23L, TimelineTime.hoursMinutes(23 * MINUTE + 59_000L))
        assertEquals(2L to 48L, TimelineTime.hoursMinutes(168 * MINUTE))
        val today = LocalDate.of(2026, 10, 30)
        assertEquals(TimelineTime.DayTitle.Today, TimelineTime.dayTitleParts(today, today))
        assertEquals(TimelineTime.DayTitle.Yesterday, TimelineTime.dayTitleParts(today.minusDays(1), today))
    }

    @Test
    fun aJumpLandsOnItsDayElseTheNearestLaterDayWhereItsEpisodesWereLastPlayed() {
        val day = { date: LocalDate -> TimelineDay(date, 0L, listOf(HistoryTimelineLogic.episodeOf(item("e$date")))) }
        val month =
            TimelineMonth(YearMonth.of(2026, 10), 3, 0L, listOf(day(LocalDate.of(2026, 10, 28)), day(LocalDate.of(2026, 10, 20)), day(LocalDate.of(2026, 10, 3))), emptyList())
        val content = TimelineContent(emptyList(), 0, listOf(month), emptyMap(), emptySet(), LocalDate.of(2026, 10, 3), false)
        val entries = timelineEntries(TimelineTabState(content, TimelineFilter.ALL, TimelineGrouping.DAYS, "", LocalDate.of(2026, 10, 30)))

        val landed = { target: LocalDate -> (entries[timelineIndexFor(entries, target)!!] as? TimelineEntry.Day)?.day?.date }
        assertEquals(LocalDate.of(2026, 10, 20), landed(LocalDate.of(2026, 10, 20)))
        // Listened on the 23rd but last played on the 28th: that's where the episode is.
        assertEquals(LocalDate.of(2026, 10, 28), landed(LocalDate.of(2026, 10, 23)))
        assertEquals(LocalDate.of(2026, 10, 3), landed(LocalDate.of(2026, 10, 1)))
        // After the newest day: the newest day.
        assertEquals(LocalDate.of(2026, 10, 28), landed(LocalDate.of(2026, 10, 30)))
        assertEquals(entries.map { it.key }.distinct(), entries.map { it.key })
    }

    @Test
    fun jumpBackInFoldsInsteadOfLeavingTheListSoTheToggleKeepsItsRow() {
        val day = TimelineDay(LocalDate.of(2026, 10, 28), 0L, listOf(HistoryTimelineLogic.episodeOf(item("e1"))))
        val month = TimelineMonth(YearMonth.of(2026, 10), 1, 0L, listOf(day), emptyList())
        val content = TimelineContent(listOf(HistoryTimelineLogic.episodeOf(item("e1"))), 1, listOf(month), emptyMap(), emptySet(), day.date, false)
        val today = LocalDate.of(2026, 10, 30)
        val state = { grouping: TimelineGrouping, query: String -> TimelineTabState(content, TimelineFilter.ALL, grouping, query, today) }
        val head = { s: TimelineTabState -> timelineEntries(s).take(4).map { it.key } }

        val expected = listOf("search", "jump_back_in", "chips", "month_2026-10")
        assertEquals(expected, head(state(TimelineGrouping.DAYS, "")))
        assertEquals(expected, head(state(TimelineGrouping.SHOWS, "")))
        assertEquals(expected, head(state(TimelineGrouping.DAYS, "ripper")))
        assertTrue(timelineShowsJumpBackIn(state(TimelineGrouping.DAYS, "")))
        assertFalse(timelineShowsJumpBackIn(state(TimelineGrouping.SHOWS, "")))
        assertFalse(timelineShowsJumpBackIn(state(TimelineGrouping.DAYS, "ripper")))

        val nothingInProgress = TimelineTabState(content.copy(jumpBackIn = emptyList()), TimelineFilter.ALL, TimelineGrouping.DAYS, "", today)
        assertFalse(timelineEntries(nothingInProgress).any { it is TimelineEntry.JumpBackIn })
        assertFalse(timelineShowsJumpBackIn(nothingInProgress))
    }

    @Test
    fun aLongRunOfOneShowFoldsIntoABlockUntilItIsOpened() {
        val run = (1..4).map { item("s$it", podcast = "sherlock") }
        val state = dayState(listOf(item("a"), *run.toTypedArray(), item("b"), item("s5", podcast = "sherlock")))

        assertEquals(listOf("day_2026-10-28", "episode_a", "run_s4", "episode_b", "episode_s5"), dayKeys(state))
        // Its key comes from the episode it began with: a fifth in a row keeps an opened run open.
        val opened = state.copy(openRuns = setOf("run_s4"))
        assertEquals(listOf("day_2026-10-28", "episode_a", "run_s4") + run.map { "episode_${it.episodeId}" } + listOf("episode_b", "episode_s5"), dayKeys(opened))
        // A filter or a search is after episodes, and three in a row are no run.
        assertFalse(dayKeys(state.copy(filter = TimelineFilter.FINISHED)).any { it.startsWith("run") })
        assertFalse(dayKeys(state.copy(query = "s")).any { it.startsWith("run") })
        assertFalse(dayKeys(dayState(run.take(3))).any { it.startsWith("run") })
    }

    @Test
    fun onlyTheFirstRowOfADayCarriesTheDay() {
        val rows = timelineEntries(dayState(listOf(item("a"), item("b"), item("c")))).filterIsInstance<TimelineEntry.Episode>().map { it.place }

        assertEquals(listOf(true, false, false), rows.map { it.day != null })
        assertEquals(listOf(true, false, false), rows.map { it.first })
        assertEquals(listOf(false, false, true), rows.map { it.last })
    }

    @Test
    fun aRunSaysWhenItBeganOnlyWhenThatWasWithinADay() {
        val hour = 3_600_000L
        val episodes = { began: Long -> listOf(item("late").copy(lastPlayedAt = 100 * hour), item("early").copy(firstPlayedAt = began, lastPlayedAt = 97 * hour)).map(HistoryTimelineLogic::episodeOf) }

        assertEquals(96 * hour, TimelineRun(episodes(96 * hour)).startedAt)
        assertEquals(100 * hour, TimelineRun(episodes(96 * hour)).endedAt)
        // Begun days before the rest: the run didn't take that long.
        assertNull(TimelineRun(episodes(20 * hour)).startedAt)
    }

    @Test
    fun theBiggestDayOfAMonthStandsOutOnceThereAreThreeToCompare() {
        val days = listOf(28 to 10L, 20 to 90L, 3 to 40L).map { (day, minutes) -> TimelineDay(LocalDate.of(2026, 10, day), minutes * MINUTE, listOf(HistoryTimelineLogic.episodeOf(item("e$day")))) }
        val looks = { shown: List<TimelineDay> ->
            val month = TimelineMonth(YearMonth.of(2026, 10), shown.size, 0L, shown, emptyList())
            shown.indices.map { TimelineDays.look(month, it, newest = it == 0) }
        }

        assertEquals(listOf(DayLook.LATEST, DayLook.BIGGEST, DayLook.PLAIN), looks(days))
        assertEquals(listOf(DayLook.LATEST, DayLook.PLAIN), looks(days.take(2)))
    }

    private fun dayState(items: List<ListeningHistoryItem>): TimelineTabState {
        val day = TimelineDay(LocalDate.of(2026, 10, 28), 0L, items.map(HistoryTimelineLogic::episodeOf))
        val month = TimelineMonth(YearMonth.of(2026, 10), items.size, 0L, listOf(day), emptyList())
        return TimelineTabState(TimelineContent(emptyList(), 0, listOf(month), emptyMap(), emptySet(), day.date, false), TimelineFilter.ALL, TimelineGrouping.DAYS, "", LocalDate.of(2026, 10, 30))
    }

    private fun dayKeys(state: TimelineTabState) = timelineEntries(state).map { it.key }.dropWhile { !it.startsWith("day_") }

    private fun item(id: String, podcast: String = "show") = ListeningHistoryItem(id, podcast, "Episode", null, null, null, "Show", 0L, 0L, false, false, 0L)

    private companion object {
        const val MINUTE = 60_000L
    }
}
