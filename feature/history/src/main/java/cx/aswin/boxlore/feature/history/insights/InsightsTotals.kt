package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.format.TextStyle

/** Time listened, then the streak: two pieces that belong together. */
@Composable
internal fun TotalsCard(time: TimeListened, streak: Streak, period: ListeningPeriod, palette: StoryPalette) {
    Column(verticalArrangement = Arrangement.spacedBy(JoinGap)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(CardCorner, CardCorner, JoinCorner, JoinCorner)).background(palette.vivid)) {
            ColorShape(palette.bands.first(), Scallops.small, Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-30).dp).size(184.dp))
            Column(Modifier.padding(horizontal = 24.dp, vertical = 22.dp).semantics(mergeDescendants = true) { }) {
                Text(stringResource(R.string.history_ins_time_title), style = StoryType.of(16f, 20f, GoogleSansWeight.semiBold), color = Color.White)
                BigNumber(if (time.totalMs > 0L) StoryText.roughly(time.totalMs) else pluralStringResource(R.plurals.history_story_hours_long, 0, 0), 78f, 40f, Color.White)
                if (time.totalMs > 0L) Text(perDayText(time.perDayMs), style = StoryType.of(16f, 20f, GoogleSansWeight.medium), color = Color.White)
                comparisonText(time, period)?.let { Text(it, style = StoryType.of(16f, 20f, GoogleSansWeight.medium), color = palette.onContainer, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(JoinCorner, JoinCorner, CardCorner, CardCorner)).background(palette.greenInk).padding(horizontal = 24.dp, vertical = 22.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val days = if (streak.days == 0) stringResource(R.string.history_ins_streak_none) else pluralStringResource(R.plurals.history_ins_streak_days, streak.days, streak.days)
                BigNumber(days, 46f, 28f, palette.onGreen)
                Text(streak.line(), style = StoryType.of(16f, 20f, GoogleSansWeight.medium), color = palette.onGreen)
            }
            StreakWeek(streak.week, palette, Modifier.padding(top = 22.dp))
        }
    }
}

/** The last seven days as a chain: days in a row are joined, and today is the big one at its end. */
@Composable
private fun StreakWeek(week: List<StreakDay>, palette: StoryPalette, modifier: Modifier) {
    val locale = currentLocale()
    val listened = week.count { it.listened }
    val label = pluralStringResource(R.plurals.history_ins_streak_week, listened, listened, week.size)
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        week.forEachIndexed { index, day ->
            val today = index == week.lastIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChainLink(
                    link = Link(day.listened, joinsBefore = day.listened && week.getOrNull(index - 1)?.listened == true, joinsAfter = day.listened && week.getOrNull(index + 1)?.listened == true, last = today),
                    palette = palette,
                )
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    style = StoryType.of(14f, 18f, if (today) GoogleSansWeight.bold else GoogleSansWeight.medium),
                    color = if (today) palette.onGreen else palette.onGreenQuiet,
                    maxLines = 1,
                )
            }
        }
    }
}

/** One day of a chain: done or not, joined to its neighbours, and whether it is the [last] one. */
internal class Link(val done: Boolean, val joinsBefore: Boolean, val joinsAfter: Boolean, val last: Boolean)

@Composable
internal fun ChainLink(link: Link, palette: StoryPalette) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(LINK_HEIGHT), contentAlignment = Alignment.Center) {
        // On a small phone the days are smaller, so their joins still show.
        val done = minOf(36.dp, maxWidth - 6.dp)
        Row(Modifier.fillMaxWidth().height(10.dp)) {
            listOf(link.joinsBefore, link.joinsAfter).forEach { joins ->
                Box(Modifier.weight(1f).height(10.dp).then(if (joins) Modifier.background(palette.greenTrack) else Modifier))
            }
        }
        when {
            link.done && link.last -> ColorShape(palette.onGreen, Scallops.small, Modifier.requiredSize(LINK_HEIGHT)) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = palette.greenInk, modifier = Modifier.size(28.dp))
            }
            link.done -> ColorShape(palette.onGreenQuiet, CircleShape, Modifier.requiredSize(done)) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.greenInk, modifier = Modifier.size(20.dp))
            }
            // Still open: today waits in its bigger shape.
            link.last -> ColorShape(palette.greenTrack, Scallops.small, Modifier.requiredSize(LINK_HEIGHT))
            else -> ColorShape(palette.greenTrack, CircleShape, Modifier.requiredSize(14.dp))
        }
    }
}

private val LINK_HEIGHT = 52.dp
