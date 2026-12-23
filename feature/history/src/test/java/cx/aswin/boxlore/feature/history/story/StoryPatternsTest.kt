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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Everything a monthly story can tell: what each finding needs, and when it isn't so. */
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
            return everything(StoryLogic.monthData(YearMonth.of(2026, 12), StoryInput(emptyList(), listening, played, ZoneOffset.UTC))!!).filterIsInstance<StoryInsight.Changed>().single()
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
        val change = StoryLogic.monthData(YearMonth.of(2026, 12), StoryInput(emptyList(), listening, played, ZoneOffset.UTC))!!.let(::everything).filterIsInstance<StoryInsight.Changed>().single()

        assertEquals(listOf("The Daily", "The Daily", "Serial").sorted(), change.groups.mapNotNull { it.name }.sorted())
        assertEquals("a", change.main.shows.single().podcastId)
        assertEquals(600 * MINUTE, change.main.ms)
    }

    @Test
    fun theMostPlayedShowSaysHowLongItHasLed() {
        val twoShows = StoryInsight.OneShow(1f, StoryShow("ct", "ct", null, 3L), emptyList(), otherCount = 1, totalMs = 4L)
        // Without timing, three of four episodes aren't "75% of my listening".
        assertEquals(listOf(0.75f, null), listOf(true, false).map(twoShows::partOfListening))
        fun top(listening: List<ListeningDayEpisode>) = StoryFacts.mostPlayed(StoryLogic.monthData(StoryFixtures.december, StoryFixtures.input(listening))!!)
        val october = days(10, 1..5, "ct", 60)
        val november = days(11, 1..5, "ct", 60)

        val led = top(october + november + days(12, 1..5, "ct", 60) + days(12, 1..2, "vc", 60))
        assertEquals(3 to null, led.monthsLed to led.tookOverFrom)
        assertTrue(led.overHalf)
        // Another show led the month before; and a month in between ends the row.
        assertEquals("ct", top(november + days(12, 1..5, "vc", 60)).tookOverFrom?.podcastId)
        assertEquals(1, top(october + days(12, 1..5, "ct", 60)).monthsLed)
    }

    @Test
    fun finishesAreShowsNearlyAlwaysHeardToTheEnd() {
        val finishes = StoryPatterns.finishes(StoryLogic.monthData(StoryFixtures.december, StoryFixtures.input)!!)!!

        assertEquals(listOf("ct" to 5, "dc" to 4, "vc" to 8), finishes.finishers.map { it.show.podcastId to it.finished })
        assertEquals(2, finishes.perfect.size)
    }

    @Test
    fun anEpisodeSkippedToItsEndIsNotFinished() {
        // Regression: episodes marked as completed after a few minutes made "you finish what you start".
        val rows = days(12, 1..5, "ct", 60) + days(12, 6..10, "ct", 6)
        fun rate(firstPlayed: LocalDate, progress: Long = 0) = everything(StoryLogic.monthData(StoryFixtures.december, StoryFixtures.input(rows, rows.map { item(it, finished = true, progress = progress, duration = 60).copy(firstPlayedAt = firstPlayed.atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()) }))!!)
            .let { all -> all.filterIsInstance<StoryInsight.Compared>().single { it.kind == ComparedKind.FINISH_RATE }.yours to all.any { it is StoryInsight.ShowIs && it.role == ShowRole.TO_THE_END } }

        assertEquals(0.5f to false, rate(LocalDate.of(2026, 12, 1)))
        // Nor when its position stayed at the end.
        assertEquals(0.5f to false, rate(LocalDate.of(2026, 12, 1), progress = 60))
        // Started before listening was timed, how much was heard isn't known: the history's word counts.
        assertEquals(1f to true, rate(LocalDate.of(2026, 10, 1)))
        // Episodes marked as played by hand aren't in the history: with two of ten unknown, there is no rate to tell.
        assertTrue(patterns(rows, rows.drop(2).map { item(it, finished = true, progress = 0, duration = 60) }).none { it is StoryInsight.Compared && it.kind == ComparedKind.FINISH_RATE })
    }

    @Test
    fun aShowIsWhatTheListenerMakesOfIt() {
        fun roles(rows: List<ListeningDayEpisode>, id: String, history: List<cx.aswin.boxlore.core.model.ListeningHistoryItem> = emptyList()) =
            patterns(rows, history).filterIsInstance<StoryInsight.ShowIs>().filter { it.month.show.podcastId == id }.associate { it.role to it.month }
        val others = days(12, 1..10, "vc", 30)

        // Played on eight of the ten days something was.
        val habit = roles(days(12, 1..8, "ct", 30) + others, "ct").getValue(ShowRole.HABIT)
        assertEquals(8 to 10, habit.days.size to habit.listenedDays)
        assertTrue(ShowRole.HABIT !in roles(days(12, 1..4, "ct", 30) + others, "ct"))
        assertTrue(ShowRole.HABIT !in roles(days(12, 1..8, "ct", 30), "ct"), "the only show goes without saying")

        // Older episodes, or all within a week of release.
        fun released(new: Boolean) = days(12, 1..6, "ct", 30).map { it.copy(releaseKnownMs = it.consumedMs, newReleaseMs = if (new) it.consumedMs else 0L) }
        assertEquals(6, roles(released(new = false) + others, "ct").getValue(ShowRole.ARCHIVE).fresh.count { !it })
        assertEquals(6, roles(released(new = true) + others, "ct").getValue(ShowRole.DAY_ONE).fresh.count { it })

        // At night, unlike the rest; when everything is played at night it says nothing about the show.
        fun atNight(rows: List<ListeningDayEpisode>) = rows.map { it.copy(nightMs = it.consumedMs) }
        assertEquals(DayPart.NIGHT, roles(atNight(days(12, 1..4, "ct", 30)) + others.map { it.copy(morningMs = it.consumedMs) }, "ct").getValue(ShowRole.CLOCK).part)
        assertTrue(ShowRole.CLOCK !in roles(atNight(days(12, 1..4, "ct", 30) + others), "ct"))

        // All of them finished, or hardly any.
        val rows = days(12, 1..5, "ct", 30)
        fun finished(count: Int) = rows.mapIndexed { index, row -> item(row, finished = index < count, progress = 10, duration = 60) }
        assertEquals(5, roles(rows + others, "ct", finished(5)).getValue(ShowRole.TO_THE_END).finished)
        assertEquals(1, roles(rows + others, "ct", finished(1)).getValue(ShowRole.DIP_IN).finished)
        assertTrue(roles(rows + others, "ct", finished(3)).keys.none { it == ShowRole.TO_THE_END || it == ShowRole.DIP_IN })

        // Back after more than a month without.
        val back = roles(days(10, 1..2, "ct", 30) + days(11, 1..3, "vc", 30) + rows + others, "ct").getValue(ShowRole.CAME_BACK)
        assertEquals(LocalDate.of(2026, 10, 2), back.away)
        assertTrue(ShowRole.CAME_BACK !in roles(days(11, 28..29, "ct", 30) + rows + others, "ct"))
    }

    @Test
    fun anEpisodeIsNearlyFinishedOnlyCloseToItsEnd() {
        fun nearly(progress: Long, duration: Long) = patterns(days(12, 1..1, "ct", 60), listOf(item(day(12, 1, "ct", 60), finished = false, progress = progress, duration = duration))).filterIsInstance<StoryInsight.Nearly>().firstOrNull()

        assertEquals(12 * MINUTE, nearly(48, 60)!!.remainingMs)
        assertNull(nearly(20, 60))
        // More than half of a very long one can still leave hours.
        assertNull(nearly(400, 660))
    }

    @Test
    fun aShowWithoutARealNameIsNotToldAbout() {
        val played = StoryFixtures.played + StoryFixtures.show("stub", "Loading...", genre = null)
        val data = StoryLogic.monthData(StoryFixtures.december, StoryInput(emptyList(), days(12, 1..3, "ct", 30) + days(12, 1..3, "stub", 90), played, ZoneOffset.UTC))!!

        assertEquals(listOf("ct"), data.shows.map { it.podcastId })
    }

    @Test
    fun aShowIsNewOnlyWhenItsFirstPlayIsKnownToBeThatMonth() {
        fun found(firstPlayed: LocalDate?): StoryMonthData {
            val played = StoryFixtures.played.map { if (it.podcastId == "sh" && firstPlayed != null) it.copy(firstPlayedAt = firstPlayed.atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()) else it }
            return StoryLogic.monthData(StoryFixtures.december, StoryInput(emptyList(), days(11, 1..5, "vc", 60) + days(12, 1..5, "vc", 60) + days(12, 3..5, "sh", 60), played, ZoneOffset.UTC))!!
        }

        val new = everything(found(LocalDate.of(2026, 12, 3)))
        assertEquals("sh", new.filterIsInstance<StoryInsight.ShowIs>().single { it.role == ShowRole.FOUND }.month.show.podcastId)
        assertEquals(listOf("sh"), new.filterIsInstance<StoryInsight.Tried>().single().kept.map { it.podcastId })
        // Not known, or played long before: it isn't new.
        assertTrue(everything(found(null)).none { it is StoryInsight.Tried })
        assertTrue(everything(found(LocalDate.of(2026, 5, 3))).none { it is StoryInsight.Tried })
    }

    @Test
    fun theListenerStandsBesideMostPeopleAndBesideTheirOwnUsual() {
        fun compared(rows: List<ListeningDayEpisode>, kind: ComparedKind) = patterns(rows).filterIsInstance<StoryInsight.Compared>().singleOrNull { it.kind == kind }
        val crime = days(12, 1..9, "ct", 60) + days(12, 1..1, "vc", 60)

        val genre = compared(crime, ComparedKind.GENRE)!!
        assertEquals("True Crime" to 0.9f, genre.genre to genre.yours)
        assertTrue(genre.more)
        assertFalse(compared(crime, ComparedKind.SHOW_COUNT)!!.more)
        // Five shows are what most people play: nothing to say.
        assertNull(compared(listOf("ct", "vc", "sh", "rh", "wf").flatMap { days(12, 1..2, it, 60) }, ComparedKind.SHOW_COUNT))
        // Only months timed from their start make a usual one; a bigger difference is a change, told by itself.
        assertEquals(500 * MINUTE.toFloat(), compared(days(11, 1..9, "ct", 50) + days(11, 1..1, "vc", 50) + crime, ComparedKind.USUAL)!!.usual)
        assertNull(compared(days(11, 20..25, "ct", 60) + crime, ComparedKind.USUAL))
        // Less new than most people's, but more than half of it is: older episodes didn't lead.
        fun fresh(new: Int) = compared(days(12, 1..20, "ct", 30).mapIndexed { index, row -> row.copy(releaseKnownMs = row.consumedMs, newReleaseMs = if (index < new) row.consumedMs else 0L) }, ComparedKind.FRESH)
        assertNull(fresh(11))
        assertFalse(fresh(4)!!.more)
        assertTrue(fresh(20)!!.more)
    }

    @Test
    fun aRoundNumberIsOnlyCountedWhenEveryFinishHasItsDate() {
        val rows = days(12, 1..12, "ct", 30)
        fun milestone(date: (Int) -> Long?) = patterns(rows, rows.mapIndexed { index, row -> item(row, finished = true, progress = 0, duration = 30).copy(finishedAt = date(index)) }).filterIsInstance<StoryInsight.Milestone>().singleOrNull()

        val tenth = milestone { rows[it].localDay * 24 * 60 * MINUTE }!!
        assertEquals(10 to "Episode ct-12-10", tenth.number to tenth.title)
        assertNull(milestone { if (it == 3) null else rows[it].localDay * 24 * 60 * MINUTE })
    }

    @Test
    fun theBingeIsTheDayWithTheMostOfOneShow() {
        val binge = december.insight<StoryInsight.Binge>()!!

        assertEquals(StoryFixtures.night, binge.date)
        assertEquals(10, binge.episodes.size)
        assertNull(binge.times)
        // Three short clips in a day are no binge.
        assertTrue(patterns((0..2).map { day(12, 5, "ct", 10, episode = "clip-$it") } + days(12, 6..9, "dc", 30)).none { it is StoryInsight.Binge })
        // Three of ten episodes in a day are no binge either, when the others were heard in bits of half a minute.
        val bits = (0..6).flatMap { bit -> listOf(8, 9).map { day(12, it, "ct", 0, episode = "bit-$bit").copy(consumedMs = MINUTE / 2) } }
        val three = (0..2).map { day(12, 5, "ct", 20, episode = "whole-$it") }
        assertTrue(patterns(three).any { it is StoryInsight.Binge })
        assertTrue(patterns(three + bits).none { it is StoryInsight.Binge })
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
        assertNull(week(30, 60)?.takeIf { it.day == null })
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
        val rows = listOf(day(12, 5, "dc", 0).copy(consumedMs = 30_000L), day(12, 6, "unknown", 90), day(12, 7, "briefing_us", 90))

        assertNull(StoryLogic.build(StoryFixtures.december, StoryFixtures.input(rows)))
        assertEquals(4 to 1, StoryLogic.build(StoryFixtures.december, StoryFixtures.input(rows + days(12, 1..4, "ct", 30)))!!.let { it.episodes to it.shows })
    }

    private fun everything(data: StoryMonthData): List<StoryInsight> = StoryShowRoles.all(data) + StoryFacts.all(data)

    /** Everything found in December for [listening], before the strongest are picked. */
    private fun patterns(listening: List<ListeningDayEpisode>, history: List<cx.aswin.boxlore.core.model.ListeningHistoryItem> = emptyList()): List<StoryInsight> =
        StoryLogic.monthData(YearMonth.of(2026, 12), StoryFixtures.input(listening, history))?.let(::everything).orEmpty()
}
