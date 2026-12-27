package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.SkeletonBlock
import cx.aswin.boxlore.core.designsystem.theme.SkeletonTextLines
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.home.R

/** Why an episode leads a picked show's list: it is the show's latest, or the one to play next in a show heard in order. */
internal enum class PickedEpisodeTag { LATEST, NEXT }

/** One row of a picked show's list. */
internal data class PickedEpisodeUi(val episode: Episode, val state: DenseEpisodeRowState, val tag: PickedEpisodeTag?)

/**
 * A picked show's episodes as joined blocks between its name and See all: one column, or two in a wide
 * pane. Rows side by side are equally tall, and one left alone on the last line takes all of it.
 */
@Composable
internal fun PickedEpisodeRows(episodes: List<PickedEpisodeUi>, wide: Boolean, onOpen: (Episode) -> Unit, onPlay: (Episode) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("home_filtered_episodes")) {
        val full = maxWidth
        val columns = if (wide && full > TwoColumnsOver) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap)) {
            episodes.chunked(columns).forEach { line ->
                val width = (full - HomeMixLayout.BlockGap * (line.size - 1)) / line.size
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap)) {
                    line.forEach { row ->
                        PickedEpisodeRow(row, width, onOpen = { onOpen(row.episode) }, onPlay = { onPlay(row.episode) }, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

/** The title and what is known about the episode, with Play at the end; the rest of the row opens it. */
@Composable
private fun PickedEpisodeRow(row: PickedEpisodeUi, width: Dp, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier) {
    val shape = joinedShape()
    val playing = row.state.isCurrentPlaying
    Surface(
        shape = shape,
        color = if (playing) MaterialTheme.colorScheme.primaryContainer else homeMixRestingCardColor(),
        modifier = modifier
            .expressiveClickable(shape = shape, onClick = onOpen)
            .testTag("home_filtered_episode_${row.episode.id}"),
    ) {
        Row(
            modifier = Modifier.heightIn(min = pickedRowMinHeight()).padding(start = RowStart, end = RowEnd, top = RowVertical, bottom = RowVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RowLineGap)) {
                Text(
                    text = row.episode.title,
                    style = rowTitleStyle(),
                    maxLines = if (LocalDensity.current.fontScale > LargeTextOver) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_filtered_title_${row.episode.id}"),
                )
                PickedEpisodeMeta(row, room = width - RowStart - RowEnd - RowGap - PlayTarget)
            }
            JoinedPlayDisc(playing, onPlay, Modifier.testTag("home_mix_play_${row.episode.id}"))
        }
    }
}

/**
 * The tag, when it came out, and its length, time left or Played. What doesn't fit gives way in order:
 * the progress bar moves under the words, the date goes, and the tag takes a line of its own.
 */
@Composable
private fun PickedEpisodeMeta(row: PickedEpisodeUi, room: Dp) {
    val state = row.state
    val started = state.isInProgress && state.progress > 0f
    val date = formatRelativeDate(row.episode.publishedDate)
    val detail = if (state.isCompleted) stringResource(R.string.home_mix_played) else denseDurationText(row.episode.duration, state.progress, started).orEmpty()
    val options = listOf(listOf(date, detail), listOf(detail.ifEmpty { date })).map { words -> words.filter(String::isNotEmpty).joinToString(" · ") }.distinct()
    val tag = row.tag?.let { stringResource(if (it == PickedEpisodeTag.LATEST) R.string.home_shows_latest_tag else R.string.home_shows_next_tag) }
    val fit = rememberMetaFit(options, tag, started, room)
    Column(verticalArrangement = Arrangement.spacedBy(RowLineGap)) {
        if (tag != null && fit.tagAbove) PickedEpisodeTagLabel(tag, row.tag, state.isCurrentPlaying)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MetaGap)) {
            if (tag != null && !fit.tagAbove) PickedEpisodeTagLabel(tag, row.tag, state.isCurrentPlaying)
            Text(
                text = fit.words,
                style = rowMetaStyle(),
                color = if (state.isCurrentPlaying) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Not weighted: the words take the room [rememberMetaFit] gave them and the bar takes the rest.
                modifier = Modifier.testTag("home_filtered_meta_${row.episode.id}"),
            )
            if (started && fit.barInline) DenseProgressBar(state.progress, Modifier.weight(1f).widthIn(min = MinBar).testTag("home_filtered_progress_${row.episode.id}"), MaterialTheme.colorScheme.outlineVariant)
        }
        if (started && !fit.barInline) DenseProgressBar(state.progress, Modifier.padding(top = 2.dp).fillMaxWidth().testTag("home_filtered_progress_${row.episode.id}"), MaterialTheme.colorScheme.outlineVariant)
    }
}

private data class MetaFit(val words: String, val barInline: Boolean, val tagAbove: Boolean)

