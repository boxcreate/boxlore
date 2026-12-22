package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.WordSafeAutoSize
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the button at the row's end does: open the Brief (the Home card), list its sources (the page), or nothing. */
enum class BriefingControlsEnd { Open, Sources, None }

/** What the Brief's buttons show. */
@Immutable
data class BriefingControlsState(
    /** Once the Brief has started, Previous and Next stand beside the play button; pausing keeps them. */
    val started: Boolean,
    val playing: Boolean,
    val buffering: Boolean,
    val hasNext: Boolean,
    val end: BriefingControlsEnd,
)

/** What the Brief's buttons do. */
class BriefingControlsActions(val onPlayPause: () -> Unit, val onPrevious: () -> Unit, val onNext: () -> Unit, val onEnd: () -> Unit)

/** The words on the play button and the row's size. */
@Immutable
class BriefingControlsLook(val listen: String, val pause: String, val resume: String, val height: Dp = 56.dp, val textSize: Int = 15)

/**
 * The Brief's buttons as one connected row. Starting it is one movement: the play button gives way
 * to Previous and Next, which grow out from beside it. One number drives every edge, so the gaps
 * never open or close on the way. While it plays, the play button is the row's selected one: a full
 * pill in the accent colour; paused, it is a block between its neighbours again. It keeps its place
 * and width, so nothing under the listener's finger moves.
 */
