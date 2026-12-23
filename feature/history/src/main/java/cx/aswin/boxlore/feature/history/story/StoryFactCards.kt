package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import kotlin.math.roundToInt

// The listener beside most people, or beside their own usual month

/** Everything under a headline of one or two lines. */
private val FACT_SPOT = StorySpot(20f, 236f, 360f, 470f)
private const val PILLAR = 170f
private const val PILLAR_BASE = 672f

/** A number of the listener's beside the usual one, as two pillars; how many shows is told by the shows themselves. */
@Composable
internal fun BoxScope.StoryComparedCard(story: MonthStory, insight: StoryInsight.Compared, colors: StoryColors, clock: StoryClock) {
    val kind = insight.kind
    StoryTop(stringResource(kind.eyebrow()), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 2_600)
    if (kind == ComparedKind.SHOW_COUNT) {
        StoryCovers(insight.shows, insight.yours.roundToInt(), FACT_SPOT, colors, clock, 700)
        return
    }
    val line = when (kind) {
        ComparedKind.FINISH_RATE -> R.string.history_story_rate_line
        ComparedKind.FRESH -> R.string.history_story_fresh_line
        else -> null
    }
    line?.let { StoryFitText(stringResource(it), StoryRoom(360f, 24f, 17f, 13f), StoryType.of(17f, weight = GoogleSansWeight.semiBold), colors.text, Modifier.zIndex(StoryLayers.FRONT).at(20f, 226f).storyRise(clock, 600)) }
    val most = if (kind.isShare) 1f else maxOf(insight.yours, insight.usual)
    Pillar(20f, insight.yours / most, kind.amount(insight.yours), stringResource(R.string.history_story_you), colors.accent, kind.isShare, colors, clock, 900)
    Pillar(210f, insight.usual / most, kind.amount(insight.usual), stringResource(kind.against()), colors.other, kind.isShare, colors, clock, 2_000)
    // The shows behind the genre stand in the listener's pillar.
    if (kind == ComparedKind.GENRE) {
        insight.shows.take(3).forEachIndexed { index, show -> StoryArt(show, 48f, 12f, Modifier.zIndex(StoryLayers.FRONT).at(31f + index * 51f, PILLAR_BASE - 60f).storyPop(clock, 1_700 + index * 150)) }
    }
}

/** A pillar of its [share] of the height, its [amount] over it; [whole] ones stand in a glass as tall as everything. */
@Suppress("LongParameterList") // Where it stands, what it shows and how it looks.
@Composable
private fun BoxScope.Pillar(x: Float, share: Float, amount: String, label: String, color: Color, whole: Boolean, colors: StoryColors, clock: StoryClock, delay: Int) {
    val tallest = 356f
    val height = (tallest * share).coerceIn(28f, tallest)
    val top = PILLAR_BASE - if (whole) tallest else height
    val shape = RoundedCornerShape(36.dp)
    if (whole) Box(Modifier.zIndex(StoryLayers.BACK).at(x, top).size(PILLAR.dp, tallest.dp).storyRise(clock, delay - 300).clip(shape).background(colors.track))
    Box(Modifier.zIndex(StoryLayers.BACK).at(x, PILLAR_BASE - height).size(PILLAR.dp, height.dp).storyGrow(clock, delay).clip(RoundedCornerShape(minOf(36f, height / 2f).dp)).background(color))
    val centered = StoryType.headline().copy(textAlign = TextAlign.Center)
    StoryFitText(amount, StoryRoom(PILLAR, 52f, 42f, 20f), centered, colors.text, Modifier.zIndex(StoryLayers.FRONT).at(x, top - 58f).storyRise(clock, delay + 400))
    StoryFitText(label, StoryRoom(PILLAR, 24f, 17f, 13f), StoryType.of(17f, weight = GoogleSansWeight.bold).copy(textAlign = TextAlign.Center), colors.text, Modifier.zIndex(StoryLayers.FRONT).at(x, PILLAR_BASE + 10f).storyRise(clock, delay))
}

// Two shows, two endings

/** The show finished most often over the one finished least, each with its episodes. */
@Composable
internal fun BoxScope.StoryHoldsCard(story: MonthStory, insight: StoryInsight.Holds, colors: StoryColors, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_fin_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, HOLDS_TWO_MS)
    HoldsPanel(insight.held, 230f, PanelColors(colors.accent, colors.onAccent, lerp(colors.accent, colors.onAccent, 0.22f)), Modifier.storySlide(clock, 800, -90f), clock, 1_200)
    HoldsPanel(insight.lost, 472f, PanelColors(colors.track, colors.onTrack, lerp(colors.track, colors.onTrack, 0.22f)), Modifier.storySlide(clock, HOLDS_TWO_MS, 90f), clock, HOLDS_TWO_MS + 400)
}

private const val HOLDS_TWO_MS = 2_400

private class PanelColors(val background: Color, val on: Color, val off: Color)

@Composable
private fun BoxScope.HoldsPanel(show: FinishedShow, y: Float, colors: PanelColors, modifier: Modifier, clock: StoryClock, delay: Int) {
    Row(
        Modifier.zIndex(StoryLayers.BACK).at(12f, y).size(376.dp, 234.dp).then(modifier).clip(RoundedCornerShape(44.dp)).background(colors.background).padding(22.dp).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoryArt(show.show, 158f, 30f)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            StoryFitText(finishedCount(show.finished, show.episodes.size), StoryRoom(156f, 60f, 22f, 15f), StoryType.headline(), colors.on)
            StoryEpisodePills(show.episodes, colors.on, colors.off, 72f, clock, delay)
        }
    }
}

// New shows

