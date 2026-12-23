package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLogo
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.InsightsWording
import cx.aswin.boxlore.feature.history.insights.partName
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.YearMonth
import kotlin.math.roundToInt

/** Where the share card sits on the frame: what gets shared is cut from here. */
internal object StoryShareSpot {
    const val X = 36f
    const val Y = 132f
    const val WIDTH = 328f
    const val HEIGHT = 450f
    const val CORNER = 40f
}

/** The picture's part of the share card, under its words: its top, height and side margins, in card dp. */
private const val ART_TOP = 160f
private const val ART_HEIGHT = 208f
private const val ART_EDGE = 24f
private const val ART_WIDTH = StoryShareSpot.WIDTH - 2 * ART_EDGE

/** The last card: the month in one line, drawn from its strongest pattern, to share or watch again. */
@Composable
internal fun BoxScope.StoryShareCard(story: MonthStory, palette: StoryPalette, clock: StoryClock, onShare: () -> Unit, onWatchAgain: () -> Unit) {
    val month = StoryText.monthName(story.month, currentLocale())
    Text(
        stringResource(R.string.history_story_share_eyebrow, month),
        style = StoryType.of(16f, 22f, GoogleSansWeight.semiBold),
        color = palette.onPrimary,
        maxLines = 1,
        modifier = Modifier.zIndex(StoryLayers.FRONT).at(20f, 92f).width(330.dp).storyRise(clock),
    )
    StoryShareArt(story, palette, clock, Modifier.zIndex(StoryLayers.BACK).at(StoryShareSpot.X, StoryShareSpot.Y).storyRise(clock, 300))
    Row(Modifier.zIndex(StoryLayers.BUTTONS).at(StoryShareSpot.X, 604f).size(StoryShareSpot.WIDTH.dp, 60.dp).storyRise(clock, 2_600), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ShareButton(stringResource(R.string.history_story_share_button), Icons.Rounded.Share, palette.onPrimary to Color.White, 30f, Modifier.weight(1.15f), onShare)
        ShareButton(stringResource(R.string.history_story_watch_again), null, palette.podium to palette.onPrimary, 20f, Modifier.weight(1f), onWatchAgain)
    }
}

@Composable
private fun ShareButton(text: String, icon: ImageVector?, colors: Pair<Color, Color>, corner: Float, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(corner.dp)
    Row(
        modifier.fillMaxHeight().clip(shape).background(colors.first).expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = colors.second, modifier = Modifier.size(20.dp)) }
        if (icon == null) {
            StoryFitText(text, StoryRoom(BUTTON_ROOM, 44f, 17f, 13f), StoryType.of(17f, weight = GoogleSansWeight.bold).copy(textAlign = TextAlign.Center), colors.second)
        } else {
            Text(text, style = StoryType.of(17f, 22f, GoogleSansWeight.bold), color = colors.second, maxLines = 1)
        }
    }
}

/** The words' width in the button beside Share. */
private const val BUTTON_ROOM = 128f

