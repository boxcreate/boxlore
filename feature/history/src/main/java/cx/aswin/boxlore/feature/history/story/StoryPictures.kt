package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.partName
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields

// The pictures the cards about a show and about the listener are made of.

/** Where a picture stands on the frame. */
internal class StorySpot(val x: Float, val y: Float, val width: Float, val height: Float)

/** Someone else's bar beside the listener's: between the track and the text, so it never looks like theirs. */
internal val StoryColors.other: Color get() = lerp(track, onTrack, 0.45f)

/** A number on a coloured shape. */
@Composable
internal fun BoxScope.StoryNumber(number: String, shape: Shape, spot: StorySpot, colors: StoryColors, modifier: Modifier) {
    Box(Modifier.zIndex(StoryLayers.FRONT).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp).then(modifier).clip(shape).background(colors.accent), contentAlignment = Alignment.Center) {
        StoryFitText(number, StoryRoom(spot.width * 0.7f, spot.height * 0.5f, spot.height * 0.42f, 20f), StoryType.headline().copy(textAlign = TextAlign.Center), colors.onAccent)
    }
}

internal object StoryGrid {
    private const val ONE_ROW = 10
    private const val TWO_ROWS = 24
    private const val WIDEST = 15
    private const val ROWS = 4

    /** How many episodes stand in a row when there are [count]. */
    fun perRow(count: Int): Int = when {
        count <= ONE_ROW -> count.coerceAtLeast(1)
        count <= TWO_ROWS -> (count + 1) / 2
        else -> WIDEST
    }

    /** The last of [episodes] there is room for. */
    fun shown(episodes: List<Float>): List<Float> = episodes.takeLast(WIDEST * ROWS)
}

/** A glass per episode, in the order they were played, each filled as far as it was heard. */
@Composable
internal fun BoxScope.StoryEpisodes(episodes: List<Float>, spot: StorySpot, colors: StoryColors, clock: StoryClock, delay: Int) {
    val shown = StoryGrid.shown(episodes)
    val perRow = StoryGrid.perRow(shown.size)
    val rows = shown.chunked(perRow)
    val gap = if (perRow > 8) 4f else 8f
    val width = ((spot.width + gap) / perRow - gap).coerceAtMost(82f)
    val height = (spot.height + gap) / rows.size - gap
    val shape = RoundedCornerShape((width / 2f).coerceAtMost(26f).dp)
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp).clearAndSetSemantics { }) {
        rows.forEachIndexed { row, items ->
            items.forEachIndexed { column, played ->
                val at = delay + (row * perRow + column) * 1_200 / shown.size
                Box(Modifier.at(column * (width + gap), row * (height + gap)).size(width.dp, height.dp).storyRise(clock, at).clip(shape).background(colors.track), contentAlignment = Alignment.BottomCenter) {
                    if (played >= BARELY) Box(Modifier.fillMaxWidth().fillMaxHeight(played.coerceAtMost(1f)).storyGrow(clock, at + 250).background(colors.accent))
                }
            }
        }
    }
}

/** Less than this of an episode would be a sliver in its glass. */
private const val BARELY = 0.06f

/** The month's days in their weeks, the [marked] ones in the accent. */
@Composable
internal fun BoxScope.StoryMonthDays(month: YearMonth, marked: List<LocalDate>, spot: StorySpot, colors: StoryColors, clock: StoryClock, delay: Int) {
    val first = WeekFields.of(currentLocale()).firstDayOfWeek
    val before = (month.atDay(1).dayOfWeek.value - first.value).mod(7)
    val weeks = (before + month.lengthOfMonth() + 6) / 7
    val gap = 6f
    val width = (spot.width + gap) / 7 - gap
    val height = (spot.height + gap) / weeks - gap
    val days = marked.mapTo(HashSet()) { it.dayOfMonth }
    val quiet = lerp(colors.track, colors.onTrack, 0.62f)
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp).clearAndSetSemantics { }) {
        for (day in 1..month.lengthOfMonth()) {
            val cell = before + day - 1
            val on = day in days
            Box(
                Modifier.at(cell % 7 * (width + gap), cell / 7 * (height + gap)).size(width.dp, height.dp).then(if (on) Modifier.storyPop(clock, delay + day * 45) else Modifier.storyRise(clock, delay - 300))
                    .clip(CircleShape).background(if (on) colors.accent else colors.track),
                contentAlignment = Alignment.Center,
            ) {
                Text(day.toString(), style = StoryType.of(14f, 18f, if (on) GoogleSansWeight.bold else GoogleSansWeight.regular), color = if (on) colors.onAccent else quiet, maxLines = 1)
            }
        }
    }
}

