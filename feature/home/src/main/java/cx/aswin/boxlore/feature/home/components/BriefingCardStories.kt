package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingStoryBadge
import cx.aswin.boxlore.core.designsystem.briefing.BriefingStoryStatus
import cx.aswin.boxlore.core.designsystem.briefing.briefingClock
import cx.aswin.boxlore.core.designsystem.briefing.briefingFirstRow
import cx.aswin.boxlore.core.designsystem.briefing.briefingLengthText
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Chapter
import kotlin.math.abs
import kotlin.math.roundToInt

/** The Brief's stories on a line. Three show, following playback; the bar below opens the rest. */
@Composable
internal fun BriefingCardStories(
    chapters: List<Chapter>,
    progress: BriefingProgress,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onPlayStory: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(32.dp)).padding(top = 8.dp, bottom = 6.dp)) {
        StoryRows(chapters, progress, expanded, onPlayStory)
        StoriesBar(chapters.size, progress, expanded, onExpandedChange)
    }
}

@Composable
private fun StoryRows(chapters: List<Chapter>, progress: BriefingProgress, expanded: Boolean, onPlayStory: (Int) -> Unit) {
    val count = chapters.size
    val current by remember(progress) { derivedStateOf { progress.currentStory } }
    val first = if (expanded || !progress.started) 0 else briefingFirstRow(current, count, ROLLING_ROWS)
    val shown = if (expanded) count else minOf(ROLLING_ROWS, count)
    val top = animateFloatAsState(first.toFloat(), ExpressiveMotion.FormalSpring, label = "briefFirstRow")
    val rows = animateFloatAsState(shown.toFloat(), ExpressiveMotion.FormalSpring, label = "briefRows")
    val marker = animateFloatAsState(current.toFloat(), ExpressiveMotion.FormalSpring, label = "briefMarker")
    val markerAlpha = animateFloatAsState(if (progress.started) 1f else 0f, label = "briefMarkerAlpha")
    val reach = rememberReach(progress)
    val edges = remember { RowEdges() }
    val scheme = MaterialTheme.colorScheme
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(HOME_BRIEF_STORIES_TAG)
            .clipToBounds()
            .drawBehind {
                val scrolled = edges.at(top.value)
                drawMarker(edges, marker, scrolled, scheme.surface.copy(alpha = markerAlpha.value))
                drawLine(edges, 1f * count, scrolled, scheme.outline)
                if (reach.value > 0f) drawLine(edges, reach.value, scrolled, scheme.tertiary)
            },
        content = {
            chapters.forEachIndexed { index, chapter ->
                StoryRow(index, chapter, progress.statusOf(index, current), visible = index in first until first + shown) { onPlayStory(index) }
            }
        },
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(Constraints.fixedWidth(constraints.maxWidth)) }
        edges.set(placed.map { it.height })
        val scrolled = edges.at(top.value)
        layout(constraints.maxWidth, (edges.at(top.value + rows.value) - scrolled).roundToInt()) {
            placed.forEachIndexed { index, row -> row.place(0, (edges.at(index.toFloat()) - scrolled).roundToInt()) }
        }
    }
}

/** The filled length of the line. Ticks move it in place; a jump to another story glides. */
@Composable
private fun rememberReach(progress: BriefingProgress): Animatable<Float, AnimationVector1D> {
    val reach = remember { Animatable(progress.reach()) }
    LaunchedEffect(progress) {
        snapshotFlow { progress.reach() }.collect { target ->
            if (abs(target - reach.value) < GLIDE_FROM) reach.snapTo(target) else reach.animateTo(target, ExpressiveMotion.FormalSpring)
        }
    }
    return reach
}

/** Where each row starts, so the line and the marker can stand between rows of different heights. */
private class RowEdges {
    private var starts = IntArray(1)

    fun set(heights: List<Int>) {
        starts = IntArray(heights.size + 1)
        heights.forEachIndexed { index, height -> starts[index + 1] = starts[index] + height }
    }

    fun at(row: Float): Float {
        val clamped = row.coerceIn(0f, starts.lastIndex.toFloat())
        val before = clamped.toInt()
        val after = minOf(before + 1, starts.lastIndex)
        return starts[before] + (starts[after] - starts[before]) * (clamped - before)
    }

    /** The middle of the row [row] stands on, moving to the next one's middle as it grows. */
    fun middle(row: Float): Float = at(row.coerceAtMost(starts.lastIndex - 1f) + 0.5f).coerceAtMost((starts[starts.lastIndex] + starts[starts.lastIndex - 1]) / 2f)
}

