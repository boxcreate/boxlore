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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** "All 5 finished" or "8 of 9 finished". */
@Composable
internal fun finishedCount(finished: Int, of: Int): String =
    if (finished == of) pluralStringResource(R.plurals.history_story_fin_all, of, of) else stringResource(R.string.history_story_fin_some, finished, of)

/** A pill per episode, in the order they were played, each filled as far as it was heard. */
@Composable
internal fun StoryEpisodePills(episodes: List<Float>, on: Color, off: Color, height: Float, clock: StoryClock, delay: Int, modifier: Modifier = Modifier) {
    val gap = if (episodes.size > MANY_PILLS) 2f else 4f
    Row(modifier.fillMaxWidth().height(height.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
        episodes.takeLast(MOST_PILLS).forEachIndexed { index, played ->
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(off)) {
                if (played >= BARELY_PLAYED) Box(Modifier.fillMaxWidth(played).fillMaxHeight().storyGrowX(clock, delay + index * PILL_STEP_MS).background(on))
            }
        }
    }
}

private const val MANY_PILLS = 14
private const val MOST_PILLS = 30
private const val PILL_STEP_MS = 90

/** Less than this of an episode would be a sliver in its pill. */
private const val BARELY_PLAYED = 0.1f

/** What you finish: up to three shows with a pill per episode, then the one episode that was left, or that none was. */
@Composable
internal fun BoxScope.StoryFinishesCard(story: MonthStory, insight: StoryInsight.Finishes, palette: StoryPalette, clock: StoryClock) {
    val fg = palette.onGreen
    StoryTop(stringResource(R.string.history_story_fin_eyebrow), insight.headline(story.month), StoryInk(fg, StoryCard.FINISHES.nameColor(palette)), clock, 0)
    // Fewer shows get bigger rows, so the card stays full.
    val cover = when (insight.finishers.size) {
        1 -> 132f
        2 -> 100f
        else -> 76f
    }
    Column(Modifier.zIndex(StoryLayers.FRONT).at(20f, 232f).width(360.dp), verticalArrangement = Arrangement.spacedBy(FINISH_GAP.dp)) {
        insight.finishers.forEachIndexed { index, finisher ->
            val delay = 800 + index * 1_000
            Row(Modifier.height(cover.dp).storyRise(clock, delay).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                StoryArt(finisher.show, cover, cover * 0.25f)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(finisher.show.name, style = StoryType.of(17f, 22f, GoogleSansWeight.bold), color = fg, maxLines = if (cover > 80f) 2 else 1, overflow = TextOverflow.Ellipsis)
                    StoryEpisodePills(finisher.episodes, fg, palette.greenTrack, 24f, clock, delay + 400)
                    Text(finishedCount(finisher.finished, finisher.episodes.size), style = StoryType.of(15f, 20f), color = palette.onGreenQuiet, maxLines = 1)
                }
            }
        }
    }
    val top = 232f + insight.finishers.size * (cover + FINISH_GAP) + 18f
    val shown = 1_600 + insight.finishers.size * 1_000
    val away = insight.gotAway
    when {
        away != null -> StoryCallout(
            top,
            StoryWords(
                stringResource(R.string.history_story_fin_away),
                stringResource(R.string.history_story_quoted, away.title),
                if (away.leftAtMs >= MINUTE_MS) stringResource(R.string.history_story_fin_away_left, durationText(away.leftAtMs)) else null,
            ),
            palette,
            Modifier.storyPop(clock, shown),
        )
        insight.perfect.size == insight.finishers.size -> {
            val finished = insight.finishers.sumOf { it.finished }
            StoryCallout(top, StoryWords(stringResource(R.string.history_story_fin_none_away), pluralStringResource(R.plurals.history_story_fin_to_end, finished, finished), null), palette, Modifier.storyPop(clock, shown))
        }
    }
}

private const val FINISH_GAP = 22f
private const val MINUTE_MS = 60_000L

private class StoryWords(val small: String, val large: String, val after: String?)

