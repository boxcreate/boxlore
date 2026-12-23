package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.timeline.clockTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale

/** A spot on the 400 × 890 story frame, in frame dp. */
internal fun Modifier.at(x: Float, y: Float): Modifier = offset(x.dp, y.dp)

/** Back layer (charts, covers), Echo, then front (text, bubbles), then the tap areas and buttons. */
internal object StoryLayers {
    const val BACK = 1f
    const val ECHO = 3f
    const val FRONT = 4f
    const val TAPS = 5f
    const val BUTTONS = 6f
    const val CHROME = 7f
}

/** A text's room on the frame, and the sizes it may take there. */
internal data class StoryRoom(val width: Float, val height: Float, val largest: Float, val smallest: Float)

/**
 * The largest size at which [texts], one under the other, fit [room] without breaking a word: show and
 * episode names have any length, and so do the other languages' sentences.
 */
@Composable
internal fun rememberStoryFit(texts: List<AnnotatedString>, room: StoryRoom, style: TextStyle): Float {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    return remember(texts, room, style, density) { storyFit(texts, room, style, measurer, density) }
}

private fun storyFit(texts: List<AnnotatedString>, room: StoryRoom, style: TextStyle, measurer: TextMeasurer, density: Density): Float = with(density) {
    val width = room.width.dp.roundToPx()
    generateSequence(room.largest) { it - 1f }.takeWhile { it > room.smallest }.firstOrNull { size ->
        val layouts = texts.map { measurer.measure(it, style.sized(size), constraints = Constraints(maxWidth = width)) }
        layouts.sumOf { it.size.height } <= room.height.dp.roundToPx() && layouts.all { it.multiParagraph.intrinsics.minIntrinsicWidth <= width }
    } ?: room.smallest
}

/** How many lines each sentence takes at [size], cut down to what [room] holds when they need more. */
@Composable
private fun rememberLines(texts: List<AnnotatedString>, room: StoryRoom, style: TextStyle, size: Float): List<Int> {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    return remember(texts, room, style, size, density) {
        val width = with(density) { room.width.dp.roundToPx() }
        val needed = texts.map { measurer.measure(it, style.sized(size), constraints = Constraints(maxWidth = width), density = density).lineCount }
        StoryLines.share(needed, budget = (room.height / (size * STORY_LINE) + LINE_ROUNDING).toInt())
    }
}

/** Lines fit when their height, rounded to whole pixels, does. */
private const val LINE_ROUNDING = 0.05f

internal object StoryLines {
    /** Shares [budget] lines between sentences that need [needed]: the shortest share grows first, and each gets at least one. */
    fun share(needed: List<Int>, budget: Int): List<Int> {
        val lines = MutableList(needed.size) { 1 }
        repeat(budget - needed.size) {
            val next = lines.indices.filter { lines[it] < needed[it] }.minByOrNull { lines[it] } ?: return lines
            lines[next]++
        }
        return lines
    }
}

/** This style at [size], its lines keeping their share of it. */
internal fun TextStyle.sized(size: Float): TextStyle = copy(fontSize = size.sp, lineHeight = (size * STORY_LINE).sp)

private const val STORY_LINE = 1.14f

/** One text at the largest size that fits [room]; past its smallest it ends in an ellipsis. */
@Composable
internal fun StoryFitText(text: String, room: StoryRoom, style: TextStyle, color: Color, modifier: Modifier = Modifier) =
    StoryFitText(AnnotatedString(text), room, style, color, modifier)

@Composable
internal fun StoryFitText(text: AnnotatedString, room: StoryRoom, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val even = style.copy(lineBreak = LineBreak.Heading)
    val size = rememberStoryFit(listOf(text), room, even)
    val lines = (room.height / (size * STORY_LINE)).toInt().coerceAtLeast(1)
    Text(text, style = even.sized(size), color = color, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier.width(room.width.dp))
}

/** Where every card's eyebrow and headline sit. */
private val HEADLINE_ROOM = StoryRoom(width = 360f, height = 86f, largest = 36f, smallest = 18f)

/** A headline's colours: its text, and the show names in it. */
internal data class StoryInk(val text: Color, val names: Color = text)

/** The eyebrow and the headline at the top of a card; a second sentence rises in at [secondDelay], the card's reveal. */
@Composable
internal fun BoxScope.StoryTop(eyebrow: String, sentences: List<AnnotatedString>, ink: StoryInk, clock: StoryClock, secondDelay: Int, room: StoryRoom = HEADLINE_ROOM) {
    Text(eyebrow, style = StoryType.of(16f, 22f, GoogleSansWeight.semiBold), color = ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.zIndex(StoryLayers.FRONT).at(20f, 92f).width(330.dp).storyRise(clock))
    val style = StoryType.headline()
    val size = rememberStoryFit(sentences, room, style)
    val lines = rememberLines(sentences, room, style, size)
    Column(Modifier.zIndex(StoryLayers.FRONT).at(20f, 122f).width(room.width.dp).semantics(mergeDescendants = true) { heading() }) {
        sentences.forEachIndexed { index, sentence ->
            Text(
                StoryNames.colored(sentence, ink.names),
                style = style.sized(size),
                color = ink.text,
                maxLines = lines[index],
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.storyRise(clock, if (index == 0) StoryMotion.HEADLINE_MS else secondDelay),
            )
        }
    }
}

