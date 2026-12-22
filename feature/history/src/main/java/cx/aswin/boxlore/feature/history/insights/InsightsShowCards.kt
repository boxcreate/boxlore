package cx.aswin.boxlore.feature.history.insights

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.FinishedShow
import cx.aswin.boxlore.feature.history.story.StoryArt
import cx.aswin.boxlore.feature.history.story.StoryInsight
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.StoryShow
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.story.headline
import cx.aswin.boxlore.feature.history.story.sized
import cx.aswin.boxlore.feature.history.timeline.TimelineEpisode
import cx.aswin.boxlore.feature.history.timeline.TimelineEpisodeActions
import cx.aswin.boxlore.feature.history.timeline.timeLeftText
import java.time.YearMonth

/** The shows played most, each bar as long as its time; a tap opens the show. */
@Composable
internal fun TopShowsCard(shows: List<StoryShow>, palette: StoryPalette, onOpen: (podcastId: String) -> Unit) {
    val most = shows.first().ms.coerceAtLeast(1L)
    ShowBarsCard(palette) {
        CardHeadline(topShowsHeadline(shows), palette.onContainer, palette.onGreen, Modifier.padding(horizontal = 4.dp))
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            shows.forEachIndexed { index, show ->
                val bar = Bar(show.name, show.imageUrl, if (index == 0) StoryText.roughly(show.ms) else StoryText.hoursShort(show.ms), show.ms.toFloat() / most)
                ShowBar(bar, index, palette) { onOpen(show.podcastId) }
            }
        }
    }
}

@Composable
internal fun ShowBarsCard(palette: StoryPalette, content: @Composable ColumnScope.() -> Unit) {
    ColorCard(palette.ink, padding = PaddingValues(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 28.dp), content = content)
}

/** A show's bar: its name above, its cover at the end, its amount inside or, where the bar is too short for it, beside it. */
internal class Bar(val name: String, val imageUrl: String?, val amount: String, val share: Float)

@Composable
internal fun ShowBar(bar: Bar, rank: Int, palette: StoryPalette, onOpen: (() -> Unit)? = null) {
    val first = rank == 0
    val height = if (first) 84f else 60f
    val shape = RoundedCornerShape(topStart = (height / 2).dp, bottomStart = (height / 2).dp, topEnd = (height * 0.26f).dp, bottomEnd = (height * 0.26f).dp)
    val (color, text) = when (rank) {
        0 -> palette.onGreen to palette.greenInk
        1 -> palette.primary to palette.onPrimary
        2 -> palette.bands[0] to Color.White
        3 -> palette.bands[1] to Color.White
        else -> palette.bands[2] to palette.onContainer
    }
    val share by animateFloatAsState(bar.share.coerceIn(0f, 1f), label = "showBar")
    Column(
        Modifier.fillMaxWidth().barAction("${bar.name}, ${bar.amount}", onOpen),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(bar.name, style = StoryType.of(15f, 20f, if (first) GoogleSansWeight.semiBold else GoogleSansWeight.medium), color = palette.onContainer, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        val cover = height - 12f
        val start = if (first) 26.dp else 20.dp
        val size = if (first) 34f else 21f
        val amountWidth = numberWidth(bar.amount, size)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inside = first || maxWidth * bar.share >= start + amountWidth + BAR_GAP + cover.dp + BAR_END
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.width((this@BoxWithConstraints.maxWidth * share).coerceAtLeast((height + if (first) 120f else 12f).dp)).heightIn(min = height.dp).clip(shape).background(color).padding(start = start, end = BAR_END),
                    horizontalArrangement = Arrangement.spacedBy(BAR_GAP, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (inside) Box(Modifier.weight(1f)) { BigNumber(bar.amount, size, 14f, text) }
                    StoryArt(StoryShow("", bar.name, bar.imageUrl, 0L), cover, cover * 0.2f, Modifier.padding(vertical = 6.dp))
                }
                if (!inside) BigNumber(bar.amount, size, 14f, palette.onContainer)
            }
        }
    }
}

/** The bar reads as [label], and opens the show when it can. */
private fun Modifier.barAction(label: String, onOpen: (() -> Unit)?): Modifier {
    if (onOpen == null) return clearAndSetSemantics { contentDescription = label }
    return expressiveClickable(shape = RoundedCornerShape(20.dp), feedback = ExpressivePressFeedback.Control, onClick = onOpen).clearAndSetSemantics {
        contentDescription = label
        role = Role.Button
        onClick {
            onOpen()
            true
        }
    }
}

private val BAR_GAP = 8.dp
private val BAR_END = 6.dp

