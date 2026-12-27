package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem

/**
 * Play is [play], filled as far as the listener has got with [fill], with [onPlay] reading on both;
 * the details arrow is [details] with [onDetails] on it.
 */
internal data class HeroActionColors(val play: Color, val onPlay: Color, val details: Color, val onDetails: Color, val fill: Color = play) {
    companion object {
        /** A plain accent button, for cards that show progress elsewhere. */
        fun solid(tones: ArtworkTones) = HeroActionColors(tones.accent, tones.onAccent, tones.raised, tones.content)

        /** A button that is also the progress bar; without [progress] it is the plain accent one. */
        fun filling(tones: ArtworkTones, progress: HeroProgressState?) =
            if (progress == null) solid(tones) else HeroActionColors(tones.track, tones.onTrack, tones.accent, tones.onAccent, tones.fill)

        /**
         * The card's loudest button: what is heard steps from the accent towards the card's words, and what
         * is still to hear towards the card, only as far as the label stays readable.
         */
        fun bold(tones: ArtworkTones, progress: HeroProgressState?): HeroActionColors {
            if (progress == null) return solid(tones)
            val ahead = (8 downTo 0).map { lerp(tones.accent, tones.field, it * 0.05f) }.first { it == tones.accent || heroContrast(it, tones.onAccent) >= 4.5f }
            return solid(tones).copy(play = ahead, fill = lerp(tones.accent, tones.content, 0.4f))
        }
    }
}

/** How the pair is drawn: its least [height], the [gap] between the two, the details button's width and the outer and inner corners. */
internal data class HeroActionLook(
    val height: Dp = 54.dp,
    val gap: Dp = 4.dp,
    val details: Dp = 64.dp,
    val outer: Dp = 28.dp,
    val inner: Dp = 10.dp,
    val outerTop: Dp = outer,
    /** On a card made of solid tiles, what fills the pair's place while it is faded out on a peeking card. */
    val standIn: Color? = null,
)

/**
 * The connected Play / details pair. With [progress] Play fills from its start as far as the listener
 * has got, and with [withTime] it says the time too where there is room ([heroActionOptions]); screen
 * readers always hear the fullest wording. Playing rounds the whole button off.
 */
@Composable
@Suppress("LongParameterList") // One pair for every hero style: its state, colours, look and two actions.
internal fun HeroActions(
    pause: Boolean,
    resume: Boolean,
    colors: HeroActionColors,
    item: SmartHeroItem,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: HeroProgressState? = null,
    withTime: Boolean = false,
    look: HeroActionLook = HeroActionLook(),
) {
    val hasEpisode = item.podcast.latestEpisode != null
    val options = heroActionOptions(item, pause, resume, withTime)
    val style = HeroContextTypography.action()
    val measurer = rememberTextMeasurer()
    val labelHeight = measurer.measure(options.first(), style, maxLines = 1).size.height
    val height = (with(LocalDensity.current) { labelHeight.toDp() } + 20.dp).coerceAtLeast(look.height)
    val innerEnd by animateDpAsState(if (pause || !hasEpisode) look.outer else look.inner, label = "heroPlayCorner")
    val playShape = RoundedCornerShape(topStart = look.outerTop, bottomStart = look.outer, topEnd = if (hasEpisode) minOf(innerEnd, look.outerTop.coerceAtLeast(look.inner)) else look.outerTop, bottomEnd = innerEnd)
    val detailsShape = RoundedCornerShape(topStart = look.inner, bottomStart = look.inner, topEnd = look.outerTop, bottomEnd = look.outer)
    val detailsWidth = if (hasEpisode) look.gap + look.details else 0.dp
    BoxWithConstraints(modifier) {
        val least = height + detailsWidth
        val peek = heroPeekWindowContent(full = maxWidth, least = least)
        // Worded for the button at rest: a swipe narrows it without choosing the words again.
        val room = with(LocalDensity.current) { (maxWidth - detailsWidth - PlayPadding * 2 - PlayIcon - PlayIconGap - 2.dp).roundToPx() }
        val density = LocalDensity.current
        val label = remember(options, style, room, density) { firstFittingLabel(options, style, measurer, room) }
        Row(
            Modifier.heroPeekWindow(peek, least, look.standIn, look.inner),
            horizontalArrangement = Arrangement.spacedBy(look.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).height(height).testTag("home_hero_play")
                    .semantics {
                        contentDescription = options.first()
                        role = Role.Button
                    }
                    .expressiveClickable(enabled = peek.shown, feedback = ExpressivePressFeedback.Control, shape = playShape, onClick = if (hasEpisode) onPlayClick else onDetailsClick)
                    .background(colors.play, playShape).clip(playShape),
            ) {
                if (progress != null) HeroProgressFill(progress.value, colors.fill, Modifier.fillMaxSize())
                HeroPlayWords(heroPlayIcon(hasEpisode, pause), label, room, style, colors.onPlay)
            }
            if (hasEpisode) {
                HeroDetailsButton(item, colors.details, colors.onDetails, detailsShape, onDetailsClick, Modifier.width(look.details).height(height), enabled = peek.shown)
            }
        }
    }
}