/** One teaser shape of the opening card: [x], [y] on the frame, sliding in [from] dp to the side. */
private class TeaserSpot(val x: Float, val y: Float, val width: Float, val shape: Shape, val from: Float)

private const val TEASER_HEIGHT = 116f
private const val TEASER_STEP = 128f

private val TeaserSpots = listOf(
    TeaserSpot(20f, 206f, 354f, RoundedCornerShape(36.dp), -90f),
    TeaserSpot(58f, 206f + TEASER_STEP, 322f, RoundedCornerShape(58.dp), 90f),
    TeaserSpot(20f, 206f + 2 * TEASER_STEP, 310f, RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp, bottomEnd = 36.dp, bottomStart = 10.dp), -90f),
)

/** The opening: up to three teasers, the strongest pattern first, then the month's totals in one line. */
@Composable
internal fun BoxScope.StoryOpeningCard(story: MonthStory, palette: StoryPalette, clock: StoryClock) {
    val fg = palette.onContainer
    val month = StoryText.monthName(story.month, currentLocale())
    StoryTop(stringResource(R.string.history_story_open_eyebrow, month), listOf(AnnotatedString(stringResource(R.string.history_story_open_title))), StoryInk(fg), clock, 0, StoryRoom(360f, 60f, 46f, 26f))
    val teased = (listOf(story.lead) + story.insights.sortedByDescending { it.strength }).distinct().take(TeaserSpots.size)
    val colors = listOf(palette.primary to palette.onPrimary, palette.onGreen to palette.greenInk, palette.onContainer to palette.deep)
    teased.forEachIndexed { index, insight ->
        val spot = TeaserSpots[index]
        Box(
            Modifier.zIndex(StoryLayers.BACK).at(spot.x, spot.y).size(spot.width.dp, TEASER_HEIGHT.dp)
                .storySlide(clock, 900 + index * 900, spot.from).clip(spot.shape).background(colors[index].first),
            contentAlignment = Alignment.CenterStart,
        ) {
            val inset = if (index == 1) 38f else 28f
            StoryFitText(insight.teaser(story.month) { clockTime(it) }, StoryRoom(spot.width - 2 * inset, TEASER_HEIGHT - 20f, 29f, 16f), StoryType.headline(), colors[index].second, Modifier.offset(x = inset.dp))
        }
    }
    val episodes = pluralStringResource(R.plurals.history_story_episodes, story.episodes, story.episodes)
    val shows = pluralStringResource(R.plurals.history_story_shows, story.shows, story.shows)
    val totals = if (story.timed) stringResource(R.string.history_story_open_totals, episodes, shows, StoryText.roughly(story.totalMs)) else stringResource(R.string.history_story_open_counts, episodes, shows)
    Column(Modifier.zIndex(StoryLayers.FRONT).at(20f, 206f + teased.size * TEASER_STEP + 14f).width(360.dp).storyRise(clock, 1_100 + teased.size * 900)) {
        Text(totals, style = StoryType.of(17f, 24f).copy(lineBreak = LineBreak.Heading), color = fg)
        Text(stringResource(R.string.history_story_open_totals_done), style = StoryType.of(17f, 24f, GoogleSansWeight.bold), color = fg)
    }
}

/** The words of Echo's bubble, beside Echo at the foot of the card: they pop in once the card has made its point. */
@Composable
internal fun BoxScope.StoryEchoLine(line: AnnotatedString, echo: StoryEchoBounds, onRight: Boolean, colors: StoryBubbleColors, delay: Int, clock: StoryClock) {
    val room = if (onRight) echo.left - ECHO_GAP - FRAME_EDGE else FRAME_WIDTH - FRAME_EDGE - echo.right - ECHO_GAP
    Box(
        Modifier.zIndex(StoryLayers.FRONT).at(if (onRight) FRAME_EDGE else echo.right + ECHO_GAP, StoryEchoStage.FOOT_TOP).size(room.dp, StoryEchoStage.FOOT_HEIGHT.dp).padding(bottom = 16.dp),
        contentAlignment = if (onRight) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        StoryBubble(
            text = line,
            colors = colors,
            shape = if (onRight) StoryBubbles.TailBottomEnd else StoryBubbles.TailBottomStart,
            modifier = Modifier.storyPop(clock, maxOf(delay, StoryMotion.ECHO_LINE_MS)),
        )
    }
}

private const val FRAME_WIDTH = 400f
private const val FRAME_EDGE = 16f
private const val ECHO_GAP = 10f