/** The shows that keep you to the end, a dot per episode. */
@Composable
internal fun FinishersCard(finishes: StoryInsight.Finishes, month: YearMonth, palette: StoryPalette) {
    ColorCard(palette.green, padding = PaddingValues(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 28.dp)) {
        CardHeadline(finishes.headline(month).first(), palette.onGreen, palette.paleBar)
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) { finishes.finishers.forEach { Finisher(it, palette) } }
    }
}

@Composable
private fun Finisher(show: FinishedShow, palette: StoryPalette) {
    val episodes = show.episodes.size
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        StoryArt(show.show, 76f, 18f)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(show.show.name, style = StoryType.of(17f, 22f, GoogleSansWeight.semiBold), color = palette.onGreen, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (episodes <= MOST_PIPS) {
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(if (episodes < CLOSE_PIPS_FROM) 4.dp else 2.dp)) {
                    // The finished ones first: the row reads as an amount.
                    repeat(episodes) { index -> Box(Modifier.weight(1f).height(16.dp).clip(CircleShape).background(if (index < show.finished) palette.onGreen else palette.greenTrack)) }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(palette.greenTrack)) {
                    Box(Modifier.fillMaxWidth(show.finished.toFloat() / episodes).height(16.dp).clip(CircleShape).background(palette.onGreen))
                }
            }
            val done = if (show.finished == episodes) pluralStringResource(R.plurals.history_story_fin_all, episodes, episodes) else stringResource(R.string.history_story_fin_some, show.finished, episodes)
            Text(done, style = StoryType.of(15f, 19f), color = palette.onGreenQuiet)
        }
    }
}

/** More episodes than this are one bar: their dots would be too thin to see. */
private const val MOST_PIPS = 24
private const val CLOSE_PIPS_FROM = 10

/** The last episodes left partway, ready to go on, and the way to all of them. */
@Composable
internal fun LeftHangingCard(left: LeftHanging, actions: TimelineEpisodeActions, onSeeAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        SectionHeadline(leftHangingHeadline(left.latest.size))
        Column(verticalArrangement = Arrangement.spacedBy(JoinGap)) {
            val more = left.count > left.latest.size
            left.latest.forEachIndexed { index, episode -> LeftEpisode(episode, joinedShape(index == 0, index == left.latest.lastIndex && !more), actions) }
            if (more) {
                val shape = joinedShape(first = false, last = true)
                val label = pluralStringResource(R.plurals.history_ins_in_progress, left.count, left.count)
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(colors.surfaceContainerHighest).expressiveClickable(shape = shape, onClick = onSeeAll).semantics { role = Role.Button }.padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = StoryType.of(16f, 20f, GoogleSansWeight.semiBold), color = colors.onSurface, textAlign = TextAlign.Center) }
            }
        }
    }
}

/** A headline on the page itself, over what belongs to it. */
@Composable
internal fun SectionHeadline(text: String, modifier: Modifier = Modifier) {
    Text(text, style = StoryType.headline().sized(32f), color = MaterialTheme.colorScheme.onSurface, modifier = modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 14.dp).semantics { heading() })
}

/** A row of connected rows: large corners at the ends, small ones where they touch. */
internal fun joinedShape(first: Boolean, last: Boolean, large: Float = 32f): RoundedCornerShape {
    val top = if (first) large else JOINED
    val bottom = if (last) large else JOINED
    return RoundedCornerShape(topStart = top.dp, topEnd = top.dp, bottomEnd = bottom.dp, bottomStart = bottom.dp)
}

private const val JOINED = 10f

@Composable
private fun LeftEpisode(episode: TimelineEpisode, shape: RoundedCornerShape, actions: TimelineEpisodeActions) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainer).expressiveClickable(shape = shape) { actions.onOpen(episode) }.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 14.dp).testTag(LEFT_EPISODE_TAG),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OptimizedImage(url = episode.item.episodeImageUrl, fallbackUrls = listOf(episode.item.podcastImageUrl), proxyWidth = 256, contentDescription = null, modifier = Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(episode.item.episodeTitle, style = StoryType.of(17f, 21f, GoogleSansWeight.semiBold), color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            WavyProgress(episode.progress, colors.primary, colors.outlineVariant)
            if (episode.item.durationMs > 0L) Text(timeLeftText(episode.remainingMs), style = StoryType.of(14f, 18f), color = colors.onSurfaceVariant)
        }
        PlayButton(stringResource(R.string.history_resume, episode.item.episodeTitle)) { actions.onPlay(episode) }
    }
}

const val LEFT_EPISODE_TAG = "history_left_episode"

/** The page's round play button, 52dp across. */
@Composable
internal fun PlayButton(label: String, modifier: Modifier = Modifier, onPlay: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(52.dp).expressiveClickable(shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onPlay).background(colors.primary, CircleShape).semantics {
            contentDescription = label
            role = Role.Button
        },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(28.dp)) }
}
