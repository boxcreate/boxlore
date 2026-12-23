package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.logic.chapterAtPosition
import cx.aswin.boxlore.feature.player.v2.logic.queueSourceLabel

/** Corners that grow with the cover, and stay small enough never to cut into what is printed near them. */
internal fun coverShape(size: Dp): Shape = RoundedCornerShape((size * COVER_ROUND).coerceIn(9.dp, 28.dp))

internal const val COVER_ROUND = 0.11f

/** The episode's cover, whole and square; it follows chapter covers like Standard's does. */
@Composable
internal fun PlayerCover(model: PlayerStyleModel, scrub: PlayerScrub, modifier: Modifier = Modifier, shape: Shape, proxyWidth: Int = 800) {
    val chapterArt = chapterAtPosition(model.state.currentChapters, scrub.position.value)?.img?.takeIf { it.isNotBlank() }
    Crossfade(chapterArt ?: model.artwork, modifier.clip(shape).background(model.colors.surfaceContainerHighest), tween(400), label = "playerCover") { url ->
        OptimizedImage(
            url = url,
            fallbackUrls = listOf(model.artwork) + model.artworkFallbacks,
            proxyWidth = proxyWidth,
            contentDescription = stringResource(R.string.player_album_art),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The chapter playing now; it opens the chapter list, and names the chapter under a finger on the bar. */
@Composable
internal fun ChapterChip(model: PlayerStyleModel, scrub: PlayerScrub, onClick: () -> Unit, modifier: Modifier = Modifier, container: Color = model.colors.surfaceContainerHigh, content: Color = model.colors.onSurface) {
    val name = chapterAtPosition(model.state.currentChapters, scrub.shownMs)?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_chapters)
    val label = stringResource(R.string.player_chapters)
    BoxWithConstraints(modifier) {
        // Between two long times there may be no room for a readable name; the icon says enough.
        val named = maxWidth >= CHIP_NAME_FROM
        Row(
            Modifier.align(Alignment.Center)
                .expressiveClickable(enabled = !model.chaptersLoading, shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
                .background(container, CircleShape)
                .heightIn(min = 32.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = label
                }
                .padding(start = if (named) 10.dp else 14.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (model.chaptersLoading) {
                BoxLoreLoader.CircularWavy(modifier = Modifier.size(18.dp), size = 18.dp, color = content)
            } else {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null, Modifier.size(18.dp), tint = content)
            }
            if (named) Text(name, color = content, style = MaterialTheme.typography.labelLarge, fontWeight = GoogleSansWeight.medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val CHIP_NAME_FROM = 112.dp

/** What plays next: a tap opens the queue, and the button at its end plays the episode now. */
@Composable
internal fun UpNextPill(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier = Modifier) {
    val colors = model.colors
    val next = model.upNext.firstOrNull()
    val shape = CircleShape
    Row(
        modifier.fillMaxWidth().expressiveClickable(shape = shape, onClick = actions.onQueue).background(colors.surfaceContainerLow, shape).semantics { role = Role.Button }.padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (next != null) {
            QueueCover(next, colors, Modifier.size(44.dp), coverShape(44.dp))
        } else {
            Box(Modifier.size(44.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(22.dp), tint = colors.onSurface)
            }
        }
        Column(Modifier.weight(1f)) {
            // Why it is next when boxlore chose it, otherwise whose episode it is, as on Standard's card.
            val source = next?.let { queueSourceLabel(it)?.asString() ?: it.podcastTitle?.replace("+", " ") }
            // At large text sizes the line has room for its name only.
            val from = source?.takeIf { it.isNotBlank() && LocalDensity.current.fontScale < LARGE_TEXT }
            val overline = listOfNotNull(stringResource(R.string.minimal_up_next), from).joinToString(" · ")
            Text(overline, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                next?.title?.replace("+", " ") ?: stringResource(R.string.player_queue_empty),
                color = colors.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = GoogleSansWeight.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (next != null) {
            RoundIconButton(Icons.Rounded.SkipNext, stringResource(R.string.player_play_next_episode), colors.plainButton(24.dp), actions.onNext, Modifier.size(48.dp))
        }
    }
}

@Composable
internal fun QueueCover(episode: Episode, colors: ColorScheme, modifier: Modifier, shape: Shape) {
    OptimizedImage(
        url = episode.imageUrl?.takeIf { it.isNotBlank() } ?: episode.podcastImageUrl,
        fallbackUrls = listOf(episode.podcastImageUrl),
        proxyWidth = 160,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(shape).background(colors.surfaceContainerHighest),
    )
}

/** The episode's title, as big as its space allows, over the show's name; each opens its own page. */
@Composable
internal fun EpisodeHeading(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier = Modifier, look: HeadingLook = HeadingLook()) {
    val align = if (look.centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (look.centered) TextAlign.Center else TextAlign.Start
    Column(modifier, horizontalAlignment = align, verticalArrangement = Arrangement.Center) {
        Text(
            model.title,
            Modifier.weight(1f, fill = false).clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.player_episode_details), onClick = actions.onEpisode),
            color = look.title ?: model.colors.onSurface,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = GoogleSansWeight.semiBold, lineHeight = 1.18.em, letterSpacing = 0.em, lineBreak = LineBreak.Heading, hyphens = if (needsHyphens(model.title, LocalDensity.current.fontScale)) Hyphens.Auto else Hyphens.None),
            textAlign = textAlign,
            maxLines = look.maxLines,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 15.sp, maxFontSize = look.maxSize, stepSize = 0.5.sp),
        )
        Text(
            model.show,
            Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = actions.onShow).padding(top = 2.dp, bottom = 2.dp),
            color = look.show ?: model.colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = GoogleSansWeight.medium, lineHeight = 1.3.em),
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Only a title with a word too long for a line is split inside words; any other wraps between them. */
internal fun needsHyphens(title: String, fontScale: Float): Boolean {
    val longest = title.split(' ', '-').maxOf { it.length }
    return longest > if (fontScale >= LARGE_TEXT) 9 else 18
}

internal data class HeadingLook(val centered: Boolean = true, val maxSize: TextUnit = 24.sp, val maxLines: Int = 3, val title: Color? = null, val show: Color? = null)

/** The biggest square that fits the space given. */
internal fun Modifier.square(): Modifier = layout { measurable, constraints ->
    val side = minOf(constraints.maxWidth, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(side, side) { placeable.place(0, 0) }
}
