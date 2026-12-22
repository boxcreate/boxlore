package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.story.StoryFixtures.MINUTE
import cx.aswin.boxlore.feature.history.story.StoryFixtures.day
import cx.aswin.boxlore.feature.history.story.StoryFixtures.days
import cx.aswin.boxlore.feature.history.story.StoryFixtures.item
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The patterns a monthly story tells: what each one finds, and when there is nothing to tell. */
class StoryPatternsTest {
    private val december = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!

    @Test
    fun aGenreThatGrewAsAnotherShrankTookOver() {
        val change = december.insight<StoryInsight.Changed>()!!

        assertEquals(ChangeKind.TOOK_OVER, change.kind)
        assertEquals("Fiction", change.main.name)
        assertEquals("Technology", change.lost!!.name)
        // The rest is one group, and the one that grew comes last.
        assertEquals("Fiction", change.groups.last().name)
        assertEquals(change.totalMs, change.groups.sumOf { it.ms })
        assertEquals(change.previousMs, change.groups.sumOf { it.previousMs })
    }

    @Test
    fun aMonthIsNotComparedWithOneThatWasOnlyPartlyTimed() {
        val late = StoryFixtures.listening.filter { it.localDay >= LocalDate.of(2026, 11, 9).toEpochDay() }

        assertNull(patterns(late).filterIsInstance<StoryInsight.Changed>().firstOrNull())
    }

    @Test
    fun withTheSameMixOnlyAClearDifferenceInListeningIsAChange() {
        fun change(november: Long, december: Long) = patterns(days(11, 1..10, "ct", november) + days(12, 1..10, "ct", december)).filterIsInstance<StoryInsight.Changed>().firstOrNull()

        assertEquals(ChangeKind.MORE, change(30, 60)!!.kind)
        assertEquals(ChangeKind.LESS, change(60, 30)!!.kind)
        assertNull(change(60, 66))
    }

    @Test
    fun aGroupIsOnlySaidToMoveTheMostWhenNothingUnknownMovedMore() {
        val played = StoryFixtures.played + StoryFixtures.show("none", "A show without a genre", genre = null)
        fun change(vararg december: Pair<String, Long>): StoryInsight.Changed {
            val listening = listOf("vc", "ct").flatMap { days(11, 1..5, it, 60) } + december.flatMap { (id, minutes) -> days(12, 1..5, id, minutes) }
            return StoryPatterns.all(StoryLogic.monthData(YearMonth.of(2026, 12), StoryInput(emptyList(), listening, played))!!).filterIsInstance<StoryInsight.Changed>().single()
        }

        // Technology grew by half an hour, listening without a genre by four and a half.
        val unknown = change("vc" to 66, "ct" to 60, "none" to 54)
        assertEquals(ChangeKind.MORE to "Technology", unknown.kind to unknown.main.name)
        assertFalse(unknown.mainMovedMost)
        assertTrue(change("vc" to 80, "ct" to 90).mainMovedMost)
        assertTrue(change("vc" to 10, "ct" to 50).mainMovedMost)
    }

    @Test
    fun theGroupTheCardIsAboutComesLastEvenWhenItIsGone() {
        val gone = patterns(days(11, 1..10, "ct", 60) + days(11, 1..10, "vc", 30) + days(12, 1..10, "vc", 30)).filterIsInstance<StoryInsight.Changed>().single()

        assertEquals(ChangeKind.LESS to "True Crime", gone.kind to gone.main.name)
        // Its label goes under its thin end, where no other band is.
        assertEquals(gone.main, gone.groups.last())
        assertEquals(0L, gone.groups.last().ms)
    }

