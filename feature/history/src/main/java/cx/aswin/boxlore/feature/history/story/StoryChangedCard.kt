package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.timeline.currentLocale

/** A group's band across the card: where it sits and how thick it is in each month, in frame dp from the chart's top. */
internal data class StoryBand(val group: ChangeGroup, val leftTop: Float, val leftHeight: Float, val rightTop: Float, val rightHeight: Float)

internal object StoryBands {
    const val TOP = 262f
    const val HEIGHT = 420f
    private const val GAP = 6f
    private const val THINNEST = 5f

    /** [groups] stacked in both months, as thick as their listening, the fuller month filling the chart. */
    fun of(groups: List<ChangeGroup>): List<StoryBand> {
        val fullest = maxOf(groups.sumOf { it.previousMs }, groups.sumOf { it.ms }).coerceAtLeast(1L)
        val perMs = (HEIGHT - (groups.size - 1) * GAP - groups.size * THINNEST) / fullest
        var left = 0f
        var right = 0f
        return groups.map { group ->
            val band = StoryBand(group, left, THINNEST + group.previousMs * perMs, right, THINNEST + group.ms * perMs)
            left += band.leftHeight + GAP
            right += band.rightHeight + GAP
            band
        }
    }

    /** A band's outline: flat at both ends with round corners, and one bend between the months. */
    fun path(band: StoryBand): Path {
        val left = 20f
        val right = 380f
        val bendFrom = 132f
        val bendTo = 232f
        val middle = (bendFrom + bendTo) / 2f
        val lt = band.leftTop
        val lh = band.leftHeight
        val rt = band.rightTop
        val rh = band.rightHeight
        val lr = minOf(CORNER, lh / 2f)
        val rr = minOf(CORNER, rh / 2f)
        return Path().apply {
            moveTo(left + lr, lt)
            lineTo(bendFrom, lt)
            cubicTo(middle, lt, middle, rt, bendTo, rt)
            lineTo(right - rr, rt)
            arcTo(Rect(right - 2 * rr, rt, right, rt + 2 * rr), -90f, 90f, false)
            lineTo(right, rt + rh - rr)
            arcTo(Rect(right - 2 * rr, rt + rh - 2 * rr, right, rt + rh), 0f, 90f, false)
            lineTo(bendTo, rt + rh)
            cubicTo(middle, rt + rh, middle, lt + lh, bendFrom, lt + lh)
            lineTo(left + lr, lt + lh)
            arcTo(Rect(left, lt + lh - 2 * lr, left + 2 * lr, lt + lh), 90f, 90f, false)
            lineTo(left, lt + lr)
            arcTo(Rect(left, lt, left + 2 * lr, lt + 2 * lr), 180f, 90f, false)
            close()
        }
    }

    private const val CORNER = 20f
}

/** When the band the card is about uncovers, and when the second sentence follows it. */
private const val MAIN_MS = 3_000
private const val FOUND_MS = 3_400

/** What changed: the month before's listening flowing into this month's, the genre or show it is about last. */
@Composable
internal fun BoxScope.StoryChangedCard(story: MonthStory, change: StoryInsight.Changed, palette: StoryPalette, clock: StoryClock) {
    val locale = currentLocale()
    val fg = palette.onContainer
    StoryTop(stringResource(R.string.history_story_changed_eyebrow), change.headline(story.month), StoryInk(fg, StoryCard.CHANGED.nameColor(palette)), clock, FOUND_MS)
    val months = listOf(story.month.minusMonths(1), story.month).map { StoryText.monthTitle(it, locale) }
    Row(Modifier.zIndex(StoryLayers.FRONT).at(20f, 226f).width(360.dp).storyRise(clock, 700), horizontalArrangement = Arrangement.SpaceBetween) {
        months.forEach { Text(it, style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold), color = fg) }
    }
    val bands = remember(change) { StoryBands.of(change.groups) }
    val quiet = change.groups.filter { it != change.main }
    val colorOf = { group: ChangeGroup -> if (group == change.main) palette.onGreen else palette.bands[quiet.indexOf(group).coerceIn(0, palette.bands.lastIndex)] }
    bands.forEachIndexed { index, band ->
        val main = band.group == change.main
        val delay = if (main) MAIN_MS else 1_000 + index * 150
        val name = band.group.label()
        val label = stringResource(R.string.history_story_changed_label, name, StoryText.hoursShort(band.group.previousMs), StoryText.hoursShort(band.group.ms))
        val path = remember(band) { StoryBands.path(band) }
        Canvas(Modifier.zIndex(StoryLayers.BACK).at(0f, StoryBands.TOP).size(400.dp, StoryBands.HEIGHT.dp).storyWipe(clock, delay).clearAndSetSemantics { contentDescription = label }) {
            scale(density, density, Offset.Zero) { drawPath(path, colorOf(band.group)) }
        }
        val ink = if (main) palette.greenInk else Color.White
        BandLabel(name, band.group.previousMs, BandEnd(band.leftTop, band.leftHeight, right = false, named = main, ink, colorOf(band.group)), clock, delay + 400)
        BandLabel(name, band.group.ms, BandEnd(band.rightTop, band.rightHeight, right = true, named = main, ink, colorOf(band.group)), clock, delay + 1_100)
        BandCovers(band, change, clock, delay + 1_300)
    }
}