private fun DrawScope.drawMarker(edges: RowEdges, marker: State<Float>, scrolled: Float, color: Color) {
    val side = ROW_SIDE.toPx()
    val top = edges.at(marker.value)
    drawRoundRect(color, Offset(side, top - scrolled), Size(size.width - side * 2, edges.at(marker.value + 1) - top), CornerRadius(ROW_CORNER.toPx()))
}

/** The line from the first story's shape down to [reach] stories, behind the shapes. */
private fun DrawScope.drawLine(edges: RowEdges, reach: Float, scrolled: Float, color: Color) {
    val start = LINE_START.toPx()
    val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start
    drawLine(color, Offset(x, edges.middle(0f) - scrolled), Offset(x, edges.middle(reach) - scrolled), LINE_WIDTH.toPx(), StrokeCap.Round)
}

@Composable
private fun StoryRow(index: Int, chapter: Chapter, status: BriefingStoryStatus, visible: Boolean, onPlay: () -> Unit) {
    val current = status == BriefingStoryStatus.Current
    val playLabel = stringResource(R.string.briefing_play_story)
    val playing = stringResource(R.string.briefing_story_playing)
    Row(
        Modifier
            .padding(horizontal = ROW_SIDE)
            // Rows past the three shown are drawn away from the card, so nothing can reach them either.
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
            .expressiveClickable(enabled = visible, shape = RoundedCornerShape(ROW_CORNER), onClick = onPlay)
            .semantics {
                role = Role.Button
                onClick(playLabel, null)
                if (current) stateDescription = playing
            }
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 5.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(BADGE_COLUMN), contentAlignment = Alignment.Center) { BriefingStoryBadge(index, status) }
        Text(
            chapter.title,
            Modifier.weight(1f).padding(start = 10.dp, end = 6.dp),
            color = MaterialTheme.colorScheme.onSurface,
            // With large text two lines hold too little of a title.
            maxLines = if (LocalDensity.current.fontScale > LARGE_TEXT) 3 else 2,
            overflow = TextOverflow.Ellipsis,
            style = briefingTextStyle(14, 18, if (current) GoogleSansWeight.semiBold else GoogleSansWeight.regular),
        )
        Text(
            briefingClock((chapter.startTime * 1000).toLong()),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = briefingTextStyle(13, 18, GoogleSansWeight.regular).copy(fontFeatureSettings = "tnum"),
        )
    }
}

/** Opens and closes the full list, with the Brief's length. With three stories or fewer it only counts them. */
@Composable
private fun StoriesBar(count: Int, progress: BriefingProgress, expanded: Boolean, onExpandedChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 26.dp, bottomEnd = 26.dp)
    val opens = count > ROLLING_ROWS
    val turn = animateFloatAsState(if (expanded) 180f else 0f, ExpressiveMotion.FormalSpring, label = "briefStoriesArrow")
    Row(
        Modifier
            .padding(start = 6.dp, end = 6.dp, top = 8.dp)
            .then(if (opens) Modifier.expressiveClickable(shape = shape) { onExpandedChange(!expanded) }.semantics { role = Role.Button } else Modifier)
            .fillMaxWidth()
            .background(scheme.surface, shape)
            .heightIn(min = 48.dp)
            .padding(start = 7.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (opens) {
            Box(Modifier.width(BADGE_COLUMN), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = turn.value }, tint = scheme.onSurface)
            }
        }
        val label = when {
            !opens -> pluralStringResource(R.plurals.briefing_story_count, count, count)
            expanded -> stringResource(R.string.briefing_show_fewer_stories)
            else -> stringResource(R.string.briefing_show_all_stories, count)
        }
        Crossfade(label, Modifier.weight(1f).padding(horizontal = 10.dp), label = "briefStoriesLabel") {
            Text(it, color = scheme.onSurface, style = briefingTextStyle(14, 18))
        }
        BriefLength(progress)
    }
}

@Composable
private fun BriefLength(progress: BriefingProgress) {
    val left by remember(progress) { derivedStateOf { progress.minutesLeft } }
    Text(
        briefingLengthText(progress.timeline.totalMs, left),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = briefingTextStyle(13, 18, GoogleSansWeight.regular),
    )
}

internal const val HOME_BRIEF_STORIES_TAG = "home_brief_stories"

private const val ROLLING_ROWS = 3
private const val LARGE_TEXT = 1.3f

/** Jumps of the line longer than this share of a story glide; smaller ones are playback ticking. */
private const val GLIDE_FROM = 0.25f
private val ROW_SIDE = 8.dp
private val ROW_CORNER = 24.dp
private val BADGE_COLUMN = 42.dp
private val LINE_START = 34.dp
private val LINE_WIDTH = 4.dp
