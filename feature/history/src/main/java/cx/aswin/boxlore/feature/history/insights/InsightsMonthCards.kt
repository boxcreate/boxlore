package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.StoryNames
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.sqrt

/** This month: a bubble a day, as big as its listening, joined through days in a row. A tap opens the day. */
@Composable
internal fun MonthCard(month: MonthDays, today: LocalDate, palette: StoryPalette, onOpenDay: (LocalDate) -> Unit) {
    val locale = currentLocale()
    ColorCard(palette.onGreen, padding = PaddingValues(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 20.dp)) {
        val big = month.big
        val headline = big?.let { bigDayHeadline(it.date) } ?: stringResource(R.string.history_ins_your_month, StoryText.monthName(month.month, locale))
        CardHeadline(AnnotatedString(headline), palette.greenInk, palette.greenInk, Modifier.padding(horizontal = 8.dp))
        if (big != null) Text(StoryNames.colored(big.fact(), palette.vivid), style = StoryType.of(17f, 23f), color = palette.greenInk, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp))
        Column(Modifier.align(Alignment.CenterHorizontally).padding(top = 18.dp).widthIn(max = GRID_MAX).testTag(MONTH_GRID_TAG)) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, locale), style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = palette.greenTrack, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
            month.cells.chunked(DAYS).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(DAYS) { index ->
                        val date = week.getOrNull(index)
                        // The big day is wider than its cell and stands over the days beside it.
                        Box(Modifier.zIndex(if (date != null && date == big?.date) 1f else 0f).weight(1f)) { date?.let { MonthDay(it, dayOf(month, week, index), today, palette, onOpenDay) } }
                    }
                }
            }
        }
    }
}

private const val DAYS = 7
private val GRID_MAX = 480.dp

/** The month's days: their test tag. */
const val MONTH_GRID_TAG = "insights_month"

/** One day's listening against the month's biggest, and whether the days beside it in its week had any. */
private class DayMark(val ms: Long, val share: Float, val big: Boolean, val joinsBefore: Boolean, val joinsAfter: Boolean)

private fun dayOf(month: MonthDays, week: List<LocalDate?>, index: Int): DayMark {
    val listened = { at: Int -> week.getOrNull(at)?.let { month.listened[it] } ?: 0L }
    val ms = listened(index)
    val most = month.listened.values.maxOrNull() ?: 1L
    return DayMark(ms, sqrt(ms.toFloat() / most), week[index] == month.big?.date, listened(index - 1) > 0L, listened(index + 1) > 0L)
}

@Composable
private fun MonthDay(date: LocalDate, day: DayMark, today: LocalDate, palette: StoryPalette, onOpenDay: (LocalDate) -> Unit) {
    val listened = day.ms > 0L
    val name = TimelineTime.shortDate(date, currentLocale())
    val described = stringResource(R.string.history_jump_day, if (date == today) stringResource(R.string.history_jump_today, name) else name, durationText(day.ms))
    val shape = if (day.big) Scallops.small else CircleShape
    val press = Modifier.expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control) { onOpenDay(date) }.clearAndSetSemantics {
        contentDescription = described
        role = Role.Button
        onClick {
            onOpenDay(date)
            true
        }
    }
    Box(Modifier.fillMaxWidth().height(BIG_DAY), contentAlignment = Alignment.Center) {
        if (listened) DayBand(day, palette)
        Box(Modifier.requiredSize(if (day.big) BIG_DAY else 48.dp).then(if (listened) press else Modifier), contentAlignment = Alignment.Center) {
            if (listened) ColorShape(if (day.big) palette.vivid else palette.greenInk, shape, Modifier.requiredSize(if (day.big) BIG_DAY else maxOf(SMALLEST, 46.dp * day.share)))
            Text(
                date.dayOfMonth.toString(),
                style = StoryType.of((if (day.big) 17f else 14f) * numberScale(), 20f, if (listened) GoogleSansWeight.bold else GoogleSansWeight.medium),
                color = if (listened) Color.White else palette.greenTrack,
                maxLines = 1,
            )
        }
    }
}

