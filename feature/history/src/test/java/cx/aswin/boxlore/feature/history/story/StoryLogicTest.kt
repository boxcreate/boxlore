package cx.aswin.boxlore.feature.history.story

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import cx.aswin.boxlore.core.designsystem.echo.EchoAccents
import cx.aswin.boxlore.core.designsystem.echo.EchoCharacterSpec
import cx.aswin.boxlore.core.designsystem.echo.EchoFace
import cx.aswin.boxlore.core.designsystem.echo.EchoMotionClip
import cx.aswin.boxlore.core.designsystem.echo.EchoReach
import cx.aswin.boxlore.core.designsystem.echo.EchoScreenTrack
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.story.StoryFixtures.MINUTE
import cx.aswin.boxlore.feature.history.story.StoryFixtures.day
import cx.aswin.boxlore.feature.history.story.StoryFixtures.days
import cx.aswin.boxlore.feature.history.story.StoryFixtures.item
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The monthly story: which months have one, what it tells in what order, its colours and where Echo stands. */
class StoryLogicTest {
    @Test
    fun everyPastMonthWithSomethingPlayedHasAStory() {
        assertEquals(listOf(12, 11), StoryLogic.months(StoryFixtures.input, StoryFixtures.today).map { it.month.monthValue })
        // December isn't over on the 30th.
        assertEquals(listOf(11), StoryLogic.months(StoryFixtures.input, LocalDate.of(2026, 12, 30)).map { it.month.monthValue })
        // One show for an evening is a small month, and still one with something to tell.
        val small = StoryLogic.build(StoryFixtures.december, StoryFixtures.input(days(12, 1..1, "ct", 40)))!!
        assertEquals(listOf(StoryCard.OPENING, StoryCard.ONE_SHOW, StoryCard.SHARE), StoryLogic.cards(small))
        assertNull(StoryLogic.build(YearMonth.of(2026, 10), StoryFixtures.input))
    }

    @Test
    fun aMonthWithNothingTimedBeforeItStillTellsAFullStory() {
        // Regression: the first month timed had almost no story, however much was played in it.
        val november = StoryLogic.build(YearMonth.of(2026, 11), StoryFixtures.input)!!

        assertTrue(november.isFirst)
        assertNull(november.previousMonthMs)
        assertTrue(november.insights.size >= 4, november.insights.map { it.card }.toString())
        // Three shows first, each once, then the listener.
        assertEquals(3, november.insights.takeWhile { it is StoryInsight.ShowIs || it is StoryInsight.Binge }.map { it.shows.single().podcastId }.distinct().size)
    }

    @Test
    fun aMonthFromBeforeListeningWasTimedCountsEpisodes() {
        val rows = days(9, 1..6, "ct", 30) + days(9, 8..9, "vc", 30) + listOf(day(9, 12, "sh", 30))
        val history = rows.map { item(it, finished = true, progress = 0, duration = 30) }
        // Five more were marked as played within the same minute: nobody heard them that day.
        val marked = (0..4).map { item(day(9, 20, "rh", 0, episode = "marked-$it"), finished = true, progress = 0, duration = 50).copy(lastPlayedAt = LocalDate.of(2026, 9, 20).toEpochDay() * 24 * 60 * MINUTE + it) }
        val story = StoryLogic.build(YearMonth.of(2026, 9), StoryFixtures.input(StoryFixtures.listening, StoryFixtures.history + history + marked))!!

        assertFalse(story.timed)
        assertEquals(9 to 3, story.episodes to story.shows)
        assertEquals(0L to 0, story.totalMs to story.listenedDays)
        assertTrue(story.insights.isNotEmpty())
        // Hours, days and times of day aren't known, and neither is what was left unfinished.
        val needTiming = setOf(StoryCard.HABIT, StoryCard.SHOW_CLOCK, StoryCard.TO_THE_END, StoryCard.DAY_CLOCK, StoryCard.WEEK, StoryCard.BIG_DAY, StoryCard.USUAL, StoryCard.CHANGED, StoryCard.FINISH_RATE)
        assertTrue(story.insights.none { it.card in needTiming }, story.insights.map { it.card }.toString())
        // The timed months keep their hours, and the first of all months is no longer November.
        assertFalse(StoryLogic.build(YearMonth.of(2026, 11), StoryFixtures.input(StoryFixtures.listening, StoryFixtures.history + history))!!.isFirst)
    }

