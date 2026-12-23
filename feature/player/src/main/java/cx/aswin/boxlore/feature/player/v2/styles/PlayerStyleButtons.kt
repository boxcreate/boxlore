package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.SeekDurationIcon
import cx.aswin.boxlore.feature.player.seekDurationContentDescription
import kotlinx.coroutines.delay

/** How a look draws Play: its shape while playing and while paused, and its colours. */
internal data class PlayLook(
    val playing: RoundedPolygon,
    val paused: RoundedPolygon,
    val container: Color,
    val content: Color,
    val iconShare: Float = 0.34f,
    /** The shape turns slowly while the episode plays. */
    val turns: Boolean = true,
)

/**
 * The big Play button. Its shape changes with playback, so playing and paused look different at a
 * glance, and it gives a little under the finger. A wait longer than half a second shows the loader;
 * the button stays usable, so a stuck episode can still be paused.
 */
@Composable
internal fun PlayShapeButton(model: PlayerStyleModel, look: PlayLook, onClick: () -> Unit, modifier: Modifier = Modifier, inside: (@Composable () -> Unit)? = null) {
    val state = model.state
    val haptics = LocalHapticFeedback.current
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val shape = rememberMorphShape(look.paused, look.playing, state.isPlaying)
    val turn = rememberTurn(look.turns && model.isMoving, PLAY_TURN_MS, settles = true)
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(0.55f, 420f), label = "playPress")
    Box(
        modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        // Under the touch area, which clips: a lobe reaches past the button's edges while the shape turns level.
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = turn.floatValue }.background(look.container, shape))
        Box(
            Modifier.fillMaxSize().expressiveClickable(interactionSource = press, shape = RectangleShape, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }.playButton(state),
            contentAlignment = Alignment.Center,
        ) { if (inside != null) inside() else PlayGlyph(model, look) }
    }
}

@Composable
internal fun PlayGlyph(model: PlayerStyleModel, look: PlayLook) {
    val waiting = rememberLongWait(model.state.isLoading)
    Box(Modifier.fillMaxSize(look.iconShare), contentAlignment = Alignment.Center) {
        if (waiting) {
            BoxLoreLoader.CircularWavy(size = 40.dp, color = look.content)
        } else {
            Crossfade(model.state.isPlaying, animationSpec = tween(160), label = "playGlyph") { playing ->
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.fillMaxSize(), tint = look.content)
            }
        }
    }
}

private const val PLAY_TURN_MS = 24_000

/** True once [loading] has lasted half a second, so short waits never flash a loader. */
@Composable
internal fun rememberLongWait(loading: Boolean): Boolean {
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        waiting = false
        if (loading) {
            delay(500)
            waiting = true
        }
    }
    return waiting
}

/** A button's colours and the size of its icon. */
internal data class ButtonLook(val container: Color, val content: Color, val iconSize: Dp)

/** The quiet button most controls use. */
internal fun ColorScheme.plainButton(iconSize: Dp = 26.dp) = ButtonLook(surfaceContainerHigh, onSurface, iconSize)

/** Back or Forward by the listener's own number of seconds, in a [shape] of the look's choosing. */
@Composable
internal fun SeekButton(model: PlayerStyleModel, forward: Boolean, shape: Shape, onClick: () -> Unit, modifier: Modifier = Modifier, look: ButtonLook = model.colors.plainButton(36.dp)) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier.expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }.background(look.container, shape).semantics(mergeDescendants = true) { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { SeekGlyph(model, forward, look) }
}

/** The turned arrow around the listener's own number of seconds. */
@Composable
internal fun SeekGlyph(model: PlayerStyleModel, forward: Boolean, look: ButtonLook) {
    val seconds = ((if (forward) model.state.seekForwardMs else model.state.seekBackwardMs) / 1_000L).toInt()
    // The number is part of the drawing, so it stays inside its arrow at every text size.
    CappedText(1f) { SeekDurationIcon(seconds, forward, seekDurationContentDescription(seconds, forward), look.content, Modifier.size(look.iconSize)) }
}

/** One icon on its own button, round unless it joins a neighbour. */
@Composable
internal fun RoundIconButton(icon: ImageVector, label: String, look: ButtonLook, onClick: () -> Unit, modifier: Modifier = Modifier, shape: Shape = CircleShape) {
    Box(
        modifier.expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick).background(look.container, shape).semantics(mergeDescendants = true) { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(look.iconSize), tint = look.content) }
}

/** What a screen reader says on any Play button: what a tap does, and whether it is playing, paused or waiting for the audio. */
@Composable
private fun Modifier.playButton(state: PlayerState): Modifier {
    val description = stringResource(if (state.isPlaying) R.string.minimal_pause else R.string.minimal_play)
    val status = stringResource(
        when {
            state.isLoading -> R.string.minimal_buffering
            state.isPlaying -> R.string.player_playing
            else -> R.string.player_paused
        },
    )
    return semantics(mergeDescendants = true) {
        role = Role.Button
        contentDescription = description
        stateDescription = status
    }
}

/** Play as a wide pill between Back and Forward: fully round while paused, a softer block while playing. */
@Composable
internal fun PillPlayButton(model: PlayerStyleModel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = model.colors
    val haptics = LocalHapticFeedback.current
    val round by animateFloatAsState(if (model.state.isPlaying) 0.32f else 0.5f, spring(0.6f, 260f), label = "pillPlay")
    val shape = RoundedCornerShape(percent = (round * 100).toInt().coerceIn(0, 50))
    Box(
        modifier.expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }.background(colors.primary, shape).playButton(model.state),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { PlayGlyph(model, PlayLook(PlayerShapes.Circle, PlayerShapes.Circle, colors.primary, colors.onPrimary, iconShare = 1f)) } }
}