/** The band behind a listened day, joined to the listened days beside it. */
@Composable
private fun DayBand(day: DayMark, palette: StoryPalette) {
    val start = if (day.joinsBefore) 0.dp else 23.dp
    val end = if (day.joinsAfter) 0.dp else 23.dp
    Box(Modifier.fillMaxWidth().padding(start = if (day.joinsBefore) 0.dp else 3.dp, end = if (day.joinsAfter) 0.dp else 3.dp).height(46.dp).clip(RoundedCornerShape(start, end, end, start)).background(palette.onGreenQuiet))
}

private val BIG_DAY = 58.dp

/** A day's number grows with the text size only as far as its bubble holds it. */
@Composable
private fun numberScale(): Float = minOf(1f, 1.3f / LocalDensity.current.fontScale)

/** Small enough to read as little, large enough for its number. */
private val SMALLEST = 26.dp

/** Two shapes: the most episodes in a day of the period, and the episodes finished so far with the next round number. */
@Composable
internal fun RecordsCard(records: Records, palette: StoryPalette) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val side = minOf(SCALLOP, maxWidth * 0.55f)
        val wide = minOf(SCALLOP * 1.4f, maxWidth)
        val hasMost = records.mostInOneDay > 0
        // Very large text gets the whole width, one under the other.
        if (LocalDensity.current.fontScale >= STACKED_FROM) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasMost) MostInOneDay(records.mostInOneDay, wide, palette)
                EpisodesFinished(records.milestone, RoundedCornerShape(CardCorner), palette, Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasMost) MostInOneDay(records.mostInOneDay, side, palette)
                EpisodesFinished(records.milestone, if (hasMost) RoundedCornerShape(28.dp, 72.dp, 72.dp, 28.dp) else RoundedCornerShape(CardCorner), palette, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MostInOneDay(count: Int, side: Dp, palette: StoryPalette) {
    ColorShape(palette.vivid, Scallops.small, Modifier.size(side)) {
        Column(Modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
            BigNumber(count.toString(), side.value * 0.34f, 28f, Color.White)
            Text(pluralStringResource(R.plurals.history_ins_most_in_day, count), style = StoryType.of(15f, 19f, GoogleSansWeight.medium), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.width(side * 0.62f))
        }
    }
}

@Composable
private fun EpisodesFinished(milestone: FinishedMilestone, shape: Shape, palette: StoryPalette, modifier: Modifier) {
    val left = milestone.next - milestone.finished
    Column(modifier.clip(shape).background(palette.primary).padding(horizontal = 20.dp, vertical = 26.dp).semantics(mergeDescendants = true) { }) {
        BigNumber(milestone.finished.toString(), 64f, 28f, palette.onPrimary)
        Text(pluralStringResource(R.plurals.history_early_finished, milestone.finished), style = StoryType.of(16f, 21f, GoogleSansWeight.semiBold), color = palette.onPrimary)
        Text(pluralStringResource(R.plurals.history_ins_to_milestone, left, left, milestone.next), style = StoryType.of(16f, 21f, GoogleSansWeight.medium), color = palette.onPrimary, modifier = Modifier.padding(top = 4.dp))
    }
}

private const val STACKED_FROM = 1.6f
private val SCALLOP = 208.dp

/** "The 4th was your big day". */
@Composable
internal fun bigDayHeadline(date: LocalDate): String = stringResource(R.string.history_ins_big_day_was, InsightsWording.dayOfMonth(date.dayOfMonth, currentLocale()))

/** "6 h 37 min, most of it Sherlock Holmes Short Stories.", the show's name marked to be coloured. */
@Composable
internal fun BigDay.fact(): AnnotatedString = StoryNames.read(
    mostly?.let { stringResource(R.string.history_ins_big_day_mostly, durationText(ms), StoryNames.mark(it)) }
        ?: pluralStringResource(R.plurals.history_ins_big_day_across, shows, durationText(ms), shows),
)