    @Test
    fun twoShowsWithOneNameStayTwo() {
        val played = listOf("a", "b").map { StoryFixtures.show(it, "The Daily", genre = null) } + StoryFixtures.show("c", "Serial", genre = null)
        val listening = listOf("a", "b", "c").flatMap { days(11, 1..5, it, 60) } + days(12, 1..5, "a", 120) + days(12, 1..5, "b", 60) + days(12, 1..5, "c", 60)
        val change = StoryLogic.monthData(YearMonth.of(2026, 12), StoryInput(emptyList(), listening, played))!!.let(StoryPatterns::all).filterIsInstance<StoryInsight.Changed>().single()

        assertEquals(listOf("The Daily", "The Daily", "Serial").sorted(), change.groups.mapNotNull { it.name }.sorted())
        assertEquals("a", change.main.shows.single().podcastId)
        assertEquals(600 * MINUTE, change.main.ms)
    }

    @Test
    fun oneShowNeedsMoreThanHalfOfTheMonthAmongAtLeastThree() {
        fun top(minutes: Long, others: List<String>) = patterns(days(12, 1..5, "ct", minutes) + others.flatMap { days(12, 1..2, it, 100) }).filterIsInstance<StoryInsight.OneShow>().firstOrNull()

        val found = top(100, listOf("dc", "vc"))!!
        assertEquals("ct", found.top.podcastId)
        assertEquals(2, found.otherCount)
        assertNull(top(80, listOf("dc", "vc")))
        assertNull(top(100, listOf("dc")))
    }

    @Test
    fun finishesAreShowsNearlyAlwaysHeardToTheEndAndTheOneThatGotAway() {
        val finishes = december.insight<StoryInsight.Finishes>()!!

        assertEquals(listOf("ct" to 5, "dc" to 4, "vc" to 8), finishes.finishers.map { it.show.podcastId to it.finished })
        assertEquals(2, finishes.perfect.size)
        assertEquals("Episode vc-12-9" to 5 * MINUTE, finishes.gotAway!!.let { it.title to it.leftAtMs })
    }

    @Test
    fun theBingeIsTheDayWithTheMostOfOneShow() {
        val binge = december.insight<StoryInsight.Binge>()!!

        assertEquals(StoryFixtures.night, binge.date)
        assertEquals(10, binge.episodes.size)
        assertNull(binge.times)
        // Three short clips in a day are no binge.
        assertTrue(patterns((0..2).map { day(12, 5, "ct", 10, episode = "clip-$it") } + days(12, 6..9, "dc", 30)).none { it is StoryInsight.Binge })
    }

    @Test
    fun theBingeRanOnItsOwnOnlyWhenEveryPlayAfterTheFirstDid() {
        val start = StoryFixtures.night.atTime(1, 41).toInstant(ZoneOffset.UTC).toEpochMilli()
        val plays = StoryFixtures.nightPlays(start)
        fun times(of: List<cx.aswin.boxlore.core.model.ListeningPlay>) = StoryLogic.withPlays(december, of, ZoneOffset.UTC).insight<StoryInsight.Binge>()!!.times

        val alone = times(plays)!!
        assertTrue(alone.oneTap && alone.inOneGo && alone.lateNight)
        assertEquals(start to plays.last().endedAt, alone.startedAt to alone.endedAt)

        // One part picked by hand: still in one go, but not one tap.
        val picked = times(plays.mapIndexed { index, play -> if (index == 4) play.copy(startedByItself = false) else play })!!
        assertFalse(picked.oneTap)
        assertTrue(picked.inOneGo)
        // The next part a minute later: a listener may have started it.
        assertFalse(times(plays.mapIndexed { index, play -> if (index < 5) play else play.copy(startedAt = play.startedAt + MINUTE, endedAt = play.endedAt + MINUTE) })!!.oneTap)
        // A clip picked by hand between two parts is another tap, though it isn't part of the binge.
        val clip = plays[4].copy(episodeId = "clip", podcastId = "ct", startedAt = plays[4].endedAt, endedAt = plays[4].endedAt + 500L, startedByItself = false)
        val interrupted = times(plays + clip)!!
        assertFalse(interrupted.oneTap)
        assertEquals(alone.startedAt to alone.endedAt, interrupted.startedAt to interrupted.endedAt)
        // Another phone played part of it, so the clock times aren't known.
        assertNull(times(plays.drop(3)))
    }

