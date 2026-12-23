package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.artworkSources
import cx.aswin.boxlore.feature.explore.loreControlClickable
import cx.aswin.boxlore.feature.explore.loreDurationMinutes

/** What the player is doing with one Lore episode. */
@Immutable
internal data class LoreEpisodeState(val isCurrent: Boolean = false, val isPlaying: Boolean = false, val isLoading: Boolean = false, val isQueued: Boolean = false)

/** The buttons under a question: play it, queue it, or go to the next one. */
@Composable
internal fun LoreActions(
    look: LoreCardLook,
    type: LoreType,
    height: Float,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = look.scene.palette
    val button = if (height < TALL_ROW) COMPACT_BUTTON else BUTTON
    Row(modifier.height(height.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LorePlayButton(palette, look.state, button.dp, onPlay)
        LoreQueueButton(palette, look.state, button.dp, onQueue)
        LoreNextButton(look.next, look.scene.look, type, height, onNext)
    }
}

@Composable
private fun RowScope.LorePlayButton(palette: LorePalette, episode: LoreEpisodeState, height: Dp, onClick: () -> Unit) {
    val description = stringResource(
        when {
            episode.isLoading -> R.string.lore_loading_episode
            episode.isPlaying -> R.string.lore_pause_episode
            episode.isCurrent -> R.string.lore_resume_episode
            else -> R.string.lore_play_episode
        },
    )
    val label = when {
        episode.isPlaying -> R.string.lore_button_pause
        episode.isCurrent -> R.string.lore_button_resume
        else -> R.string.lore_button_play
    }
    Row(
        Modifier.weight(1f).height(height)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .loreControlClickable(enabled = !episode.isLoading, shape = CircleShape, onClick = onClick)
            .background(palette.ink)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (episode.isLoading) {
            BoxLoreLoader.CircularWavy(size = 28.dp, color = palette.ground, trackColor = palette.ground.copy(alpha = 0.25f))
        } else {
            Icon(if (episode.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.ground, modifier = Modifier.size(28.dp))
            LoreButtonLabel(stringResource(label), palette.ground, Modifier.weight(1f, fill = false).clearAndSetSemantics {})
        }
    }
}

/** A button's words, as large as fits on one line. */
@Composable
internal fun LoreButtonLabel(text: String, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1, size: Int = LABEL_SIZE) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontFamily = rememberGoogleSansFamily(weight = 600, opticalSize = 20f), fontSize = size.sp, lineHeight = 1.15.em, textAlign = TextAlign.Center),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = size.sp, stepSize = 0.5.sp),
    )
}

/**
 * Adds to the queue, then rounds off and shows a tick for as long as the episode is in it. The
 * episode playing now has nothing to add, so its button waits, dimmed.
 */
@Composable
private fun LoreQueueButton(palette: LorePalette, episode: LoreEpisodeState, size: Dp, onClick: () -> Unit) {
    val queued = episode.isQueued
    val rounding by animateFloatAsState(if (queued) 0.5f else 0.35f, label = "LoreQueued")
    val description = stringResource(if (queued) R.string.lore_history_queued else R.string.lore_action_add_to_queue)
    Box(
        Modifier.size(size)
            .semantics { contentDescription = description }
            .loreControlClickable(enabled = !queued && !episode.isCurrent, shape = RoundedCornerShape(size * rounding), onClick = onClick)
            .background(palette.soft),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (episode.isCurrent) palette.ink.copy(alpha = NOTHING_TO_ADD) else palette.ink
        Icon(if (queued) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
    }
}

/** The next question's own shape and colours holding its first word, or only an arrow when none is waiting. */
@Composable
private fun LoreNextButton(next: LoreSlide?, from: LoreLook, type: LoreType, size: Float, onClick: () -> Unit) {
    val look = next?.look ?: LoreLook.Other
    val colors = look.button(from)
    val word = remember(next, type, size) { next?.let { type.words.inButton(it, size, largest = size * NEXT_WORD_SHARE) } }
    val description = stringResource(R.string.lore_next_question)
    Column(
        Modifier.size(size.dp)
            .testTag(LORE_NEXT_TAG)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .loreControlClickable(enabled = true, shape = remember(look) { LoreOutlineShape(look) }, onClick = onClick)
            .background(colors.container),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (next != null && word != null) LoreFixedText(next.word, type.labelStyle(word).copy(color = colors.ink), Modifier.clearAndSetSemantics {})
        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = colors.ink, modifier = Modifier.size((size * NEXT_ARROW_SHARE).dp))
    }
}