@Composable
private fun BoxScope.StoryCallout(top: Float, words: StoryWords, palette: StoryPalette, modifier: Modifier) {
    Column(
        Modifier.zIndex(StoryLayers.FRONT).at(20f, top).width(360.dp).then(modifier)
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 10.dp)).background(palette.onGreen)
            .padding(horizontal = 22.dp, vertical = 18.dp).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(words.small, style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold), color = palette.greenInk)
        StoryFitText(words.large, StoryRoom(316f, 52f, 22f, 15f), StoryType.headline(), palette.greenInk)
        words.after?.let { Text(it, style = StoryType.of(16f, 22f), color = palette.greenInk) }
    }
}

/** A place for one of the smaller shows: its corner and the largest it may be. */
private class CoverSlot(val x: Float, val y: Float, val most: Float)

/** Below the top show, then beside it. */
private val OtherSlots = listOf(CoverSlot(20f, 495f, 143f), CoverSlot(177f, 495f, 143f), CoverSlot(279f, 236f, 101f), CoverSlot(279f, 348f, 101f))

/** Your main character: the show with over half the month, the others around it by their size. */
@Composable
internal fun BoxScope.StoryOneShowCard(story: MonthStory, insight: StoryInsight.OneShow, palette: StoryPalette, clock: StoryClock) {
    val fg = Color.White
    StoryTop(stringResource(R.string.history_story_one_eyebrow), insight.headline(story.month), StoryInk(fg, StoryCard.ONE_SHOW.nameColor(palette)), clock, 0)
    StoryArt(insight.top, 248f, 50f, Modifier.zIndex(StoryLayers.BACK).at(20f, 236f).storyPop(clock, 700))
    val biggest = insight.others.maxOfOrNull { it.ms }?.coerceAtLeast(1L) ?: 1L
    insight.others.zip(OtherSlots).forEachIndexed { index, (show, slot) ->
        // By area, so a show with a quarter of the time looks a quarter of the size.
        val size = slot.most * sqrt(show.ms.toFloat() / biggest).coerceIn(0.5f, 1f)
        StoryArt(show, size, size * 0.2f, Modifier.zIndex(StoryLayers.BACK).at(slot.x, slot.y).storyPop(clock, 1_800 + index * 250))
    }
    val (ms, total) = StoryText.ofTotal(insight.top.ms, insight.totalMs)
    Column(Modifier.zIndex(StoryLayers.FRONT).at(20f, 658f).width(360.dp).storyRise(clock, 3_200)) {
        Text(stringResource(R.string.history_story_of_total, ms, total), style = StoryType.of(18f, 25f, GoogleSansWeight.semiBold), color = fg, maxLines = 1)
        Text(pluralStringResource(R.plurals.history_story_one_rest, insight.otherCount, insight.otherCount), style = StoryType.of(18f, 25f, GoogleSansWeight.semiBold), color = fg, maxLines = 1)
    }
}

private const val QUIET_TOP = 316f

/** Without an episode to go back to, the picture stands in the middle of the room it leaves. */
private const val QUIET_TOP_ALONE = 376f
private const val QUIET_COVER = 196f