/** Which of [options] (fullest first) fits [room] beside the tag, and where the tag and the bar go. */
@Composable
private fun rememberMetaFit(options: List<String>, tag: String?, started: Boolean, room: Dp): MetaFit {
    val measurer = rememberTextMeasurer()
    val style = rowMetaStyle()
    val tagStyle = rowTagStyle()
    val density = LocalDensity.current
    return remember(options, tag, started, room, style, tagStyle, density) {
        with(density) {
            fun width(text: String, textStyle: TextStyle) = measurer.measure(text, textStyle, maxLines = 1, softWrap = false).size.width.toDp() + 1.dp
            val tagRoom = tag?.let { width(it, tagStyle) + TagPadding * 2 + MetaGap } ?: 0.dp
            val tagAbove = tag != null && tagRoom + width(options.last(), style) > room
            val wordsRoom = if (tagAbove) room else room - tagRoom
            val barInline = started && width(options.first(), style) + MetaGap + MinBar <= wordsRoom
            MetaFit(firstFittingLabel(options, style, measurer, wordsRoom.roundToPx()), barInline, tagAbove)
        }
    }
}

@Composable
private fun PickedEpisodeTagLabel(text: String, tag: PickedEpisodeTag, playing: Boolean) {
    val scheme = MaterialTheme.colorScheme
    // The row itself is primaryContainer while it plays, so Latest steps up to stay a tag.
    val (container, content) = when {
        tag == PickedEpisodeTag.NEXT -> scheme.surfaceContainerHighest to scheme.onSurface
        playing -> scheme.primary to scheme.onPrimary
        else -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
    Text(
        text = text,
        style = rowTagStyle(),
        color = content,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.background(container, RoundedCornerShape(9.dp)).padding(horizontal = TagPadding).testTag("home_filtered_tag_${tag.name.lowercase()}"),
    )
}

/** The last block of a picked show's list; opens the show's page. */
@Composable
internal fun SeeAllEpisodesRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = joinedShape(bottomStart = true, bottomEnd = true)
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = HomeMixLayout.SeeAllHeight)
            .expressiveClickable(feedback = ExpressivePressFeedback.Control, shape = shape, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .background(homeMixRestingCardColor())
            .testTag("home_filtered_see_all")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        Text(
            text = stringResource(R.string.home_shows_see_all_episodes),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = GoogleSansWeight.semiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
            color = color,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
    }
}

/** A picked show with no rows: why, and Try again after a failed load. */
@Composable
internal fun PickedShowMessage(failed: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(joinedShape()).background(homeMixRestingCardColor()).testTag("home_filtered_message").padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(if (failed) R.string.home_shows_load_failed else R.string.home_shows_no_episodes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (failed) {
            TextButton(onClick = onRetry, modifier = Modifier.testTag("home_filtered_retry")) { Text(stringResource(R.string.home_shows_try_again)) }
        }
    }
}

/**
 * The picked show's rows while they load, then See all's block: as tall as the loaded rows, so the
 * module keeps its height when the episodes arrive.
 */
@Composable
internal fun PickedEpisodeRowsSkeleton(rows: Int, wide: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("home_selected_show_loading")) {
        val columns = if (wide && maxWidth > TwoColumnsOver) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap)) {
            (0 until rows).chunked(columns).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap)) { line.forEach { _ -> PickedEpisodeSkeleton(Modifier.weight(1f)) } }
            }
            Box(Modifier.fillMaxWidth().height(HomeMixLayout.SeeAllHeight).clip(joinedShape(bottomStart = true, bottomEnd = true)).background(homeMixRestingCardColor()))
        }
    }
}

@Composable
private fun PickedEpisodeSkeleton(modifier: Modifier) {
    Row(
        modifier = modifier.clip(joinedShape()).background(homeMixRestingCardColor()).height(pickedRowMinHeight())
            .padding(start = RowStart, end = RowEnd + (PlayTarget - 40.dp) / 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RowGap),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RowLineGap)) {
            SkeletonTextLines(rowTitleStyle(), lines = 2, widths = listOf(0.92f, 0.55f))
            SkeletonTextLines(rowMetaStyle(), lines = 1, widths = listOf(0.4f))
        }
        SkeletonBlock(Modifier.size(40.dp), shape = CircleShape)
    }
}

/** Two title lines and the line under them, measured, so a row with a one-line title is as tall as its neighbours. */
@Composable
private fun pickedRowMinHeight(): Dp {
    val measurer = rememberTextMeasurer()
    val words = measurer.measure("A\nA", rowTitleStyle()).size.height + measurer.measure("A", rowMetaStyle()).size.height
    return with(LocalDensity.current) { words.toDp() } + RowLineGap + RowVertical * 2
}

@Composable
private fun rowTitleStyle(): TextStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = GoogleSansWeight.semiBold, fontSize = 15.sp, lineHeight = RowTitleLine, letterSpacing = 0.sp)

@Composable
private fun rowMetaStyle(): TextStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = RowMetaLine)

@Composable
private fun rowTagStyle(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = GoogleSansWeight.bold, fontSize = 11.sp, lineHeight = RowMetaLine, letterSpacing = 0.sp)

private const val LargeTextOver = 1.15f
private val TwoColumnsOver = 720.dp
private val RowTitleLine = 20.sp
private val RowMetaLine = 17.sp
private val RowStart = 16.dp
private val RowEnd = 6.dp
private val RowGap = 6.dp
private val RowVertical = 10.dp
private val RowLineGap = 3.dp
private val PlayTarget = 48.dp
private val MetaGap = 7.dp
private val MinBar = 24.dp
private val TagPadding = 7.dp