/** Turns a question back from its hint. */
@Composable
internal fun LoreBackButton(palette: LorePalette, height: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.testTag(LORE_BACK_TAG)
            .height(height.dp)
            .loreControlClickable(enabled = true, shape = CircleShape, onClick = onClick)
            .background(palette.shape)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, tint = palette.onShape, modifier = Modifier.size(22.dp))
        LoreButtonLabel(stringResource(R.string.lore_back_to_question), palette.onShape, Modifier.weight(1f, fill = false), size = BACK_LABEL_SIZE)
    }
}

/**
 * The episode behind the question: its cover, its name, and its length and show. Opens the episode.
 * The second line has [metaLines], and what a short name leaves over.
 */
@Composable
internal fun LoreSource(
    card: LearnCuriosityCard,
    palette: LorePalette,
    minutesLeft: Long?,
    metaLines: Int,
    onEpisode: () -> Unit,
    modifier: Modifier = Modifier,
    showsCover: Boolean = true,
) {
    Row(
        modifier.fillMaxWidth()
            .testTag(LORE_SOURCE_TAG)
            .loreControlClickable(enabled = true, shape = RoundedCornerShape(12.dp), onClickLabel = stringResource(R.string.lore_action_details), onClick = onEpisode),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showsCover) LoreCover(card, palette, Modifier.size(LoreFrame.COVER.dp), corner = 8.dp, proxyWidth = 160)
        var titleLines by remember(card.episodeTitle) { mutableIntStateOf(LoreFrame.TITLE_LINES) }
        Column(Modifier.weight(1f)) {
            Text(
                card.episodeTitle,
                color = palette.ink,
                style = loreText(18, 24, 600),
                maxLines = LoreFrame.TITLE_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { titleLines = it.lineCount },
            )
            Text(
                loreShowLine(card, minutesLeft),
                color = palette.ink,
                style = loreText(15, 21, 450),
                maxLines = metaLines + (LoreFrame.TITLE_LINES - titleLines).coerceAtLeast(0),
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.ink)
    }
}

/** The whole cover, never cropped. */
@Composable
internal fun LoreCover(card: LearnCuriosityCard, palette: LorePalette, modifier: Modifier, corner: Dp, proxyWidth: Int) {
    val sources = remember(card) { card.artworkSources }
    OptimizedImage(
        url = sources.firstOrNull(),
        proxyWidth = proxyWidth,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        fallbackUrls = sources.drop(1),
        modifier = modifier.clip(RoundedCornerShape(corner)).background(palette.soft),
    )
}

/** "15 min · Episode name", or what is left of it while it plays. */
@Composable
internal fun loreEpisodeLine(card: LearnCuriosityCard, minutesLeft: Long?): String =
    listOfNotNull(loreLength(card, minutesLeft), card.episodeTitle.takeIf { it.isNotBlank() }).joinToString(" · ")

/** "15 min · Show name", or what is left of the episode while it plays. */
@Composable
internal fun loreShowLine(card: LearnCuriosityCard, minutesLeft: Long?): String =
    listOfNotNull(loreLength(card, minutesLeft), card.podcastTitle ?: stringResource(R.string.lore_podcast_fallback)).joinToString(" · ")

@Composable
private fun loreLength(card: LearnCuriosityCard, minutesLeft: Long?): String? = if (minutesLeft != null) {
    stringResource(R.string.lore_time_left, LocaleFormats.duration(minutesLeft * SECONDS_PER_MINUTE, currentLocale()))
} else {
    loreDurationMinutes(card.duration)?.let { stringResource(R.string.explore_duration_minutes, it) }
}

/** Lore's smaller text. Sizes are in sp, so it follows the phone's text size. */
@Composable
internal fun loreText(size: Int, line: Int, weight: Int, lineBreak: LineBreak = LineBreak.Paragraph): TextStyle =
    TextStyle(fontFamily = rememberGoogleSansFamily(weight = weight, opticalSize = size.toFloat()), fontSize = size.sp, lineHeight = line.sp, lineBreak = lineBreak)

internal const val LORE_NEXT_TAG = "lore_next"
internal const val LORE_SOURCE_TAG = "lore_source"
internal const val LORE_BACK_TAG = "lore_back"

private const val NOTHING_TO_ADD = 0.38f
private const val TALL_ROW = 80f
private const val BUTTON = 68f
private const val COMPACT_BUTTON = 56f
private const val LABEL_SIZE = 20
private const val BACK_LABEL_SIZE = 17
private const val NEXT_WORD_SHARE = 0.23f
private const val NEXT_ARROW_SHARE = 0.2f
private const val SECONDS_PER_MINUTE = 60L