/** The card that gets shared: "My December turned to fiction", its picture, and where to listen. */
@Composable
internal fun StoryShareArt(story: MonthStory, palette: StoryPalette, clock: StoryClock, modifier: Modifier = Modifier) {
    val lead = story.lead
    val mine = stringResource(R.string.history_story_share_my, StoryText.monthName(story.month, currentLocale()))
    val line = lead.shareLine()
    val label = stringResource(R.string.history_story_share_card_label, mine, line.text)
    Box(modifier.size(StoryShareSpot.WIDTH.dp, StoryShareSpot.HEIGHT.dp).clip(RoundedCornerShape(StoryShareSpot.CORNER.dp)).background(palette.ink).clearAndSetSemantics { contentDescription = label }) {
        Text(mine, style = StoryType.of(16f, 22f, GoogleSansWeight.semiBold), color = palette.onInkQuiet, maxLines = 1, modifier = Modifier.at(ART_EDGE, 24f).width(ART_WIDTH.dp).storyRise(clock, 700))
        StoryFitText(StoryNames.colored(line, palette.onGreen), StoryRoom(ART_WIDTH + 8f, 98f, 43f, 22f), StoryType.headline(), palette.paper, Modifier.at(ART_EDGE, 48f).storyRise(clock, 1_000))
        when (lead) {
            is StoryInsight.Changed -> ShareChanged(story, lead, palette, clock)
            is StoryInsight.Binge -> ShareBinge(lead, palette, clock)
            is StoryInsight.DayParts -> ShareDayParts(lead, palette, clock)
            is StoryInsight.Week -> StoryWeekBars(lead, ART_HEIGHT - 24f, StoryWeekSpot(ART_EDGE, ART_TOP + ART_HEIGHT - 20f, ART_WIDTH), WeekColors(palette.onGreen, palette.bands[1], palette.onInkQuiet), clock)
            is StoryInsight.Length -> ShareLength(lead, palette, clock)
            is StoryInsight.Tried -> StoryCovers(lead.shows, lead.shows.size, SHARE_SPOT, StoryTone.INK.of(palette), clock, SHARE_MAIN_MS, SHARE_COVERS)
            is StoryInsight.Compared -> if (lead.kind == ComparedKind.SHOW_COUNT) StoryCovers(lead.shows, lead.yours.roundToInt(), SHARE_SPOT, StoryTone.INK.of(palette), clock, SHARE_MAIN_MS, SHARE_COVERS) else ShareFact(lead.shows.first(), lead.shareStat(story.month), palette, clock)
            else -> ShareFact(lead.shows.first(), lead.shareStat(story.month), palette, clock)
        }
        Row(Modifier.align(Alignment.BottomStart).padding(start = ART_EDGE.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val onWave = lead is StoryInsight.Changed
            Text(stringResource(R.string.history_story_share_listen_on), style = StoryType.of(14f, 20f), color = if (onWave) palette.greenInk else palette.onInkQuiet)
            BoxLoreLogo(textColor = if (onWave) palette.ink else palette.paper, height = 13.dp)
        }
    }
}

private const val SHARE_MAIN_MS = 1_300

/**
 * The month's change as a wave over the card, rising or falling with the listening: the show behind it on the
 * high side, the month before's hours and this one's either side of the slope.
 */
@Composable
private fun BoxScope.ShareChanged(story: MonthStory, lead: StoryInsight.Changed, palette: StoryPalette, clock: StoryClock) {
    val locale = currentLocale()
    val genre = lead.kind == ChangeKind.TOOK_OVER || lead.kind == ChangeKind.ADDED
    val (before, now) = if (genre) lead.main.previousMs to lead.main.ms else lead.previousMs to lead.totalMs
    val rises = now >= before
    val wave = remember(rises) { shareWave(rises) }
    Canvas(Modifier.at(0f, 0f).size(StoryShareSpot.WIDTH.dp, StoryShareSpot.HEIGHT.dp).storyWipe(clock, SHARE_MAIN_MS)) {
        scale(density, density, Offset.Zero) { drawPath(wave, palette.onGreen) }
    }
    val then = StoryText.monthTitle(story.month.minusMonths(1), locale)
    val soon = Modifier.storyRise(clock, SHARE_MAIN_MS)
    val last = Modifier.storyRise(clock, SHARE_MAIN_MS + 1_200)
    // What grew, or what is still played most in a quieter month.
    val shows = if (rises) lead.main.shows else lead.groups.filter { it.ms > 0L }.flatMap { it.shows }
    val show = shows.maxByOrNull { it.ms }
    if (rises) {
        ShareAmount(then, before, ShareAmountSpot(ART_EDGE, 232f, 92f, 21f), palette.onInkQuiet to palette.paper, soon)
        show?.let { StoryArt(it, 166f, 32f, Modifier.at(StoryShareSpot.WIDTH - ART_EDGE - 166f, 190f).storyPop(clock, SHARE_MAIN_MS + 700)) }
        StoryFitText(StoryText.hoursLong(now), StoryRoom(190f, 40f, 34f, 18f), StoryType.headline().copy(textAlign = TextAlign.End), palette.greenInk, Modifier.at(StoryShareSpot.WIDTH - ART_EDGE - 190f, 359f).then(last))
    } else {
        ShareAmount(then, before, ShareAmountSpot(ART_EDGE, 194f, 120f, 21f), palette.greenInk to palette.greenInk, soon)
        show?.let { StoryArt(it, 136f, 28f, Modifier.at(ART_EDGE, 252f).storyPop(clock, SHARE_MAIN_MS + 700)) }
        ShareAmount(StoryText.monthTitle(story.month, locale), now, ShareAmountSpot(StoryShareSpot.WIDTH - ART_EDGE - 112f, 194f, 112f, 30f, TextAlign.End), palette.onInkQuiet to palette.paper, last)
    }
}

/** The wave's outline, down to the card's bottom edge: low on one side, high on the other. */
private fun shareWave(rises: Boolean): Path {
    val edge = { at: Float -> if (rises) at else StoryShareSpot.WIDTH - at }
    // Falling, the slope leaves the later hours, on its right, more room.
    val slope = { at: Float -> if (rises) at else StoryShareSpot.WIDTH - at - 30f }
    return Path().apply {
        moveTo(edge(0f), WAVE_LOW)
        lineTo(slope(14f), WAVE_LOW)
        cubicTo(slope(126f), WAVE_LOW, slope(94f), WAVE_HIGH, slope(196f), WAVE_HIGH)
        lineTo(edge(StoryShareSpot.WIDTH), WAVE_HIGH)
        lineTo(edge(StoryShareSpot.WIDTH), StoryShareSpot.HEIGHT)
        lineTo(edge(0f), StoryShareSpot.HEIGHT)
        close()
    }
}

private const val WAVE_LOW = 352f
private const val WAVE_HIGH = 172f

/** An amount's corner, width, largest size and side on the share card. */
private class ShareAmountSpot(val x: Float, val y: Float, val width: Float, val largest: Float, val align: TextAlign = TextAlign.Start)

/** A month over its hours; [colors] are the month's and the hours'. */
@Composable
private fun BoxScope.ShareAmount(month: String, ms: Long, spot: ShareAmountSpot, colors: Pair<Color, Color>, modifier: Modifier) {
    Column(Modifier.at(spot.x, spot.y).width(spot.width.dp).then(modifier)) {
        Text(month, style = StoryType.of(14f, 18f).copy(textAlign = spot.align), color = colors.first, maxLines = 1, modifier = Modifier.fillMaxWidth())
        StoryFitText(StoryText.hoursLong(ms), StoryRoom(spot.width, spot.largest * 1.2f, spot.largest, 13f), StoryType.headline().copy(textAlign = spot.align), colors.second)
    }
}

private val SHARE_SPOT = StorySpot(ART_EDGE, ART_TOP, ART_WIDTH, ART_HEIGHT)
private const val SHARE_COVERS = 8

/** The number that says what the card is about, for the ones whose picture is a cover beside it; null when there is none. */
@Composable
private fun StoryInsight.shareStat(month: YearMonth): StoryStat? = when (this) {
    is StoryInsight.ShowIs -> stat()
    is StoryInsight.Compared -> StoryStat(kind.amount(yours), stringResource(R.string.history_story_versus, stringResource(kind.against()), kind.amount(usual)))
    is StoryInsight.OneShow -> if (otherCount == 0) null else StoryStat(stringResource(R.string.history_ins_percent, InsightsWording.percent(top.ms.toFloat() / totalMs)), stringResource(R.string.history_story_share_one_part))
    is StoryInsight.Holds -> StoryStat(held.finished.toString(), stringResource(R.string.history_story_fin_stat, held.episodes.size))
    is StoryInsight.DayClock -> StoryStat(stringResource(R.string.history_ins_percent, InsightsWording.percent(parts[part.ordinal])), stringResource(partStat(part)))
    is StoryInsight.BigDay -> StoryStat(StoryText.hoursShort(ms), TimelineTime.shortDate(date, currentLocale()))
    is StoryInsight.Milestone -> StoryStat(number.toString(), stringResource(R.string.history_story_milestone_stat))
    is StoryInsight.WentQuiet -> StoryStat(StoryText.hoursShort(show.ms), StoryText.monthTitle(month.minusMonths(1), currentLocale()))
    else -> null
}

/** A show's cover, with the number beside it when there is one. */
@Composable
private fun BoxScope.ShareFact(show: StoryShow, stat: StoryStat?, palette: StoryPalette, clock: StoryClock) {
    StoryArt(show, 184f, 38f, Modifier.at(if (stat == null) (StoryShareSpot.WIDTH - 184f) / 2f else ART_EDGE, ART_TOP + 10f).storyPop(clock, SHARE_MAIN_MS))
    if (stat == null) return
    val width = ART_WIDTH - 184f - 14f
    Column(Modifier.at(ART_EDGE + 198f, ART_TOP + 10f).size(width.dp, 184.dp).storyRise(clock, SHARE_MAIN_MS + 600), verticalArrangement = Arrangement.Center) {
        StoryFitText(stat.number, StoryRoom(width, 50f, 40f, 17f), StoryType.headline(), palette.onGreen)
        StoryFitText(stat.label, StoryRoom(width, 116f, 15f, 12f), StoryType.of(15f), palette.onInkQuiet)
    }
}

@Composable
private fun BoxScope.ShareBinge(lead: StoryInsight.Binge, palette: StoryPalette, clock: StoryClock) {
    StoryArt(lead.show, 104f, 24f, Modifier.at(ART_EDGE, ART_TOP + 52f).storyPop(clock, SHARE_MAIN_MS))
    val shown = lead.episodes.take(SHARE_BARS)
    val longest = shown.maxOf { it.ms }.coerceAtLeast(1L)
    Row(Modifier.at(ART_EDGE + 122f, ART_TOP + 8f).size((ART_WIDTH - 122f).dp, 192.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { index, episode ->
            val t = if (shown.size == 1) 0f else index.toFloat() / (shown.size - 1)
            Box(Modifier.weight(1f).height((192f * episode.ms / longest).coerceAtLeast(28f).dp).storyPop(clock, SHARE_MAIN_MS + 200 + index * 90).clip(RoundedCornerShape(50)).background(lerp(palette.vivid, palette.nightTo, t)))
        }
    }
}

private const val SHARE_BARS = 12

@Composable
private fun BoxScope.ShareDayParts(lead: StoryInsight.DayParts, palette: StoryPalette, clock: StoryClock) {
    listOf(lead.first, lead.second).forEachIndexed { index, part ->
        Column(Modifier.at(ART_EDGE + index * 144f, ART_TOP + 14f).width(136.dp).storyRise(clock, SHARE_MAIN_MS + index * 600), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StoryArt(part.show, 136f, 30f)
            StoryFitText(partName(part.part), StoryRoom(136f, 26f, 18f, 13f), StoryType.of(18f, weight = GoogleSansWeight.bold), palette.paper)
        }
    }
}

@Composable
private fun BoxScope.ShareLength(lead: StoryInsight.Length, palette: StoryPalette, clock: StoryClock) {
    val longest = (lead.short + lead.long).maxOf { it.durationMs }
    val off = palette.container
    StoryLengthBars(StoryLengths.shown(lead.short, SHARE_LENGTHS), longest, StoryLengthSpot(ART_EDGE, ART_TOP + 10f, ART_WIDTH, 92f), (if (lead.shortWins) palette.onGreen else palette.primary) to off, clock, SHARE_MAIN_MS)
    StoryLengthBars(StoryLengths.shown(lead.long, SHARE_LENGTHS), longest, StoryLengthSpot(ART_EDGE, ART_TOP + 112f, ART_WIDTH, 92f), (if (lead.shortWins) palette.primary else palette.onGreen) to off, clock, SHARE_MAIN_MS + 500)
}

private const val SHARE_LENGTHS = 3