    @Test
    fun aMonthTimedOnlyAtItsEndKeepsTheEpisodesFromBeforeAndAfterTimingBegan() {
        // Regression: one episode timed and one in the history looked like the same one.
        val timed = day(9, 20, "ct", 30)
        val before = item(day(9, 5, "vc", 30), finished = true, progress = 0, duration = 30)
        val playedAgain = item(timed, finished = false, progress = 20, duration = 60).copy(lastPlayedAt = LocalDate.of(2026, 10, 2).toEpochDay() * 24 * 60 * MINUTE)
        val story = StoryLogic.build(YearMonth.of(2026, 9), StoryFixtures.input(listOf(timed), listOf(before, playedAgain)))!!

        assertFalse(story.timed)
        assertEquals(2 to 2, story.episodes to story.shows)
        // With nothing else played, the timed end is the whole month.
        assertTrue(StoryLogic.build(YearMonth.of(2026, 9), StoryFixtures.input(listOf(timed), listOf(playedAgain)))!!.timed)
    }

    @Test
    fun twoEpisodesFinishedRightAfterEachOtherBothCount() {
        val noon = LocalDate.of(2026, 9, 20).toEpochDay() * 24 * 60 * MINUTE + 12 * 60 * MINUTE
        fun finished(id: String, firstPlayed: Long?, at: Long) = item(day(9, 20, "ct", 0, episode = id), finished = true, progress = 0, duration = 60).copy(firstPlayedAt = firstPlayed, lastPlayedAt = at)
        fun kept(vararg items: ListeningHistoryItem) = StoryListening.reallyPlayed(items.toList()).map { it.episodeId }

        // The second was resumed for its last half minute.
        assertEquals(listOf("a", "b"), kept(finished("a", noon - 60 * MINUTE, noon), finished("b", noon - 24 * 60 * MINUTE, noon + MINUTE / 2)))
        // Without a first play, as in the history of older versions, they may just as well have been marked: neither is told of.
        assertEquals(emptyList<String>(), kept(finished("a", null, noon), finished("b", 0L, noon + MINUTE / 2)))
    }

    @Test
    fun aStoryTellsNothingTwiceAndEndsWithWhatIsLeftToHear() {
        fun show(id: String) = StoryShow(id, id, null, 1L)
        fun role(role: ShowRole, id: String, strength: Float) = StoryInsight.ShowIs(strength, role, ShowMonth(show(id), 4, List(4) { 1f }, emptyList(), 1))
        fun compared(kind: ComparedKind, strength: Float) = StoryInsight.Compared(strength, kind, 1f, 0.5f, listOf(show("a")))
        val quiet = StoryInsight.WentQuiet(1f, show("q"), LocalDate.of(2026, 11, 20), null, backSince = false)
        val roles = listOf(
            role(ShowRole.HABIT, "a", 0.9f),
            role(ShowRole.TO_THE_END, "a", 0.8f),
            role(ShowRole.HABIT, "b", 0.7f),
            role(ShowRole.TO_THE_END, "b", 0.6f),
            role(ShowRole.CLOCK, "c", 0.5f),
            role(ShowRole.FOUND, "d", 0.4f),
        )
        val facts = listOf(
            quiet,
            compared(ComparedKind.FINISH_RATE, 0.9f),
            compared(ComparedKind.GENRE, 0.8f),
            compared(ComparedKind.EPISODE_LENGTH, 0.3f),
            compared(ComparedKind.SHOW_COUNT, 0.1f),
            StoryInsight.OneShow(0.7f, show("a"), emptyList(), 2, 2L),
        )

        val story = StoryPicks.pick(roles, facts)
        // Each show and each reason once. The finish rate would say again what TO_THE_END does, "a" already has its card, and few shows is too weak.
        assertEquals(listOf(StoryCard.HABIT, StoryCard.TO_THE_END, StoryCard.SHOW_CLOCK, StoryCard.GENRE, StoryCard.EPISODE_LENGTH, StoryCard.WENT_QUIET), story.map { it.card })
        assertEquals(listOf("a", "b", "c"), story.take(3).map { it.shows.single().podcastId })
        assertEquals(StoryCard.HABIT, StoryLogic.lead(story).card)
        // Alone, what was left behind is what there is to say.
        assertEquals(quiet, StoryLogic.lead(StoryPicks.pick(emptyList(), listOf(quiet))))
    }

    @Test
    fun noTwoCardsInARowLookAlike() {
        val cards = StoryCard.entries.toList()
        // Every card beside every other, between the opening and the share card.
        for (a in cards - StoryCard.OPENING - StoryCard.SHARE) {
            for (b in cards - StoryCard.OPENING - StoryCard.SHARE - a) {
            val tones = StoryTone.of(listOf(StoryCard.OPENING, a, b, StoryCard.SHARE))
            val fixed = setOf(StoryCard.CHANGED, StoryCard.LENGTH, StoryCard.DAY_PARTS, StoryCard.WENT_QUIET, StoryCard.NEARLY)
            if (a !in fixed || b !in fixed) assertTrue(tones.zipWithNext().all { (first, second) -> first != second }, "$a then $b: $tones")
        }
        }
    }

