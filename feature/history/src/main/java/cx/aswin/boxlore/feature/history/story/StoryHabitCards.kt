package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.partName
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.clockTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlin.math.roundToInt

// The biggest binge

private const val NIGHT_TOP = 236f
private const val NIGHT_HEIGHT = 476f
private const val NIGHT_GAP = 4f

/** Episodes shown one by one; the rest of a longer day is counted in the last block. */
private const val NIGHT_BLOCKS = 12
private const val BLOCK_MIN = 24f

/** One block of the binge: an episode's title and height, or how many more there were. */
internal class StoryBlock(val title: String?, val more: Int, val height: Float)

internal object StoryBlocks {
    /** [episodes] as blocks as tall as they are long, together filling at most [NIGHT_HEIGHT]. */
    fun of(episodes: List<BingeEpisode>): List<StoryBlock> {
        val shown = if (episodes.size > NIGHT_BLOCKS) episodes.take(NIGHT_BLOCKS - 1) else episodes
        val more = episodes.size - shown.size
        val count = shown.size + if (more > 0) 1 else 0
        val room = NIGHT_HEIGHT - (count - 1) * NIGHT_GAP - count * BLOCK_MIN
        val longest = shown.sumOf { it.ms }.coerceAtLeast(1L)
        val perMs = minOf(room / longest, MOST_PER_MS)
        return shown.map { StoryBlock(it.title, 0, BLOCK_MIN + it.ms * perMs) } + if (more > 0) listOf(StoryBlock(null, more, BLOCK_MIN)) else emptyList()
    }

    /** At most this tall per millisecond (3 dp a minute), so three short episodes don't fill the card. */
    private const val MOST_PER_MS = 3f / 60_000f
}

/** The night's colour [t] of the way through: deep purple to pale. */
private fun StoryPalette.night(t: Float): Color = if (t < DAWN) lerp(nightFrom, vivid, t / DAWN) else lerp(vivid, nightTo, (t - DAWN) / (1f - DAWN))

private const val DAWN = 0.45f

/** The biggest binge: its episodes stacked as they played, between the times they began and ended. */
@Composable
internal fun BoxScope.StoryBingeCard(story: MonthStory, insight: StoryInsight.Binge, palette: StoryPalette, clock: StoryClock) {
    val fg = palette.onContainer
    val blocks = StoryBlocks.of(insight.episodes)
    val shownMs = 1_100 + blocks.size * BLOCK_STEP_MS
    StoryTop(TimelineTime.shortWeekdayDate(insight.date, currentLocale()), insight.headline(story.month), StoryInk(fg, palette.onGreen), clock, shownMs + 200)
    val times = insight.times
    val end = NIGHT_TOP + blocks.sumOf { it.height.toDouble() }.toFloat() + (blocks.size - 1) * NIGHT_GAP
    if (times != null) {
        NightTime(times.startedAt, NIGHT_TOP, fg, Modifier.storyRise(clock, 900))
        NightTime(times.endedAt, end - TIME_HEIGHT, fg, Modifier.storyRise(clock, shownMs))
        val line = end - TIME_HEIGHT - 10f - (NIGHT_TOP + TIME_HEIGHT + 10f)
        if (line > 0f) Box(Modifier.zIndex(StoryLayers.BACK).at(33f, NIGHT_TOP + TIME_HEIGHT + 10f).size(4.dp, line.dp).storyGrowDown(clock, 1_100, blocks.size * BLOCK_STEP_MS).clip(RoundedCornerShape(2.dp)).background(palette.vivid))
    }
    val x = if (times != null) 96f else 20f
    Column(Modifier.zIndex(StoryLayers.BACK).at(x, NIGHT_TOP).width((380f - x).dp), verticalArrangement = Arrangement.spacedBy(NIGHT_GAP.dp)) {
        blocks.forEachIndexed { index, block ->
            val t = if (blocks.size == 1) 0f else index.toFloat() / (blocks.size - 1)
            Box(
                Modifier.fillMaxWidth().height(block.height.dp).storySlide(clock, 1_100 + index * BLOCK_STEP_MS, 90f)
                    .clip(RoundedCornerShape(minOf(16f, block.height / 2f).dp)).background(palette.night(t)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val text = block.title ?: pluralStringResource(R.plurals.history_story_binge_more, block.more, block.more)
                StoryFitText(text, StoryRoom(380f - x - 32f, minOf(block.height - 4f, 40f), 15f, 12f), StoryType.of(15f, weight = GoogleSansWeight.bold), if (t > LIGHT_FROM) palette.onPrimary else fg)
            }
        }
    }
}

private const val LIGHT_FROM = 0.6f
private const val BLOCK_STEP_MS = 240
private const val TIME_HEIGHT = 42f

/** "1:41" over "am", or "01:41" on a 24-hour clock. */
@Composable
private fun BoxScope.NightTime(at: Long, y: Float, color: Color, modifier: Modifier) {
    val parts = clockTime(at).split(' ', '\u00A0', '\u202F', limit = 2)
    Column(Modifier.zIndex(StoryLayers.FRONT).at(20f, y).size(70.dp, TIME_HEIGHT.dp).then(modifier).semantics(mergeDescendants = true) { }) {
        StoryFitText(parts[0], StoryRoom(70f, 26f, 22f, 15f), StoryType.headline(), color)
        parts.getOrNull(1)?.let { Text(it, style = StoryType.of(14f, 16f), color = color, maxLines = 1) }
    }
}

// Different shows for different times of day

/** A part of the day's colours: its panel and the text on it. */
internal fun StoryPalette.part(part: DayPart): Pair<Color, Color> = when (part) {
    DayPart.MORNING -> onGreen to greenInk
    DayPart.AFTERNOON -> pale to deep
    DayPart.EVENING -> container to onContainer
    DayPart.NIGHT -> ink to onContainer
}

/** Your day in shows: a panel for each of the two parts of the day, with the show that leads it. */
@Composable
internal fun BoxScope.StoryDayPartsCard(story: MonthStory, insight: StoryInsight.DayParts, palette: StoryPalette, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_parts_eyebrow), insight.headline(story.month), StoryInk(palette.onContainer, palette.onGreen), clock, PART_TWO_MS)
    PartPanel(insight.first, 226f, coverFirst = true, palette, Modifier.storySlide(clock, 800, -90f))
    PartPanel(insight.second, 470f, coverFirst = false, palette, Modifier.storySlide(clock, PART_TWO_MS, 90f))
}