/**
 * Play's [icon] and [label], centred. While a swipe narrows the button the words keep the [room] they
 * have at rest and fade, which leaves the icon in the middle.
 */
@Composable
private fun HeroPlayWords(icon: ImageVector, label: String, room: Int, style: TextStyle, color: Color) {
    // As small as at normal text, so the largest text settings shrink the word before they cut it.
    val least = with(LocalDensity.current) { 11.dp.toSp() }
    Layout(
        content = {
            Icon(icon, null, Modifier.size(PlayIcon).testTag("home_hero_play_icon"), tint = color)
            Text(
                label,
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = least, maxFontSize = style.fontSize),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_hero_play_label"),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { (iconMeasurable, wordsMeasurable), constraints ->
        val drawnIcon = iconMeasurable.measure(Constraints())
        val words = wordsMeasurable.measure(Constraints(maxWidth = (room + 2.dp.roundToPx()).coerceAtLeast(0)))
        val gap = PlayIconGap.roundToPx()
        val group = drawnIcon.width + gap + words.width
        val gone = ((group + PlayPadding.roundToPx() * 2 - constraints.maxWidth) / WordsFade.toPx()).coerceIn(0f, 1f)
        layout(constraints.maxWidth, constraints.maxHeight) {
            val together = ((constraints.maxWidth - group) / 2).coerceAtLeast(PlayPadding.roundToPx())
            val start = lerp(together, (constraints.maxWidth - drawnIcon.width) / 2, gone)
            drawnIcon.placeRelative(start, (constraints.maxHeight - drawnIcon.height) / 2)
            words.placeRelativeWithLayer(start + drawnIcon.width + gap, (constraints.maxHeight - words.height) / 2) { alpha = 1f - gone }
        }
    }
}

/** The arrow to the episode (or, on Spotlight cards, the show); [enabled] while it can be seen. */
@Composable
@Suppress("LongParameterList")
internal fun HeroDetailsButton(
    item: SmartHeroItem,
    container: Color,
    content: Color,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = heroPeekContent().shown,
) {
    val label = stringResource(if (item.type == HeroType.SPOTLIGHT) R.string.home_hero_show_details else R.string.home_hero_episode_details)
    Box(
        modifier.testTag("home_hero_details")
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .expressiveClickable(enabled = enabled, feedback = ExpressivePressFeedback.Control, shape = shape, onClick = onClick)
            .background(container, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(22.dp), tint = content)
    }
}

internal fun heroPlayIcon(hasEpisode: Boolean, pause: Boolean): ImageVector = when {
    !hasEpisode -> Icons.AutoMirrored.Rounded.ArrowForward
    pause -> Icons.Rounded.Pause
    else -> Icons.Rounded.PlayArrow
}

/** Fills this box from its start as far as [progress]; a started episode always shows a sliver. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeroProgressFill(progress: Float, color: Color, modifier: Modifier = Modifier, tag: String = "home_hero_progress") {
    val shown by animateFloatAsState(progress.coerceIn(HeroLeastFill, 1f), WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "heroFill")
    Box(
        modifier.testTag(tag).drawBehind {
            val width = size.width * shown
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(color, Offset(left, 0f), Size(width, size.height), CornerRadius(8.dp.toPx()))
        },
    )
}

/** Play's corner radius: [rest] while paused, easing to [playing] while its episode plays. */
@Composable
internal fun heroPlayShape(pause: Boolean, rest: Dp, playing: Dp): Shape {
    val corner by animateDpAsState(if (pause) playing else rest, label = "heroPlayShape")
    return RoundedCornerShape(corner)
}

/** A round or shaped Play button without words; [label] is what screen readers hear. */
@Composable
@Suppress("LongParameterList") // The button's state, colours, shape and sizes.
internal fun HeroPlayButton(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 32.dp,
) {
    Box(
        modifier
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .expressiveClickable(enabled = heroPeekContent().shown, shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .background(container, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(iconSize), tint = content)
    }
}

/**
 * A fill between [track] and [accent] on which [label] still reads at 4.5:1, for buttons drawn in the
 * app theme's own roles, whose tones vary from theme to theme.
 */
internal fun readableFill(track: Color, accent: Color, label: Color): Color =
    (9 downTo 0).map { lerp(track, accent, it * 0.05f) }.first { it == track || heroContrast(it, label) >= 4.5f }

internal fun heroContrast(a: Color, b: Color): Float {
    val high = maxOf(a.luminance(), b.luminance())
    val low = minOf(a.luminance(), b.luminance())
    return (high + 0.05f) / (low + 0.05f)
}

private const val HeroLeastFill = 0.05f
private val PlayPadding = 14.dp
private val PlayIcon = 22.dp
private val PlayIconGap = 6.dp
private val WordsFade = 28.dp