/** The shows tried for the first time: those played again, then those played once. */
@Composable
internal fun BoxScope.StoryTriedCard(story: MonthStory, insight: StoryInsight.Tried, colors: StoryColors, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_found_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 2_400)
    if (insight.kept.isEmpty() || insight.once.isEmpty()) {
        StoryCovers(insight.shows, insight.shows.size, FACT_SPOT, colors, clock, 700)
        return
    }
    TriedShows(stringResource(R.string.history_story_tried_again), insight.kept, 232f, 256f, colors, clock, 700)
    TriedShows(stringResource(R.string.history_story_tried_once), insight.once, 532f, 142f, colors, clock, 2_600)
}

@Composable
private fun BoxScope.TriedShows(label: String, shows: List<StoryShow>, y: Float, height: Float, colors: StoryColors, clock: StoryClock, delay: Int) {
    StoryFitText(label, StoryRoom(360f, 24f, 17f, 13f), StoryType.of(17f, weight = GoogleSansWeight.bold), colors.text, Modifier.zIndex(StoryLayers.FRONT).at(20f, y).storyRise(clock, delay))
    StoryCovers(shows, shows.size, StorySpot(20f, y + 32f, 360f, height), colors, clock, delay + 200, TRIED_MOST)
}

private const val TRIED_MOST = 8

// When they listen

/** The listener's day beside most people's, and the show that leads the part they are known for. */
@Composable
internal fun BoxScope.StoryDayClockCard(story: MonthStory, insight: StoryInsight.DayClock, colors: StoryColors, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_parts_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 0)
    StoryArt(insight.show, 132f, 30f, Modifier.zIndex(StoryLayers.BACK).at(20f, FACT_SPOT.y).storyPop(clock, 700))
    val (ms, total) = StoryText.ofTotal(insight.partMs, insight.totalMs)
    val fact = when (insight.part) {
        DayPart.MORNING -> R.string.history_ins_clock_morning_fact
        DayPart.AFTERNOON -> R.string.history_ins_clock_afternoon_fact
        DayPart.EVENING -> R.string.history_ins_clock_evening_fact
        DayPart.NIGHT -> R.string.history_ins_clock_night_fact
    }
    StoryFitText(stringResource(fact, ms, total), StoryRoom(206f, 118f, 23f, 15f), StoryType.headline(), colors.text, Modifier.zIndex(StoryLayers.FRONT).at(172f, FACT_SPOT.y + 4f).storyRise(clock, 1_200))
    val legend = stringResource(R.string.history_story_you) to stringResource(R.string.history_story_average)
    StoryDayShares(insight.parts, StoryTypical.PARTS, legend, StorySpot(20f, 396f, 360f, 312f), colors, clock, 1_800)
}

/** The month day by day, its biggest day standing out, and the show that led it. */
@Composable
internal fun BoxScope.StoryBigDayCard(story: MonthStory, insight: StoryInsight.BigDay, colors: StoryColors, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_day_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 2_600)
    StoryArt(insight.show, 148f, 34f, Modifier.zIndex(StoryLayers.BACK).at(20f, FACT_SPOT.y).storyPop(clock, 700))
    Column(Modifier.zIndex(StoryLayers.FRONT).at(188f, FACT_SPOT.y).size(192.dp, 148.dp).storyRise(clock, 1_800), verticalArrangement = Arrangement.Center) {
        StoryFitText(durationText(insight.ms), StoryRoom(192f, 96f, 42f, 24f), StoryType.headline(), colors.text)
        StoryFitText(TimelineTime.shortWeekdayDate(insight.date, currentLocale()), StoryRoom(192f, 26f, 18f, 13f), StoryType.of(18f, weight = GoogleSansWeight.semiBold), colors.text)
    }
    StoryMonthBars(insight.perDay, insight.date.dayOfMonth, StorySpot(20f, 414f, 360f, 292f), colors, clock, 900)
}

// A round number, and an episode to go back to

/** The round number of finished episodes reached that month, and the episode that made it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BoxScope.StoryMilestoneCard(story: MonthStory, insight: StoryInsight.Milestone, colors: StoryColors, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_milestone_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 0)
    StoryNumber(insight.number.toString(), MaterialShapes.Cookie12Sided.toShape(), StorySpot(48f, 226f, 304f, 304f), colors, Modifier.storyPop(clock, 800))
    StoryArt(insight.show, 140f, 32f, Modifier.zIndex(StoryLayers.BACK).at(20f, 560f).storyPop(clock, 2_000))
    Column(Modifier.zIndex(StoryLayers.FRONT).at(178f, 560f).size(202.dp, 140.dp).storyRise(clock, 2_300), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        StoryFitText(StoryNames.colored(StoryNames.read(stringResource(R.string.history_story_milestone_from, insight.number, StoryNames.mark(insight.show.name))), colors.names), StoryRoom(202f, 68f, 17f, 13f), StoryType.of(17f, weight = GoogleSansWeight.semiBold), colors.text)
        if (insight.title.isNotBlank()) StoryFitText(insight.title, StoryRoom(202f, 60f, 15f, 13f), StoryType.of(15f), colors.text)
    }
}

/** The episode left closest to its end, to finish now. */
@Composable
internal fun BoxScope.StoryNearlyCard(story: MonthStory, insight: StoryInsight.Nearly, palette: StoryPalette, clock: StoryClock, onPlay: (ListeningHistoryItem) -> Unit) {
    val colors = StoryTone.PALE.of(palette)
    StoryTop(stringResource(R.string.history_story_nearly_eyebrow), insight.headline(story.month), StoryInk(colors.text, colors.names), clock, 0)
    StoryArt(insight.show, 292f, 56f, Modifier.zIndex(StoryLayers.BACK).at(54f, 236f).storyPop(clock, 900))
    StoryResume(insight.episode, insight.remainingMs, palette, clock, onPlay)
}