    @Test
    fun hoursApartMatchTheHoursTheCardShows() {
        val hour = 60 * StoryFixtures.MINUTE
        // 31.4 h and 17.4 h show as 31 and 17.
        assertEquals(14, StoryText.hoursApart((31.4 * hour).toLong(), (17.4 * hour).toLong()))
        // 37 minutes shows as minutes, so the real difference counts.
        assertEquals(15, StoryText.hoursApart(37 * StoryFixtures.MINUTE, (15.9 * hour).toLong()))
        assertEquals("true crime", StoryText.genreInside("True Crime", Locale.ENGLISH))
        assertEquals("TV & film", StoryText.genreInside("TV & Film", Locale.ENGLISH))
        assertEquals("True Crime", StoryText.genreInside("True Crime", Locale.GERMAN))
    }

    @Test
    fun theChartFillsWithTheFullerMonthAndKeepsEveryBandInOrder() {
        val change = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!.insight<StoryInsight.Changed>()!!
        val bands = StoryBands.of(change.groups)

        val bottoms = listOf(bands.maxOf { it.leftTop + it.leftHeight }, bands.maxOf { it.rightTop + it.rightHeight })
        assertEquals(StoryBands.HEIGHT, bottoms.max(), 0.5f)
        bands.zipWithNext { a, b -> assertTrue(b.leftTop > a.leftTop + a.leftHeight && b.rightTop > a.rightTop + a.rightHeight) }
    }

    @Test
    fun sentencesThatDontFitShareTheHeadlinesLines() {
        assertEquals(listOf(2, 2), StoryLines.share(listOf(5, 6), budget = 4))
        assertEquals(listOf(1, 3), StoryLines.share(listOf(1, 6), budget = 4))
        assertEquals(listOf(1, 2), StoryLines.share(listOf(1, 2), budget = 4))
        assertEquals(listOf(1, 1), StoryLines.share(listOf(3, 3), budget = 1))
    }

    @Test
    fun aLongBingeFitsItsCardAndCountsWhatItLeavesOut() {
        val blocks = StoryBlocks.of(List(20) { BingeEpisode("e$it", "Part $it", 30 * StoryFixtures.MINUTE) })

        assertEquals(12, blocks.size)
        assertEquals(9, blocks.last().more)
        assertTrue(blocks.sumOf { it.height.toDouble() } + (blocks.size - 1) * 4 <= 476.5)
    }

    @Test
    fun echoDressesForAGenreAndRestsOnATile() {
        assertEquals(EchoOutfit.TRUE_CRIME, StoryLogic.genreOutfit("True Crime"))
        assertEquals(EchoOutfit.HEALTH, StoryLogic.genreOutfit("Health & Fitness"))
        assertEquals(EchoOutfit.HELLO, StoryLogic.genreOutfit(null))
        assertEquals("story-history-still", StoryLogic.tileSequence(EchoOutfit.HISTORY))
    }

    @Test
    fun echoDressesForWhatEachCardIsAbout() {
        val december = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!
        fun echo(card: StoryCard, story: MonthStory = december) = StoryEchoOutfits.of(card, story)

        assertEquals(EchoOutfit.HELLO, echo(StoryCard.OPENING))
        assertEquals(EchoOutfit.CELEBRATE, echo(StoryCard.SHARE))
        assertEquals(EchoOutfit.FICTION, echo(StoryCard.CHANGED))
        assertEquals(EchoOutfit.HISTORY, echo(StoryCard.WENT_QUIET))
        // By day Echo dresses for the show, late at night for bed.
        assertEquals(EchoOutfit.FICTION, echo(StoryCard.BINGE))
        val late = StoryLogic.withPlays(december, StoryFixtures.nightPlays(StoryFixtures.night.atTime(1, 41).toInstant(ZoneOffset.UTC).toEpochMilli()), ZoneOffset.UTC)
        assertEquals(EchoOutfit.NIGHT, echo(StoryCard.BINGE, late))
        // Without a known genre each card has a look of its own.
        val unknown = december.copy(echo = december.echo.copy(genreOf = emptyMap()))
        assertEquals(EchoOutfit.HOURGLASS, echo(StoryCard.BINGE, unknown))
        // Echo hops from side to side, and to the right of a change whose label is on the left.
        val scenes = StoryScene.of(december, StoryPalette.forTheme(0xFF9C8CFF.toInt(), 0xFF89C6B5.toInt(), dark = true))
        assertTrue(scenes.zipWithNext().all { (a, b) -> b.card == StoryCard.CHANGED || a.echo.box.onRight != b.echo.box.onRight })
        assertTrue(scenes.single { it.card == StoryCard.CHANGED }.echo.box.onRight)
    }

