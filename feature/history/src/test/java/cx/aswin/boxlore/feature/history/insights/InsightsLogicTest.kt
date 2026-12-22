package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What the Insights tab tells about a period. */
class InsightsLogicTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 10, 30)

    @Test
    fun timeListenedComparesWithThePeriodBefore() {
        val content = build((19..28).map { day(it, "dd", minutes = 30) } + day(2, "dd", minutes = 600, month = 9) + day(30, "ct", minutes = 23))

        assertEquals(323 * MINUTE, content.time.totalMs)
        assertEquals(323 * MINUTE / 30, content.time.perDayMs)
        assertEquals(600 * MINUTE, content.time.previousMs)
        assertTrue(content.hasEnoughTiming)
    }

    @Test
    fun aPeriodBeforeThatWasBarelyTimedIsNotCompared() {
        // The 30 days before begin on September 1.
        assertEquals(10 * MINUTE, build(listOf(day(5, "dd", 10, month = 9))).time.previousMs)
        assertNull(build(listOf(day(6, "dd", 10, month = 9))).time.previousMs)
        assertNull(build(listOf(day(1, "dd", 10, month = 9)), period = ListeningPeriod.ALL).time.previousMs)
    }

    @Test
    fun theStreakSaysWhatItTakesToKeepOrBeatIt() {
        fun streak(vararg days: Int) = InsightsParts.streak(days.map { LocalDate.of(2026, 10, it) }.toSet(), today)

        assertEquals(StreakState.BROKEN to 0, streak(25, 26, 28).let { it.state to it.days })
        assertEquals(StreakState.WAITING to 2, streak(28, 29).let { it.state to it.days })
        assertEquals(StreakState.BEHIND to 2, streak(1, 2, 3, 29, 30).let { it.state to it.days })
        assertEquals(StreakState.LEVEL to 2, streak(1, 2, 29, 30).let { it.state to it.days })
        assertEquals(StreakState.LONGEST to 3, streak(1, 2, 28, 29, 30).let { it.state to it.days })
        assertEquals(3, streak(1, 2, 3, 29, 30).best)
        // The last seven days, today last.
        assertEquals(listOf(false, false, false, false, true, false, true), streak(3, 28, 30).week.map { it.listened })
    }

    @Test
    fun theBusiestHourMayFallOutsideThePartOfTheDayThatLeads() {
        // An hour in each hour of the morning, and five at eight in the evening.
        val listening = (20..25).map { day(it, "dd", 110, morning = 60, evening = 50) }

        val clock = build(listening, hours = hours(5 to 60, 6 to 60, 7 to 60, 8 to 60, 9 to 60, 10 to 60, 20 to 300)).clock!!

        assertEquals(ClockKind.MORNING, clock.kind)
        assertEquals(20, clock.peakHour)
        assertEquals(1f, clock.curve[20], 0.001f)
    }

    @Test
    fun onlyListeningKnownToFallInAPartOfTheDayCountsForIt() {
        // Nine hours of plays at night, and a tenth hour known only as the morning's total.
        val listening = (20..28).map { day(it, "dd", 60, night = 60) } + day(29, "dd", 60, morning = 60)

        val clock = build(listening, hours = hours(23 to 540)).clock!!

        assertEquals(ClockKind.NIGHT, clock.kind)
        assertEquals(540 * MINUTE, clock.kindMs)
    }

    @Test
    fun theHourOfThePlaysNamesTheListener() {
        val listening = (20..25).map { day(it, "dd", 60, evening = 20, night = 40) }

        val clock = build(listening, hours = hours(2 to 200, 1 to 40, 20 to 120), played = listOf(show("dd", null, null))).clock!!

        assertEquals(ClockKind.MIDNIGHT, clock.kind)
        assertEquals(2, clock.peakHour)
        assertEquals(240 * MINUTE, clock.kindMs)
        assertEquals("dd", clock.top!!.podcastId)
        assertEquals(1f, clock.curve[2], 0.001f)
    }

    @Test
    fun withoutHoursThePartsOfTheDayNameTheListenerAndNoHourIsClaimed() {
        val evenings = build((20..25).map { day(it, "dd", 60, evening = 40, morning = 20) }).clock!!
        assertEquals(ClockKind.EVENING, evenings.kind)
        assertNull(evenings.peakHour)
        assertEquals(240 * MINUTE, evenings.kindMs)

        // Hours that hold under four fifths of the listening don't stand for all of it.
        assertNull(build((20..25).map { day(it, "dd", 60, evening = 60) }, hours = hours(20 to 100)).clock!!.peakHour)
        assertEquals(ClockKind.ALL_DAY, build((20..25).map { day(it, "dd", 100, morning = 25, afternoon = 25, evening = 25, night = 25) }).clock!!.kind)
        assertNull(build(emptyList()).clock)
    }

    @Test
    fun theGenreThatChangedMostTellsThePeriod() {
        val played = listOf(show("tech", null, "Technology"), show("fic", null, "Fiction"), show("news", null, "News"))
        // September: 10 hours of tech, 20 minutes of fiction. October: 9 hours of tech, 5 of fiction.
        val september = listOf(day(1, "tech", 600, month = 9), day(2, "fic", 20, month = 9))

        val risen = build(september + day(10, "tech", 540) + day(11, "fic", 300) + day(12, "news", 5), played = played).genres!!
        assertEquals(GenreMove.NEW to "Fiction", risen.move to risen.main.genre)
        assertEquals(20 * MINUTE, risen.main.previousMs)
        // Tech beside it; five minutes of news aren't worth a tile.
        assertEquals(listOf("Technology"), risen.others.map { it.genre })

        val fallen = build(september + day(10, "tech", 120) + day(11, "fic", 20), played = played).genres!!
        assertEquals(GenreMove.SHRANK to "Technology", fallen.move to fallen.main.genre)

        val steady = build(september + day(10, "tech", 590) + day(11, "fic", 30), played = played).genres!!
        assertEquals(GenreMove.LEADS to "Technology", steady.move to steady.main.genre)
    }

    @Test
    fun aGenreWithNothingToCompareWithLeadsAndUnknownGenresSayNothing() {
        val listening = listOf(day(20, "tech", 60), day(21, "x", 60))

        val known = build(listening, played = listOf(show("tech", null, "Technology"), show("x", null, "News"))).genres!!
        assertEquals(GenreMove.LEADS, known.move)
        assertNull(known.main.previousMs)
        assertNull(build(listening, played = listOf(show("tech", null, "Technology"), show("x", null, null))).genres)
    }

    @Test
    fun theMonthFindsItsBigDayAndTheShowMostOfItWentTo() {
        val played = listOf(show("dd", null, null), show("ct", null, null))
        val month = build(listOf(day(3, "ct", 35), day(20, "dd", 40), day(28, "dd", 100), day(28, "ct", 30)), played = played).month

        assertEquals(BigDay(LocalDate.of(2026, 10, 28), 130 * MINUTE, "Show dd", shows = 2), month.big)
        assertEquals(setOf(3, 20, 28), month.listened.keys.map { it.dayOfMonth }.toSet())
        // October 1, 2026 is a Thursday: three empty cells before it.
        assertEquals(3, month.cells.takeWhile { it == null }.size)

        // No show had half of the day; and two days are too few to call one big.
        assertNull(build(listOf(day(1, "a", 5), day(2, "a", 5), day(3, "a", 30), day(3, "b", 30), day(3, "c", 30))).month.big!!.mostly)
        assertNull(build(listOf(day(3, "dd", 35), day(20, "dd", 400))).month.big)
    }

    @Test
    fun recordsCountTheEpisodesOfTheFullestDay() {
        val full = listOf(day(20, "dd", 5, episode = "a"), day(20, "dd", 5, episode = "b"), day(20, "ct", 5, episode = "c"), day(21, "dd", 90))

        assertEquals(3, build(full).records.mostInOneDay)
        // One episode a day is no record.
        assertEquals(0, build(listOf(day(20, "dd", 5), day(21, "dd", 5))).records.mostInOneDay)
    }

    @Test
    fun theLastThreeLeftPartwayAreListedWithoutBriefs() {
        val history = (21..25).map { item("e$it", "dd", playedDay = it) } + item("done", "dd", playedDay = 27, finished = true) + item("briefing_us_2026-10-26", "briefing_daily", playedDay = 26)

        val left = build(emptyList(), history).leftHanging

        assertEquals(listOf("e25", "e24", "e23"), left.latest.map { it.item.episodeId })
        assertEquals(5, left.count)
    }

    @Test
    fun allStartsTodayWhenTheFirstTimedDayIsLaterThanToday() {
        // A clock change, or a phone in a timezone ahead: listening dated tomorrow.
        val content = build(listOf(day(31, "a", 40), day(30, "a", 20)), period = ListeningPeriod.ALL)

        assertEquals(20 * MINUTE, content.time.totalMs)
        assertEquals(20 * MINUTE, content.time.perDayMs)
        // Without the clamp the range would be the 31st to the 30th, empty, with the same zero totals.
        assertEquals(today..today, InsightsLogic.periodRange(ListeningPeriod.ALL, today, today.plusDays(1)))
    }

    @Test
    fun earlyPlayedDaysCountEveryTimedDayOfAnEpisodeHeardOverSeveral() {
        // One episode heard on the 22nd, 23rd and 24th, last played on the 24th.
        val content = build(listOf(day(22, "a", 5, episode = "e"), day(23, "a", 5, episode = "e"), day(24, "a", 5, episode = "e")), listOf(item("e", "a", playedDay = 24)))

        assertEquals(3, content.early.playedDaysThisMonth)
    }

    @Test
    fun milestonesStepUp() {
        assertEquals(200, InsightsParts.milestone(178).next)
        assertEquals(10, InsightsParts.milestone(0).next)
        assertEquals(1_500, InsightsParts.milestone(1_000).next)
    }

    @Test
    fun withFewTimedDaysHistoryTellsTheStory() {
        val history = (1..4).map { item("e$it", "brief", finished = it <= 3, playedDay = 20 + it) } + item("x", "dd", playedDay = 28)
        val content = build(listOf(day(22, "brief", 5), day(23, "brief", 5)), history)

        assertFalse(content.hasEnoughTiming)
        assertEquals(3, content.early.finished)
        assertEquals(LocalDate.of(2026, 10, 22), content.early.timingSince)
        assertEquals(3, content.early.timedDaysNeeded)
        // Episodes from Oct 21 but listening time only from Oct 22: Insights are limited for now.
        assertTrue(content.early.historyBeforeTiming)
        assertEquals("brief", content.early.showsByEpisodes.first().podcastId)
        assertEquals(5, content.early.playedDaysThisMonth)
    }

    @Test
    fun insightsAreLimitedOnlyWhenTheHistoryGoesBackBeforeTheListeningTime() {
        val since22 = listOf(day(22, "dd", 5))

        assertFalse(build(since22, listOf(item("a", "dd", playedDay = 22), item("b", "dd", playedDay = 25))).early.historyBeforeTiming)
        assertTrue(build(emptyList(), listOf(item("a", "dd", playedDay = 25))).early.historyBeforeTiming)
        assertFalse(build(emptyList()).early.historyBeforeTiming)
        // A first play recorded before timing began counts, even when the last play came after.
        assertTrue(build(since22, listOf(item("a", "dd", firstPlayed = 20, playedDay = 25))).early.historyBeforeTiming)
    }

    private fun build(
        listening: List<ListeningDayEpisode>,
        history: List<ListeningHistoryItem> = emptyList(),
        played: List<ListeningPlayedShow> = emptyList(),
        period: ListeningPeriod = ListeningPeriod.DAYS_30,
        hours: List<Long> = emptyList(),
    ) = InsightsLogic.build(InsightsLogic.Input(history, listening, played, period, today, zone, hours))

    /** Minutes of listening at the given hours, none at the others. */
    private fun hours(vararg minutes: Pair<Int, Int>): List<Long> = minutes.toMap().let { at -> List(24) { (at[it] ?: 0) * MINUTE } }

    @Suppress("LongParameterList")
    private fun day(
        dayOfMonth: Int,
        podcastId: String,
        minutes: Long,
        month: Int = 10,
        episode: String = "$podcastId-$dayOfMonth",
        evening: Long = 0,
        night: Long = 0,
        afternoon: Long = 0,
        morning: Long = 0,
    ) = ListeningDayEpisode(
        localDay = LocalDate.of(2026, month, dayOfMonth).toEpochDay(),
        episodeId = episode,
        podcastId = podcastId,
        consumedMs = minutes * MINUTE,
        sessionCount = 1,
        lastListenedAt = 0L,
        morningMs = morning * MINUTE,
        afternoonMs = afternoon * MINUTE,
        eveningMs = evening * MINUTE,
        nightMs = night * MINUTE,
    )

    @Suppress("LongParameterList")
    private fun item(
        id: String,
        podcastId: String,
        firstPlayed: Int? = null,
        finished: Boolean = false,
        title: String = "Episode $id",
        playedDay: Int = 25,
        month: Int = 10,
    ): ListeningHistoryItem {
        val playedAt = LocalDateTime.of(2026, month, playedDay, 20, 0).toInstant(zone).toEpochMilli()
        val first = firstPlayed?.let { LocalDateTime.of(2026, 10, it, 20, 0).toInstant(zone).toEpochMilli() }
        return ListeningHistoryItem(
            episodeId = id,
            podcastId = podcastId,
            episodeTitle = title,
            episodeImageUrl = null,
            podcastImageUrl = null,
            episodeAudioUrl = null,
            podcastName = "Show $podcastId",
            progressMs = if (finished) 0L else 60_000L,
            durationMs = 600_000L,
            isCompleted = finished,
            isLiked = false,
            lastPlayedAt = playedAt,
            firstPlayedAt = first,
            finishedAt = if (finished) first?.plus(3_600_000L) ?: playedAt else null,
        )
    }

    private fun show(podcastId: String, image: String?, genre: String?) = ListeningPlayedShow(podcastId, "Show $podcastId", image, genre, 0L, 0L)

    private companion object {
        const val MINUTE = 60_000L
    }
}