    @Test
    fun dayPartsNeedADifferentShowInEach() {
        fun row(day: Int, id: String, morning: Long, night: Long) = day(12, day, id, morning + night).copy(morningMs = morning * MINUTE, nightMs = night * MINUTE)
        val split = patterns((1..5).flatMap { listOf(row(it, "vc", 30, 5), row(it, "sh", 2, 40)) }).filterIsInstance<StoryInsight.DayParts>().single()

        assertEquals(DayPart.MORNING to "vc", split.first.part to split.first.show.podcastId)
        assertEquals(DayPart.NIGHT to "sh", split.second.part to split.second.show.podcastId)
        assertTrue(patterns((1..5).flatMap { listOf(row(it, "vc", 30, 40), row(it, "sh", 2, 5)) }).none { it is StoryInsight.DayParts })
    }

    @Test
    fun aWeekIsForTheWeekendForWeekdaysOrNeither() {
        // December 5, 2026 is a Saturday.
        fun week(weekend: Long, weekday: Long) = patterns(listOf(5, 6, 12, 13).map { day(12, it, "ct", weekend) } + (7..11).map { day(12, it, "ct", weekday) }).filterIsInstance<StoryInsight.Week>().firstOrNull()

        assertTrue(week(60, 10)!!.weekend)
        assertEquals(240 * MINUTE, week(60, 10)!!.onThoseDaysMs)
        assertFalse(week(2, 60)!!.weekend)
        assertNull(week(30, 60))
    }

    @Test
    fun lengthComparesShortEpisodesWithLongOnes() {
        val rows = (1..8).map { day(12, it, "ct", 20) }
        fun lengths(longFinished: Boolean) = patterns(rows, rows.mapIndexed { index, row -> item(row, finished = index < 4 || longFinished, progress = 15, duration = if (index < 4) 20 else 60) }).filterIsInstance<StoryInsight.Length>().firstOrNull()

        val short = lengths(longFinished = false)!!
        assertTrue(short.shortWins)
        assertEquals(4 to 4, short.short.size to short.long.size)
        assertNull(lengths(longFinished = true))
    }

    @Test
    fun aShowThatWentQuietHasItsLastDayAndTheEpisodeToGoBackTo() {
        val quiet = december.insight<StoryInsight.WentQuiet>()!!

        assertEquals("rh", quiet.show.podcastId)
        assertEquals(LocalDate.of(2026, 11, 20), quiet.lastPlayed)
        assertEquals("rh-11-20", quiet.resume!!.episodeId)
        assertEquals(19 * MINUTE, quiet.remainingMs)
        assertFalse(quiet.backSince)

        // Played again in January: the story says it skipped December, not that it's gone.
        val back = StoryFixtures.listening + day(12, 31, "rh", 40).copy(localDay = LocalDate.of(2027, 1, 1).toEpochDay())
        assertTrue(patterns(back, StoryFixtures.history).filterIsInstance<StoryInsight.WentQuiet>().single().backSince)
    }

    @Test
    fun briefsClipsAndShowsWithoutANameSayNothingAboutTaste() {
        val rows = days(12, 1..4, "ct", 30) + day(12, 5, "dc", 0).copy(consumedMs = 30_000L) + day(12, 6, "unknown", 90) + day(12, 7, "briefing_us", 90)

        // Only four episodes are left: too few for a story.
        assertNull(StoryLogic.build(StoryFixtures.december, StoryFixtures.input(rows)))
        assertNotNull(december.lead)
    }

    /** Every pattern found in December for [listening], before the strongest are picked. */
    private fun patterns(listening: List<ListeningDayEpisode>, history: List<cx.aswin.boxlore.core.model.ListeningHistoryItem> = emptyList()): List<StoryInsight> =
        StoryLogic.monthData(YearMonth.of(2026, 12), StoryFixtures.input(listening, history))?.let(StoryPatterns::all).orEmpty()
}