    @Test
    fun onBoxloresOwnColoursTheStoryIsExactlyTheBoards() {
        val dark = StoryPalette.forTheme(0xFF9C8CFF.toInt(), 0xFF89C6B5.toInt(), dark = true)
        assertEquals(Color(0xFF3F347B), dark.container)
        assertEquals(Color(0xFF5145D8), dark.vivid)
        assertEquals(Color(0xFF274C41), dark.green)
        assertTrue(dark.ownHue)
        assertEquals(EchoAccents.Original, dark.echoOwn)

        val light = StoryPalette.forTheme(0xFF5145D8.toInt(), 0xFF397B6D.toInt(), dark = false)
        assertEquals(dark, light)
    }

    @Test
    fun onAnotherThemeTheStoryTakesItsHueAndKeepsEachTone() {
        val board = StoryPalette.forTheme(0xFF9C8CFF.toInt(), 0xFF89C6B5.toInt(), dark = true)
        val orange = StoryPalette.forTheme(0xFFFFB68C.toInt(), 0xFFC9C67F.toInt(), dark = true)

        assertNotEquals(board.container, orange.container)
        assertFalse(orange.ownHue)
        assertTrue(orange.echoOwn is EchoAccents.Custom)
        // Each colour keeps its tone: the dark container stays dark, its text light.
        assertEquals(Hct.fromInt(0xFF3F347B.toInt()).tone, Hct.fromInt(orange.container.toArgb()).tone, 1.0)
        assertEquals(Hct.fromInt(0xFFECE7FF.toInt()).tone, Hct.fromInt(orange.onContainer.toArgb()).tone, 1.0)
        assertEquals(orange.vivid.toArgb(), (orange.echoOwn as EchoAccents.Custom).parts)
    }

    @Test
    fun echoFillsTheBoardsBoxWithItsOutlineAndMargin() {
        val spec = EchoCharacterSpec(
            screens = emptyMap(),
            sequences = emptyMap(),
            clips = mapOf("wave" to clip("wave", EchoReach(0.3f, 0.3f, 0.7f, 0.9f))),
            reaches = mapOf("story-trophy-rest" to EchoReach(0.2f, 0.1f, 0.8f, 0.9f)),
        )
        // A rest pose: its 0.8-tall outline plus 3% of it above and below fills the 230dp box.
        val trophy = StoryEchoStage.square(spec, "story-trophy", StoryEchoBox(224f, 562f, 230f))!!
        val side = 230f / (0.8f * 1.06f)
        assertEquals(side, trophy.side, 0.01f)
        assertEquals(562f - (0.1f - 0.024f) * side, trophy.top, 0.01f)
        assertEquals(224f - (0.2f - 0.024f) * side, trophy.left, 0.01f)

        // The hello wave fills its box with all the wave clip reaches.
        val hello = StoryEchoStage.square(spec, "story-hello", StoryEchoBox(6f, 560f, 300f))!!
        assertEquals(500f, hello.side, 0.01f)
        assertEquals(560f - 150f, hello.top, 0.01f)

        // Centred on a point, or ending at one.
        val centred = StoryEchoStage.square(spec, "story-trophy", StoryEchoBox(0f, 394f, 210f, centerX = 300f))!!
        assertEquals(300f, centred.left + 0.5f * centred.side, 0.01f)
        val ending = StoryEchoStage.square(spec, "story-trophy", StoryEchoBox(0f, 394f, 210f, right = 384f))!!
        assertEquals(384f, ending.left + (0.8f + 0.024f) * ending.side, 0.01f)
    }

    @Test
    fun earlierStoriesFoldToTwoRowsUntilOpened() {
        val months = (1..11).map { StoryMonth(YearMonth.of(2026, 1).plusMonths(it.toLong()), EchoOutfit.HELLO, StoryInsight.OneShow(0.8f, StoryShow("a", "A", null, 1L), emptyList(), 2, 2L)) }
        assertTrue(EarlierStories.folds(months))
        assertEquals(months.take(4), EarlierStories.shown(months, expanded = false))
        assertEquals(months, EarlierStories.shown(months, expanded = true))
        // Two rows or fewer: everything shows and there's no button.
        assertFalse(EarlierStories.folds(months.take(4)))
        assertEquals(months.take(4), EarlierStories.shown(months.take(4), expanded = false))
        // Wide columns fit more tiles a row, never fewer than two or more than four.
        assertEquals(listOf(2, 2, 3, 4, 4), listOf(288f, 555f, 556f, 744f, 1_400f).map(EarlierStories::tilesPerRow))
    }

    private fun clip(id: String, reach: EchoReach) = EchoMotionClip(id, "clips/$id.mp4", 24, 1, 4, EchoFace.Idle, "rest", listOf(EchoScreenTrack(0.5f, 0.4f, 0.2f, 0.2f, 0f)), reach = reach)
}