/** One end of a band: its place, and the colours its label takes inside it and beside it. */
private class BandEnd(val top: Float, val height: Float, val right: Boolean, val named: Boolean, private val ink: Color, private val outside: Color) {
    val inside = height >= ONE_LINE_FROM
    val twoLines = height >= TWO_LINES_FROM || !inside
    val color = if (inside) ink else outside
    val labelWidth = if (right) 132f else 106f
    val labelX = when {
        right -> 366f - labelWidth
        inside -> 34f
        else -> 20f
    }
    val labelTop = when {
        !inside -> top + height + 6f
        height >= 100f -> top + 12f
        twoLines -> top + (height - 52f) / 2f
        else -> top + (height - 20f) / 2f
    }

    private companion object {
        const val TWO_LINES_FROM = 62f
        const val ONE_LINE_FROM = 24f
    }
}

/**
 * A band's name and hours at one end: two lines inside a thick band, one line inside a thinner one. A band
 * too thin for either goes unlabelled, except the one the card is about, whose label sits right under it.
 */
@Composable
private fun BoxScope.BandLabel(name: String, ms: Long, end: BandEnd, clock: StoryClock, delay: Int) {
    if (!end.inside && !end.named) return
    val align = if (end.right) TextAlign.End else TextAlign.Start
    // The band the card is about always says its hours, on one line when it is thin.
    val title = if (end.named && !end.twoLines) "$name  ${StoryText.hoursShort(ms)}" else name
    Column(
        Modifier.zIndex(StoryLayers.FRONT).at(end.labelX, StoryBands.TOP + end.labelTop).width(end.labelWidth.dp).storyRise(clock, delay).clearAndSetSemantics { },
        horizontalAlignment = if (end.right) Alignment.End else Alignment.Start,
    ) {
        StoryFitText(title, StoryRoom(end.labelWidth, 21f, 15f, 11f), StoryType.of(15f, weight = GoogleSansWeight.bold).copy(textAlign = align), end.color)
        if (end.twoLines) Text(StoryText.hoursShort(ms), style = StoryType.headline().copy(textAlign = align).sized(28f), color = end.color, maxLines = 1)
    }
}

private const val COVERS_FROM = 196f
private const val ROW_FROM = 116f

/** The shows behind the change: stacked where the time went from, side by side where it went to. */
@Composable
private fun BoxScope.BandCovers(band: StoryBand, change: StoryInsight.Changed, clock: StoryClock, delay: Int) {
    val shows = band.group.shows.filter { it.imageUrl != null }
    if (shows.isEmpty()) return
    if (band.group == change.main && band.rightHeight >= ROW_FROM) {
        Row(Modifier.zIndex(StoryLayers.FRONT).at(246f, StoryBands.TOP + band.rightTop + band.rightHeight - 56f).size(120.dp, 44.dp).storyPop(clock, delay), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            shows.forEach { StoryArt(it, 44f, 11f) }
        }
    } else if (band.group != change.main && band.leftHeight >= COVERS_FROM) {
        Column(Modifier.zIndex(StoryLayers.FRONT).at(34f, StoryBands.TOP + band.leftTop + band.leftHeight - 132f).height(120.dp).storyPop(clock, delay), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            shows.forEach { StoryArt(it, 56f, 14f) }
        }
    }
}
