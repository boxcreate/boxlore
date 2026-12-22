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
import cx.aswin.boxlore.feature.history.story.StoryFixtures.days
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

/** The monthly story: which months have one, which patterns it tells in what order, its colours and where Echo stands. */
class StoryLogicTest {
    @Test
    fun onlyPastMonthsWithTwoClearPatternsHaveAStory() {
        // November has nothing before it to compare with; December isn't over on the 30th.
        assertEquals(listOf(StoryFixtures.december), StoryLogic.months(StoryFixtures.input, StoryFixtures.today).map { it.month })
        assertTrue(StoryLogic.months(StoryFixtures.input, LocalDate.of(2026, 12, 30)).none { it.month == StoryFixtures.december })
        // One show every other day all month: plenty of listening, nothing to tell.
        assertNull(StoryLogic.build(YearMonth.of(2026, 12), StoryFixtures.input(days(12, 1..14, "ct", 40))))
    }

    @Test
    fun theStoryShowsItsPatternsInCardOrderAndLeadsWithTheStrongest() {
        val story = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!
        val month = StoryLogic.months(StoryFixtures.input, StoryFixtures.today).single()

        assertEquals(
            listOf(StoryCard.OPENING, StoryCard.CHANGED, StoryCard.FINISHES, StoryCard.BINGE, StoryCard.WENT_QUIET, StoryCard.SHARE),
            StoryLogic.cards(story),
        )
        assertEquals(StoryCard.CHANGED, story.lead.card)
        assertEquals(story.lead, month.lead)
        assertEquals(story.totalMs, month.totalMs)
        assertEquals(6, story.shows + if (story.isFirst) 0 else 1)
    }

    @Test
    fun aStoryTellsAtMostFivePatternsAndNeverLeadsWithAShowLeftBehind() {
        val show = StoryShow("a", "A", null, 1L)
        val quiet = StoryInsight.WentQuiet(1f, show, LocalDate.of(2026, 11, 20), null, backSince = false)
        val weak = StoryInsight.Week(0.1f, weekend = true, List(7) { 1L }, listOf(show))
        val others = listOf(
            StoryInsight.OneShow(0.5f, show, emptyList(), 2, 2L),
            StoryInsight.Finishes(0.6f, emptyList(), null),
            StoryInsight.Binge(0.7f, show, LocalDate.of(2026, 12, 4), emptyList()),
            StoryInsight.Length(0.4f, emptyList(), emptyList(), listOf(show)),
        )

        val picked = StoryLogic.strongest(others + weak + quiet)
        assertEquals(listOf(StoryCard.ONE_SHOW, StoryCard.FINISHES, StoryCard.BINGE, StoryCard.LENGTH, StoryCard.WENT_QUIET), picked.map { it.card })
        assertEquals(StoryCard.BINGE, StoryLogic.lead(picked).card)
        assertTrue(StoryLogic.strongest(listOf(quiet)).isEmpty())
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
        val palette = StoryPalette.forTheme(0xFF9C8CFF.toInt(), 0xFF89C6B5.toInt(), dark = true)
        val december = StoryLogic.build(StoryFixtures.december, StoryFixtures.input)!!
        fun echo(card: StoryCard, story: MonthStory = december) = card.echo(story, palette).let { it.sequence to it.box.onRight }

        assertEquals(EchoOutfit.HELLO.asset to false, echo(StoryCard.OPENING))
        assertEquals(EchoOutfit.CELEBRATE.asset to false, echo(StoryCard.SHARE))
        assertEquals(EchoOutfit.FICTION.asset to true, echo(StoryCard.CHANGED))
        assertEquals(EchoOutfit.TRUE_CRIME.asset to false, echo(StoryCard.FINISHES))
        assertEquals(EchoOutfit.HISTORY.asset to false, echo(StoryCard.WENT_QUIET))
        // By day Echo dresses for the show, late at night for bed.
        assertEquals(EchoOutfit.FICTION.asset to true, echo(StoryCard.BINGE))
        val late = StoryLogic.withPlays(december, StoryFixtures.nightPlays(StoryFixtures.night.atTime(1, 41).toInstant(ZoneOffset.UTC).toEpochMilli()), ZoneOffset.UTC)
        assertEquals(EchoOutfit.NIGHT.asset to true, echo(StoryCard.BINGE, late))
        // Without a known genre each card has a look of its own.
        val unknown = december.copy(echo = december.echo.copy(genreOf = emptyMap()))
        assertEquals(EchoOutfit.TROPHY.asset, echo(StoryCard.FINISHES, unknown).first)
        assertEquals(EchoOutfit.HOURGLASS.asset, echo(StoryCard.BINGE, unknown).first)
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
        val months = (1..11).map { StoryMonth(YearMonth.of(2026, 1).plusMonths(it.toLong()), it * StoryFixtures.MINUTE, EchoOutfit.HELLO, StoryInsight.OneShow(0.8f, StoryShow("a", "A", null, 1L), emptyList(), 2, 2L)) }
        assertTrue(EarlierStories.folds(months))
        assertEquals(months.take(6), EarlierStories.shown(months, expanded = false))
        assertEquals(months, EarlierStories.shown(months, expanded = true))
        // Two rows or fewer: everything shows and there's no button.
        assertFalse(EarlierStories.folds(months.take(6)))
        assertEquals(months.take(6), EarlierStories.shown(months.take(6), expanded = false))
        // Large tablets fit more tiles a row, never fewer than three or more than five.
        assertEquals(3, EarlierStories.tilesPerRow(560f))
        assertEquals(5, EarlierStories.tilesPerRow(1_008f))
        assertEquals(months.take(10), EarlierStories.shown(months, expanded = false, perRow = 5))
    }

    private fun clip(id: String, reach: EchoReach) = EchoMotionClip(id, "clips/$id.mp4", 24, 1, 4, EchoFace.Idle, "rest", listOf(EchoScreenTrack(0.5f, 0.4f, 0.2f, 0.2f, 0f)), reach = reach)
}