@Composable
fun BriefingPlayControls(state: BriefingControlsState, look: BriefingControlsLook, actions: BriefingControlsActions, modifier: Modifier = Modifier) {
    val opened = animateFloatAsState(if (state.started) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefControls")
    val swap = animateFloatAsState(if (state.started) 1f else 0f, if (state.started) tween(IN_MS, OUT_MS / 2) else tween(OUT_MS), label = "briefControlsSwap")
    val leaving = animateFloatAsState(if (state.started) 0f else 1f, if (state.started) tween(OUT_MS) else tween(IN_MS, OUT_MS / 2), label = "briefControlsLeaving")
    val on = animateFloatAsState(if (state.playing) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefControlsOn")
    val style = briefingTextStyle(look.textSize, look.textSize + 5)
    val scheme = MaterialTheme.colorScheme
    val rowHeight = maxOf(look.height, with(LocalDensity.current) { style.lineHeight.toDp() } + 24.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val rowWidth = maxWidth
        val openWidth = (rowWidth - GAP) / 2
        val round = rowHeight / 2
        // On small phones the side buttons give the play button's word some room.
        val side = minOf(SIDE_WIDTH, maxOf(MIN_SIDE_WIDTH, rowWidth * 0.18f))
        Layout(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            content = {
                SideButton(Icons.Rounded.SkipPrevious, stringResource(R.string.briefing_previous_story), state.started, true, actions.onPrevious, SideMotion(opened, swap), Corners(round, JOINT))
                ControlButton(
                    onClick = actions.onPlayPause,
                    tint = playTint(state.playing, on),
                    corners = { open ->
                        val end = if (state.end == BriefingControlsEnd.None) round else JOINT
                        Corners(mix(mix(round, JOINT, open), round, on.value), mix(mix(end, JOINT, open), round, on.value))
                    },
                    opened = opened,
                    modifier = Modifier.testTag(BRIEFING_PLAY_BUTTON_TAG),
                ) { PlayButtonContent(state, look, style) }
                SideButton(Icons.Rounded.SkipNext, stringResource(R.string.briefing_next_story), state.started, state.hasNext, actions.onNext, SideMotion(opened, swap), Corners(JOINT, if (state.end == BriefingControlsEnd.None) round else JOINT))
                if (state.end != BriefingControlsEnd.None) {
                    val open = state.end == BriefingControlsEnd.Open
                    val label = stringResource(if (open) R.string.briefing_open else R.string.briefing_sources)
                    ControlButton(actions.onEnd, ControlTint(scheme.onSurface) { scheme.surfaceContainer }, { Corners(JOINT, round) }, opened, Modifier.semantics { contentDescription = label }) {
                        if (open) {
                            // The words keep the width they have at rest, so they fade in place while the button narrows.
                            Text(
                                label,
                                Modifier.requiredWidth(openWidth - 24.dp).graphicsLayer { alpha = leaving.value }.clearAndSetSemantics {},
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = style,
                                autoSize = WordSafeAutoSize(LabelMinSize, style.fontSize),
                            )
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(ICON_SIZE).graphicsLayer { alpha = swap.value })
                        } else {
                            Icon(Icons.Rounded.Link, null, Modifier.size(ICON_SIZE))
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val edges = briefingControlEdges(constraints.maxWidth.toFloat(), side.toPx(), GAP.toPx(), opened.value, state.end)
            // Both edges are rounded, never the width, so a gap is the same number of pixels everywhere.
            val placed = measurables.mapIndexed { index, measurable ->
                val (left, right) = edges[index]
                measurable.measure(Constraints.fixed((right.roundToInt() - left.roundToInt()).coerceAtLeast(0), constraints.maxHeight))
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placed.forEachIndexed { index, placeable -> if (placeable.width > 0) placeable.placeRelative(edges[index].first.roundToInt(), 0) }
            }
        }
    }
}

/**
 * The left and right edge of Previous, play, Next and the end button in a row [width] wide, with the
 * row [opened] from 0 (at rest: play and the end button) to 1 (started: all four). Everything follows
 * from the end button's edge, so each pair of neighbours stays [gap] apart all the way.
 */
internal fun briefingControlEdges(width: Float, side: Float, gap: Float, opened: Float, end: BriefingControlsEnd): List<Pair<Float, Float>> {
    val sideWidth = side * opened
    val playLeft = (side + gap) * opened
    if (end == BriefingControlsEnd.None) {
        // Next is the row's end, and its gap to the play button opens as it grows out of the edge.
        val nextLeft = width - sideWidth
        return listOf(0f to sideWidth, playLeft to nextLeft - gap * opened, nextLeft to width)
    }
    val endStarted = width - side
    val endAtRest = if (end == BriefingControlsEnd.Open) (width + gap) / 2 else endStarted
    val endLeft = endAtRest + (endStarted - endAtRest) * opened
    val nextRight = endLeft - gap * opened
    val nextLeft = nextRight - sideWidth
    return listOf(0f to sideWidth, playLeft to nextLeft - gap, nextLeft to nextRight, endLeft to width)
}

/** The corner sizes at a button's start and end. */
@Immutable
private class Corners(val start: Dp, val end: Dp)

/** A button's fill and what stands on it. */
/** A button's ink and its [container], which can move between two colours while it is drawn. */
@Stable
private class ControlTint(val content: Color, val container: () -> Color)

/** The play button's colours, moving to the accent as it turns [on]. */
@Composable
private fun playTint(playing: Boolean, on: State<Float>): ControlTint {
    val scheme = MaterialTheme.colorScheme
    val ink by animateColorAsState(if (playing) scheme.onTertiary else scheme.onPrimary, label = "briefControlsInk")
    return ControlTint(ink) { lerp(scheme.primary, scheme.tertiary, on.value.coerceIn(0f, 1f)) }
}

/** How far the row has [opened], and how far Previous and Next's signs have [shown]. */
@Stable
private class SideMotion(val opened: State<Float>, val shown: State<Float>)

@Composable
private fun SideButton(icon: ImageVector, description: String, started: Boolean, enabled: Boolean, onClick: () -> Unit, motion: SideMotion, corners: Corners) {
    val scheme = MaterialTheme.colorScheme
    val available = started && enabled
    val dim by animateFloatAsState(if (enabled) 1f else DISABLED_ALPHA, label = "briefControlDim")
    ControlButton(
        onClick = onClick,
        tint = ControlTint(scheme.onSurface) { scheme.surfaceContainer },
        corners = { corners },
        opened = motion.opened,
        enabled = available,
        modifier = if (started) Modifier.semantics { contentDescription = description } else Modifier.clearAndSetSemantics {},
    ) {
        Icon(
            icon,
            null,
            Modifier.size(ICON_SIZE).graphicsLayer {
                alpha = motion.shown.value * dim
                scaleX = 0.5f + 0.5f * motion.opened.value
                scaleY = scaleX
            },
        )
    }
}

/** One button of the row. Its corners follow the row, and squeeze while pressed. */
@Composable
private fun ControlButton(
    onClick: () -> Unit,
    tint: ControlTint,
    corners: (Float) -> Corners,
    opened: State<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inside: @Composable BoxScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val squeeze = animateFloatAsState(if (pressed) 1f else 0f, spring(0.8f, 800f), label = "briefControlSqueeze")
    CompositionLocalProvider(LocalContentColor provides tint.content) {
        Box(
            modifier
                .graphicsLayer {
                    val now = corners(opened.value)
                    val start = mix(now.start, PRESSED_CORNER, squeeze.value)
                    val end = mix(now.end, PRESSED_CORNER, squeeze.value)
                    shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
                    clip = true
                }
                .drawBehind { drawRect(tint.container()) }
                .clickable(interactions, ripple(), enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
            content = inside,
        )
    }
}

@Composable
private fun PlayButtonContent(state: BriefingControlsState, look: BriefingControlsLook, style: TextStyle) {
    val bend = animateFloatAsState(if (state.playing) 1f else 0f, ExpressiveMotion.FormalSpring, label = "briefPlaySign")
    val word = when {
        state.playing -> look.pause
        state.started -> look.resume
        else -> look.listen
    }
    Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Crossfade(rememberLongWait(state.buffering), animationSpec = tween(IN_MS), label = "briefPlayWait") { waiting ->
            Box(Modifier.size(ICON_SIZE), contentAlignment = Alignment.Center) {
                if (waiting) BoxLoreLoader.CircularWavy(size = 24.dp, color = LocalContentColor.current) else BriefingPlayPauseIcon({ bend.value }, size = ICON_SIZE)
            }
        }
        val roll = with(LocalDensity.current) { ROLL.roundToPx() }
        // The word rolls: the old one is gone by the time the new one is readable, and the width follows the row's spring.
        AnimatedContent(
            targetState = word,
            transitionSpec = {
                (fadeIn(tween(IN_MS, OUT_MS / 2)) + slideInVertically(WordSpring) { roll }) togetherWith (fadeOut(tween(OUT_MS)) + slideOutVertically(WordSpring) { -roll }) using
                    SizeTransform(clip = false) { _, _ -> spring(0.8f, 400f) }
            },
            contentAlignment = Alignment.CenterStart,
            label = "briefPlayWord",
        ) { shown ->
            Text(shown, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style, autoSize = WordSafeAutoSize(LabelMinSize, style.fontSize))
        }
    }
}

/** True once [waiting] has lasted half a second: a quick start never flashes a loader. */
@Composable
private fun rememberLongWait(waiting: Boolean): Boolean {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting) delay(LOADER_AFTER_MS)
        long = waiting
    }
    return long && waiting
}

private fun mix(from: Dp, to: Dp, share: Float): Dp = (from + (to - from) * share).coerceAtLeast(0.dp)

const val BRIEFING_PLAY_BUTTON_TAG = "briefingListen"

private val WordSpring = spring<IntOffset>(0.8f, 400f)
private val GAP = 3.dp
private val SIDE_WIDTH = 64.dp
private val MIN_SIDE_WIDTH = 48.dp
private val JOINT = 8.dp
private val PRESSED_CORNER = 14.dp
private val ICON_SIZE = 26.dp
private val ROLL = 10.dp
private val LabelMinSize = 11.sp
private const val DISABLED_ALPHA = 0.4f
private const val OUT_MS = 90
private const val IN_MS = 120
private const val LOADER_AFTER_MS = 500L