/** How the day is shared: [yours] in the accent for each part of it, beside [others] when there are any. */
@Composable
internal fun BoxScope.StoryDayShares(yours: List<Float>, others: List<Float>, legend: Pair<String, String>, spot: StorySpot, colors: StoryColors, clock: StoryClock, delay: Int) {
    val compared = others.isNotEmpty()
    val top = if (compared) 34f else 0f
    val tallest = spot.height - top - 28f
    val most = (yours + others).max().coerceAtLeast(0.01f)
    val step = spot.width / yours.size
    val bar = if (compared) 36f else 60f
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp).clearAndSetSemantics { }) {
        if (compared) {
            Row(Modifier.fillMaxWidth().height(22.dp).storyRise(clock, delay), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendItem(legend.first, colors.accent, colors.text)
                LegendItem(legend.second, colors.other, colors.text)
            }
        }
        yours.forEachIndexed { index, share ->
            val left = index * step + (step - if (compared) 2 * bar + 4f else bar) / 2f
            DayBar(StorySpot(left, top, bar, tallest), share / most, colors.accent, Modifier.storyGrow(clock, delay + 200 + index * 150))
            if (compared) DayBar(StorySpot(left + bar + 4f, top, bar, tallest), others[index] / most, colors.other, Modifier.storyGrow(clock, delay + 900 + index * 150))
            StoryFitText(partName(DayPart.entries[index]), StoryRoom(step - 4f, 20f, 15f, 10f), StoryType.of(15f, weight = GoogleSansWeight.semiBold).copy(textAlign = TextAlign.Center), colors.text, Modifier.at(index * step + 2f, top + tallest + 8f))
        }
    }
}

@Composable
private fun LegendItem(text: String, dot: Color, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
        Text(text, style = StoryType.of(14f, 18f, GoogleSansWeight.semiBold), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A bar standing on the bottom of [spot], [share] of its height. */
@Composable
private fun BoxScope.DayBar(spot: StorySpot, share: Float, color: Color, modifier: Modifier) {
    val height = (spot.height * share).coerceAtLeast(10f)
    Box(Modifier.at(spot.x, spot.y + spot.height - height).size(spot.width.dp, height.dp).then(modifier).clip(RoundedCornerShape(minOf(14f, height / 2f).dp)).background(color))
}

/** A bar per day of the month, the [marked] one in the accent with its date under it. */
@Composable
internal fun BoxScope.StoryMonthBars(perDay: List<Long>, marked: Int, spot: StorySpot, colors: StoryColors, clock: StoryClock, delay: Int) {
    val most = perDay.max().coerceAtLeast(1L)
    val step = spot.width / perDay.size
    val tallest = spot.height - 28f
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp).clearAndSetSemantics { }) {
        perDay.forEachIndexed { index, ms ->
            val on = index + 1 == marked
            DayBar(StorySpot(index * step + 1.5f, 0f, step - 3f, tallest), ms.toFloat() / most, if (on) colors.accent else colors.other, Modifier.storyGrow(clock, if (on) delay + 1_100 else delay + index * 25))
        }
        val width = 44f
        val left = ((marked - 0.5f) * step - width / 2f).coerceIn(0f, spot.width - width)
        Text(marked.toString(), style = StoryType.of(16f, 20f, GoogleSansWeight.bold).copy(textAlign = TextAlign.Center), color = colors.text, maxLines = 1, modifier = Modifier.at(left, tallest + 6f).size(width.dp, 22.dp).storyRise(clock, delay + 1_100))
    }
}

/** Where the covers of a wall go: how many stand in a row, and how large each is. */
internal class StoryWall(val perRow: Int, val size: Float, val gap: Float) {
    companion object {
        /** The largest covers with which [count] of them fill [spot]. */
        fun of(count: Int, spot: StorySpot, gap: Float = 8f): StoryWall = (1..count.coerceAtLeast(1)).map { perRow ->
            val rows = (count + perRow - 1) / perRow
            StoryWall(perRow, minOf((spot.width + gap) / perRow - gap, (spot.height + gap) / rows - gap), gap)
        }.maxBy { it.size }
    }
}

/** [shows]' covers filling [spot]; when there are [count] of them, more than fit, the last place says how many more. */
@Composable
internal fun BoxScope.StoryCovers(shows: List<StoryShow>, count: Int, spot: StorySpot, colors: StoryColors, clock: StoryClock, delay: Int, most: Int = WALL_MOST) {
    val places = minOf(count, most, shows.size + if (count > shows.size) 1 else 0)
    val covers = if (count > places) shows.take(places - 1) else shows.take(places)
    val wall = StoryWall.of(places, spot)
    val corner = (wall.size * 0.22f).coerceAtMost(44f)
    Box(Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, spot.height.dp)) {
        repeat(places) { place ->
            val at = Modifier.at(place % wall.perRow * (wall.size + wall.gap), place / wall.perRow * (wall.size + wall.gap)).storyPop(clock, delay + place * 110)
            covers.getOrNull(place)?.let { StoryArt(it, wall.size, corner, at) } ?: Box(at.size(wall.size.dp).clip(RoundedCornerShape(corner.dp)).background(colors.accent), contentAlignment = Alignment.Center) {
                StoryFitText("+${count - covers.size}", StoryRoom(wall.size - 12f, wall.size * 0.6f, wall.size * 0.4f, 13f), StoryType.headline().copy(textAlign = TextAlign.Center), colors.onAccent)
            }
        }
    }
}

private const val WALL_MOST = 12