private const val PART_TWO_MS = 2_400

@Composable
private fun BoxScope.PartPanel(lead: PartLead, y: Float, coverFirst: Boolean, palette: StoryPalette, modifier: Modifier) {
    val (background, color) = palette.part(lead.part)
    Row(
        Modifier.zIndex(StoryLayers.BACK).at(12f, y).size(376.dp, 236.dp).then(modifier).clip(RoundedCornerShape(44.dp)).background(background).padding(24.dp).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (coverFirst) StoryArt(lead.show, 188f, 28f)
        val style = StoryType.of(17f, weight = GoogleSansWeight.bold)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StoryFitText(partName(lead.part), StoryRoom(122f, 23f, 17f, 13f), style, color)
            StoryFitText(StoryText.hoursShort(lead.show.ms), StoryRoom(122f, 52f, 44f, 22f), StoryType.headline(), color)
            // Not when the show is all of it: "15 h of your 15 hours" says nothing.
            val total = StoryText.hoursLong(lead.totalMs)
            if (total != StoryText.hoursLong(lead.show.ms)) {
                StoryFitText(stringResource(R.string.history_story_parts_of, total), StoryRoom(122f, 44f, 16f, 13f), StoryType.of(16f), color)
            }
        }
        if (!coverFirst) StoryArt(lead.show, 188f, 28f)
    }
}

// Weekend or weekday

private const val WEEK_BASE = 660f

/** Your week: a bar per weekday, the days the card is about standing out. */
@Composable
internal fun BoxScope.StoryWeekCard(story: MonthStory, insight: StoryInsight.Week, palette: StoryPalette, clock: StoryClock) {
    val fg = palette.onSlate
    StoryTop(stringResource(R.string.history_story_week_eyebrow), insight.headline(story.month), StoryInk(fg, palette.onGreen), clock, 0)
    val (ms, total) = StoryText.ofTotal(insight.onThoseDaysMs, insight.totalMs)
    // Beside the weekend's tall bars, or above the weekdays' ones.
    val room = if (insight.weekend) StoryRoom(236f, 104f, 18f, 14f) else StoryRoom(360f, 54f, 18f, 14f)
    val all = ms == total || insight.onThoseDaysMs == insight.totalMs
    val line = when {
        all && insight.day != null -> stringResource(R.string.history_story_week_day_all, insight.dayName())
        all -> stringResource(if (insight.weekend) R.string.history_story_week_weekend_all else R.string.history_story_week_weekday_all)
        insight.day != null -> stringResource(R.string.history_story_week_day_line, ms, total, insight.dayName())
        insight.weekend -> stringResource(R.string.history_story_week_weekend_line, ms, total)
        else -> stringResource(R.string.history_story_week_weekday_line, ms, total)
    }
    StoryFitText(line, room, StoryType.of(18f, weight = GoogleSansWeight.semiBold), fg, Modifier.zIndex(StoryLayers.FRONT).at(20f, 230f).storyRise(clock, 700))
    StoryWeekBars(insight, if (insight.weekend) 390f else 340f, StoryWeekSpot(20f, WEEK_BASE, 360f), WeekColors(palette.onGreen, palette.slateBar, fg), clock)
}

/** Where the week's bars stand: their left edge, the line they stand on and the width they share. */
internal class StoryWeekSpot(val x: Float, val base: Float, val width: Float)

internal class WeekColors(val those: Color, val others: Color, val label: Color)

