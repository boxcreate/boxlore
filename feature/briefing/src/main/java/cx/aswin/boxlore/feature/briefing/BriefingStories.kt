package cx.aswin.boxlore.feature.briefing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPlayPauseIcon
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingStoryBadge
import cx.aswin.boxlore.core.designsystem.briefing.BriefingStoryStatus
import cx.aswin.boxlore.core.designsystem.briefing.briefingClock
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.Episode

/** The edition's stories and their text. */
internal class BriefingStoryTexts(val briefing: Briefing, val chapters: List<Chapter>, val paragraphs: List<String>)

/** What a story's taps do. */
internal class BriefingStoryActions(
    val onToggle: (Int) -> Unit,
    /** Play the story from its start or, while it plays, pause it. */
    val onPlay: (Int) -> Unit,
    val onEpisode: (Int, Episode) -> Unit,
)

/**
 * Every story on one line, which fills as the Brief plays. A tap opens a story's text, related
 * episodes and Play story, and closes the one that was open.
 */
@Composable
internal fun BriefingStoryLine(texts: BriefingStoryTexts, progress: BriefingProgress, playing: Boolean, stories: BriefingStoriesState, actions: BriefingStoryActions, modifier: Modifier = Modifier) {
    val current by remember(progress) { derivedStateOf { progress.currentStory } }
    val openness = texts.chapters.indices.map { story -> animateFloatAsState(if (stories.open == story) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefStoryOpen") }
    val tops = remember { StoryTops() }
    val scheme = MaterialTheme.colorScheme
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .testTag(BRIEFING_STORY_LINE_TAG)
            .onPlaced { stories.line.line = it }
            .drawBehind {
                openness.forEachIndexed { story, open -> drawTile(tops, story, open, scheme.surfaceContainer) }
                for (story in 0 until texts.chapters.lastIndex) {
                    drawLine(tops, story, 1f, scheme.outline)
                    val heard = progress.heardOf(story)
                    if (heard > 0f) drawLine(tops, story, heard, scheme.tertiary)
                }
            },
        content = {
            texts.chapters.forEachIndexed { story, chapter ->
                StoryHeader(texts, story, progress.statusOf(story, current), open = stories.open == story) { actions.onToggle(story) }
                StoryBody(open = stories.open == story) {
                    StoryText(texts, story, chapter, playing = playing && progress.started && current == story, actions)
                }
            }
        },
    ) { measurables, constraints ->
        val gap = STORY_GAP.roundToPx()
        val width = Constraints.fixedWidth(constraints.maxWidth)
        val placed = measurables.map { it.measure(width) }
        val edges = IntArray(placed.size / 2 + 1)
        val headers = IntArray(placed.size / 2)
        for (story in headers.indices) {
            headers[story] = placed[story * 2].height
            edges[story + 1] = edges[story] + headers[story] + placed[story * 2 + 1].height + gap
        }
        tops.edges = edges
        tops.gap = gap
        stories.line.headerHeights = headers
        stories.line.tops = edges
        stories.line.gap = gap
        layout(constraints.maxWidth, (edges.last() - gap).coerceAtLeast(0)) {
            for (story in headers.indices) {
                placed[story * 2].place(0, edges[story])
                placed[story * 2 + 1].place(0, edges[story] + headers[story])
            }
        }
    }
}

/** Where each story starts, for the tiles and the line drawn behind them. */
private class StoryTops {
    var edges = IntArray(1)
    var gap = 0
}

private fun DrawScope.drawTile(tops: StoryTops, story: Int, open: State<Float>, color: Color) {
    if (open.value <= 0.01f || story >= tops.edges.lastIndex) return
    val top = tops.edges[story].toFloat()
    drawRoundRect(color.copy(alpha = open.value.coerceAtMost(1f)), Offset(0f, top), Size(size.width, tops.edges[story + 1] - tops.gap - top), CornerRadius(STORY_CORNER.toPx()))
}

/** The line from [story]'s shape towards the next one's, [share] of the way. */
private fun DrawScope.drawLine(tops: StoryTops, story: Int, share: Float, color: Color) {
    if (story + 1 >= tops.edges.lastIndex) return
    val start = LINE_START.toPx()
    val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start
    val from = tops.edges[story] + BADGE_MIDDLE.toPx()
    val to = tops.edges[story + 1] + BADGE_MIDDLE.toPx()
    drawLine(color, Offset(x, from), Offset(x, from + (to - from) * share), LINE_WIDTH.toPx(), StrokeCap.Round)
}

@Composable
private fun StoryHeader(texts: BriefingStoryTexts, story: Int, status: BriefingStoryStatus, open: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val chapter = texts.chapters[story]
    val clock = briefingClock((chapter.startTime * 1000).toLong())
    val position = stringResource(R.string.briefing_story_position, story + 1, texts.chapters.size)
    val playing = stringResource(R.string.briefing_story_playing)
    Row(
        Modifier
            .testTag(BRIEFING_STORY_TAG)
            .expressiveClickable(shape = RoundedCornerShape(STORY_CORNER), onClick = onToggle)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = if (status == BriefingStoryStatus.Current) "$position, $playing" else position
                if (open) {
                    collapse {
                        onToggle()
                        true
                    }
                } else {
                    expand {
                        onToggle()
                        true
                    }
                }
            }
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 13.dp, top = 16.dp, end = 22.dp, bottom = 14.dp),
    ) {
        Box(Modifier.width(42.dp), contentAlignment = Alignment.TopCenter) { BriefingStoryBadge(story, status) }
        Text(chapter.title, Modifier.weight(1f).padding(start = 12.dp, top = 5.dp, end = 10.dp), color = scheme.onSurface, style = briefingTextStyle(17, 23))
        Text(clock, Modifier.padding(top = 7.dp), color = scheme.onSurfaceVariant, style = briefingTextStyle(13, 18, GoogleSansWeight.regular).copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun StoryBody(open: Boolean, content: @Composable () -> Unit) {
    // In a box, so a closed story still takes its place in the line's layout.
    Box {
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(BodySpring, Alignment.Top) + fadeIn(tween(BODY_FADE_MS, delayMillis = 60)),
            exit = shrinkVertically(BodySpring, Alignment.Top) + fadeOut(tween(BODY_FADE_MS / 2)),
            label = "briefStoryBody",
        ) { content() }
    }
}

@Composable
private fun StoryText(texts: BriefingStoryTexts, story: Int, chapter: Chapter, playing: Boolean, actions: BriefingStoryActions) {
    val paragraph = texts.paragraphs.getOrNull(story)?.trim().orEmpty()
    Column(Modifier.padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (paragraph.isNotEmpty()) {
            Text(paragraph, Modifier.padding(start = TEXT_START, end = TEXT_END), color = MaterialTheme.colorScheme.onSurface, style = briefingTextStyle(16, 24, GoogleSansWeight.regular))
        }
        RelatedEpisodes(chapter.relatedEpisodes.orEmpty(), PaddingValues(end = TEXT_END), Modifier.padding(start = TEXT_START)) { actions.onEpisode(story, it) }
        StoryPlayButton(chapter.title, playing, Modifier.padding(start = TEXT_START)) { actions.onPlay(story) }
    }
}

/** Plays this story from its start, or pauses it: round at rest, squarer and in the accent colour while it plays, with the Brief's bending sign. */
@Composable
private fun StoryPlayButton(title: String, playing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(if (playing) R.string.briefing_pause_story_named else R.string.briefing_play_story_named, title)
    val bend = animateFloatAsState(if (playing) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefStorySign")
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (playing) scheme.tertiary else scheme.primary, label = "briefStoryButton")
    val ink by animateColorAsState(if (playing) scheme.onTertiary else scheme.onPrimary, label = "briefStoryInk")
    Button(
        onClick = onClick,
        shape = RoundedCornerShape((24 - 10 * bend.value).coerceAtLeast(0f).dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = ink),
        contentPadding = PaddingValues(start = 14.dp, end = 20.dp),
        modifier = modifier.heightIn(min = 48.dp).testTag(STORY_PLAY_BUTTON_TAG).semantics { contentDescription = label },
    ) {
        BriefingPlayPauseIcon({ bend.value }, size = 20.dp)
        AnimatedContent(stringResource(if (playing) R.string.briefing_pause_story else R.string.briefing_play_story), Modifier.padding(start = 8.dp), label = "briefStoryWord") {
            Text(it, style = briefingTextStyle(15, 20))
        }
    }
}

/** The story line's, a story's title row's and its play button's test tags. */
internal const val BRIEFING_STORY_LINE_TAG = "briefing_story_line"
internal const val BRIEFING_STORY_TAG = "briefing_story"
internal const val STORY_PLAY_BUTTON_TAG = "briefing_story_play"

private val BodySpring = spring<IntSize>(0.9f, 400f)
private const val BODY_FADE_MS = 180
private val STORY_GAP = 4.dp
private val STORY_CORNER = 32.dp
private val LINE_START = 34.dp
private val LINE_WIDTH = 4.dp

/** A shape's middle, from its story's top. */
private val BADGE_MIDDLE = 32.dp

/** The text's edges in an open story, under its title. */
private val TEXT_START = 67.dp
private val TEXT_END = 22.dp