/** The show that went quiet: how much it was played the month before, and the episode to go back to. */
@Composable
internal fun BoxScope.StoryWentQuietCard(story: MonthStory, insight: StoryInsight.WentQuiet, palette: StoryPalette, clock: StoryClock, onPlay: (ListeningHistoryItem) -> Unit) {
    val locale = currentLocale()
    val fg = palette.deep
    StoryTop(stringResource(R.string.history_story_quiet_eyebrow), insight.headline(story.month), StoryInk(fg, StoryCard.WENT_QUIET.nameColor(palette)), clock, 0, StoryRoom(360f, 116f, 50f, 24f))
    val resume = insight.resume?.takeIf { !insight.backSince }
    val top = if (resume == null) QUIET_TOP_ALONE else QUIET_TOP
    val day = TimelineTime.shortDate(insight.lastPlayed, locale)
    val month = StoryText.monthName(story.month, locale)
    val stopped = if (insight.backSince) stringResource(R.string.history_story_quiet_back, day, month) else stringResource(R.string.history_story_quiet_since, day)
    StoryFitText(stopped, StoryRoom(360f, 52f, 18f, 14f), StoryType.of(18f, weight = GoogleSansWeight.semiBold), fg, Modifier.zIndex(StoryLayers.FRONT).at(20f, 250f).storyRise(clock, 1_600))
    StoryArt(insight.show, QUIET_COVER, 40f, Modifier.zIndex(StoryLayers.BACK).at(20f, top).storyPop(clock, 900))
    val before = StoryText.monthName(story.month.minusMonths(1), locale)
    val bars = stringResource(R.string.history_story_quiet_bars, StoryText.hoursLong(insight.show.ms), before, month)
    Box(Modifier.zIndex(StoryLayers.BACK).at(232f, top).size(152.dp, 224.dp).clearAndSetSemantics { contentDescription = bars }) {
        QuietBar(0f, QUIET_COVER, StoryText.hoursShort(insight.show.ms), StoryText.monthShort(story.month.minusMonths(1), locale), QuietColors(palette.vivid, Color.White, fg), clock, 2_200)
        QuietBar(78f, 10f, StoryText.hoursShort(0L), StoryText.monthShort(story.month, locale), QuietColors(palette.paleBar, fg, fg), clock, 2_800)
    }
    if (resume == null) return
    StoryFitText(resume.episodeTitle, StoryRoom(360f, 40f, 16f, 13f), StoryType.of(16f, weight = GoogleSansWeight.bold), fg, Modifier.zIndex(StoryLayers.FRONT).at(20f, 546f).storyRise(clock, 2_900))
    StoryWave((resume.progressMs.toFloat() / resume.durationMs).coerceIn(0.05f, 0.95f), palette, clock, 3_000)
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier.zIndex(StoryLayers.BUTTONS).at(20f, 634f).size(360.dp, 64.dp).storyRise(clock, 3_800).clip(shape).background(fg)
            .expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control) { onPlay(resume) }.semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.onContainer, modifier = Modifier.size(26.dp))
        Text(stringResource(R.string.history_story_quiet_finish, durationText(insight.remainingMs)), style = StoryType.of(18f, 24f, GoogleSansWeight.bold), color = palette.onContainer, maxLines = 1)
    }
}

private class QuietColors(val bar: Color, val inside: Color, val label: Color)

/** A month's bar, its hours inside it, or above it when it is too short. */
@Composable
private fun BoxScope.QuietBar(x: Float, height: Float, hours: String, month: String, colors: QuietColors, clock: StoryClock, delay: Int) {
    val inside = height > 60f
    Box(Modifier.at(x + 4f, QUIET_COVER - height).size(66.dp, height.dp).storyGrow(clock, delay).clip(RoundedCornerShape(minOf(24f, height / 2f).dp)).background(colors.bar))
    StoryFitText(
        hours,
        StoryRoom(if (inside) 58f else 74f, 28f, 24f, 13f),
        StoryType.headline().copy(textAlign = TextAlign.Center),
        if (inside) colors.inside else colors.label,
        Modifier.at(if (inside) x + 8f else x, if (inside) QUIET_COVER / 2f - 14f else QUIET_COVER - height - 34f).storyRise(clock, delay + 400),
    )
    Text(month, style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold).copy(textAlign = TextAlign.Center), color = colors.label, maxLines = 1, modifier = Modifier.at(x, QUIET_COVER + 6f).width(74.dp).storyRise(clock, delay))
}

/** The episode's progress as a wave as far as it was heard, then the straight line left to play. */
@Composable
private fun BoxScope.StoryWave(played: Float, palette: StoryPalette, clock: StoryClock, delay: Int) {
    Canvas(Modifier.zIndex(StoryLayers.BACK).at(24f, 594f).size(352.dp, 28.dp)) {
        val end = size.width * played
        val middle = size.height / 2f
        val stroke = 8.dp.toPx()
        drawLine(palette.paleBar, Offset((end + 16.dp.toPx()).coerceAtMost(size.width), middle), Offset(size.width, middle), stroke, StrokeCap.Round)
        val drawn = end * clock.at(delay, 1_600, StoryMotion.Standard)
        val step = 2.dp.toPx()
        val wave = Path().apply {
            moveTo(0f, middle)
            var x = 0f
            while (x < drawn) {
                x = minOf(x + step, drawn)
                lineTo(x, middle + 7.dp.toPx() * sin(x / 30.dp.toPx() * 2 * PI).toFloat())
            }
        }
        drawPath(wave, palette.vivid, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