/** Seven bars, Monday first, at most [tallest]; the days the pattern is about come last and brightest. */
@Composable
internal fun BoxScope.StoryWeekBars(insight: StoryInsight.Week, tallest: Float, spot: StoryWeekSpot, colors: WeekColors, clock: StoryClock) {
    val locale = currentLocale()
    val most = insight.perDay.max().coerceAtLeast(1L)
    val step = spot.width / 7f
    val width = step - 8f
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.base - tallest).size(spot.width.dp, (tallest + 30f).dp).clearAndSetSemantics { }) {
        insight.perDay.forEachIndexed { day, ms ->
            val those = insight.isAbout(day)
            val height = (tallest * ms / most).coerceAtLeast(18f)
            Box(
                Modifier.at(day * step + 4f, tallest - height).size(width.dp, height.dp).storyGrow(clock, if (those) 2_000 + day * 120 else 900 + day * 120)
                    .clip(RoundedCornerShape(minOf(width, height).div(2f).dp)).background(if (those) colors.those else colors.others),
            )
            StoryFitText(
                DayOfWeek.of(day + 1).getDisplayName(TextStyle.SHORT, locale),
                StoryRoom(step, 20f, 15f, 10f),
                StoryType.of(15f, weight = if (those) GoogleSansWeight.bold else GoogleSansWeight.regular).copy(textAlign = TextAlign.Center),
                colors.label,
                Modifier.at(day * step, tallest + 8f),
            )
        }
    }
}

// Short against long episodes

private const val LENGTH_BARS = 6

/** Your sweet spot: short and long episodes as bars as long as they are, each filled as far as it was heard. */
@Composable
internal fun BoxScope.StoryLengthCard(story: MonthStory, insight: StoryInsight.Length, palette: StoryPalette, clock: StoryClock) {
    StoryTop(stringResource(R.string.history_story_length_eyebrow), insight.headline(story.month), StoryInk(palette.onContainer), clock, 0)
    val longest = (insight.short + insight.long).maxOf { it.durationMs }
    LengthGroup(stringResource(R.string.history_story_length_short), insight.short, longest, 236f, LengthColors(if (insight.shortWins) palette.onGreen else palette.primary, palette.container, palette.onContainer), clock, 900)
    LengthGroup(stringResource(R.string.history_story_length_long), insight.long, longest, 468f, LengthColors(if (insight.shortWins) palette.primary else palette.onGreen, palette.container, palette.onContainer), clock, 2_400)
}

private class LengthColors(val on: Color, val off: Color, val text: Color)

@Composable
private fun BoxScope.LengthGroup(label: String, episodes: List<LengthEpisode>, longest: Long, y: Float, colors: LengthColors, clock: StoryClock, delay: Int) {
    Row(Modifier.zIndex(StoryLayers.FRONT).at(20f, y).width(360.dp).storyRise(clock, delay).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.SpaceBetween) {
        val style = StoryType.of(17f, 23f, GoogleSansWeight.bold)
        Text(label, style = style, color = colors.text, maxLines = 1)
        Text(finishedCount(episodes.count { it.finished }, episodes.size), style = style, color = colors.text, maxLines = 1)
    }
    StoryLengthBars(StoryLengths.shown(episodes, LENGTH_BARS), longest, StoryLengthSpot(20f, y + 34f, 360f, 184f), colors.on to colors.off, clock, delay + 300)
}

internal object StoryLengths {
    /** At most [most] of [episodes], as many of them finished as in all of them, the finished ones first. */
    fun shown(episodes: List<LengthEpisode>, most: Int): List<LengthEpisode> {
        if (episodes.size <= most) return episodes.sortedByDescending { it.played }
        val finished = (StoryInsight.rate(episodes) * most).roundToInt()
        return episodes.filter { it.finished }.take(finished) + episodes.filterNot { it.finished }.sortedByDescending { it.played }.take(most - finished)
    }
}

internal class StoryLengthSpot(val x: Float, val y: Float, val width: Float, val height: Float)

/** A bar per episode, as long as the episode next to the [longest], filled with [colors]' first as far as it was heard. */
@Composable
internal fun BoxScope.StoryLengthBars(episodes: List<LengthEpisode>, longest: Long, spot: StoryLengthSpot, colors: Pair<Color, Color>, clock: StoryClock, delay: Int) {
    val step = minOf(spot.height / episodes.size, 40f)
    val bar = step - 8f
    episodes.forEachIndexed { index, episode ->
        val width = (spot.width * episode.durationMs / longest).coerceAtLeast(bar)
        Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y + index * step).size(width.dp, bar.dp).storyRise(clock, delay + index * 120).clip(RoundedCornerShape(50)).background(colors.second)) {
            if (episode.played > 0f) Box(Modifier.fillMaxWidth(episode.played.coerceIn(0.05f, 1f)).fillMaxHeight().storyGrowX(clock, delay + 300 + index * 120).background(colors.first))
        }
    }
}
