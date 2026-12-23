package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.formatTime
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.WheelGeometry
import cx.aswin.boxlore.feature.player.v2.logic.WheelMetrics
import cx.aswin.boxlore.feature.player.v2.logic.WheelTurn
import cx.aswin.boxlore.feature.player.v2.logic.touchAngle
import cx.aswin.boxlore.feature.player.v2.logic.touchesWheelRing
import cx.aswin.boxlore.feature.player.v2.logic.wheelAngle
import cx.aswin.boxlore.feature.player.v2.logic.wheelGeometry
import cx.aswin.boxlore.feature.player.v2.logic.wheelMetrics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Wheel: a dot travels once round a big wheel as the episode plays, and turning the wheel moves it. */
@Composable
internal fun WheelPlayer(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val metrics = remember(space, section) { wheelMetrics(space, section) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(metrics.gap.dp), Alignment.CenterHorizontally) {
        if (section != PlayerStyleSection.Transport) {
            WheelHeading(model, actions, scrub, metrics)
            ProgressTimes(model, scrub, Modifier.height(metrics.times.dp).padding(horizontal = 8.dp), MaterialTheme.typography.titleMedium) {
                if (model.hasChapters || model.chaptersLoading) ChapterChip(model, scrub, actions.onChapters)
            }
        }
        if (section != PlayerStyleSection.Heading) SeekWheel(model, actions, scrub, Modifier.fillMaxWidth().height(metrics.wheelRegion.dp))
    }
}

@Composable
private fun WheelHeading(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, metrics: WheelMetrics) {
    if (metrics.compact) {
        Row(Modifier.fillMaxWidth().height(metrics.title.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayerCover(model, scrub, Modifier.size(metrics.cover.dp), coverShape(metrics.cover.dp))
            EpisodeHeading(model, actions, Modifier.weight(1f).fillMaxHeight(), HeadingLook(centered = false, maxSize = 21.sp))
        }
    } else {
        PlayerCover(model, scrub, Modifier.size(metrics.cover.dp), coverShape(metrics.cover.dp))
        EpisodeHeading(model, actions, Modifier.fillMaxWidth().height(metrics.title.dp).padding(horizontal = 8.dp), HeadingLook(maxSize = 23.sp))
    }
}

@Composable
private fun SeekWheel(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, modifier: Modifier) {
    MediaDirection {
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            val geometry = remember(maxWidth, maxHeight) { wheelGeometry(maxWidth.value, maxHeight.value) }
            Box(Modifier.size(geometry.width.dp, geometry.height.dp), contentAlignment = Alignment.Center) {
                TurningWheel(model, actions, scrub, geometry)
                WheelCorners(model, actions, geometry)
            }
        }
    }
}

/** Back and Forward above the wheel, in its own colour since they move it too; quieter tools below. */
@Composable
private fun BoxScope.WheelCorners(model: PlayerStyleModel, actions: PlayerStyleActions, geometry: WheelGeometry) {
    val colors = model.colors
    val seek = ButtonLook(colors.primaryContainer, colors.onPrimaryContainer, 32.dp)
    val quiet = colors.plainButton()
    val haptics = LocalHapticFeedback.current
    listOf(false to Alignment.TopStart, true to Alignment.TopEnd).forEach { (forward, place) ->
        WheelCorner(geometry, place, seek.container, {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (forward) actions.onForward() else actions.onBack()
        }) { SeekGlyph(model, forward, seek) }
    }
    if (model.hasSupportPanel) {
        WheelCorner(geometry, Alignment.BottomStart, quiet.container, actions.onSpeed) { Icon(Icons.Rounded.Speed, stringResource(R.string.player_playback_speed), Modifier.size(quiet.iconSize), tint = quiet.content) }
    } else {
        WheelCorner(geometry, Alignment.BottomStart, quiet.container, actions.onQueue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_queue), Modifier.size(quiet.iconSize), tint = quiet.content) }
    }
    WheelCorner(geometry, Alignment.BottomEnd, quiet.container, actions.onMore) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.player_more), Modifier.size(quiet.iconSize), tint = quiet.content) }
}

/** A button that fills its corner of the page and follows the wheel's edge round. */
@Composable
private fun BoxScope.WheelCorner(geometry: WheelGeometry, place: Alignment, container: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = remember(geometry, place) { WheelCornerShape(geometry, atEnd = place == Alignment.TopEnd || place == Alignment.BottomEnd, atFoot = place == Alignment.BottomStart || place == Alignment.BottomEnd) }
    Box(
        Modifier.align(place).size(geometry.cornerSide.dp)
            .expressiveClickable(shape = shape, feedback = ExpressivePressFeedback.Control, onClick = onClick)
            .background(container, shape).semantics(mergeDescendants = true) { role = Role.Button },
    ) { Box(Modifier.align(place).size(geometry.target.dp), contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun TurningWheel(model: PlayerStyleModel, actions: PlayerStyleActions, scrub: PlayerScrub, geometry: WheelGeometry) {
    val colors = model.colors
    val diameter = geometry.diameter.dp
    val play = diameter * PLAY_SHARE
    val shape = rememberMorphShape(PlayerShapes.Circle, PlayerShapes.Cookie12, active = true)
    val durationMs = model.state.duration
    Box(
        Modifier.size(diameter).playerPosition(durationMs, scrub, actions.onSeek).wheelGesture(model, scrub, play, actions.onSeek),
        contentAlignment = Alignment.Center,
    ) {
        // The wheel's edge turns with the dot, so a finger anywhere on it carries both.
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = wheelAngle(scrub.shownMs, durationMs) }.background(colors.primaryContainer, shape))
        WheelTrack(model, scrub, Modifier.fillMaxSize())
        val look = PlayLook(PlayerShapes.Cookie7, PlayerShapes.Circle, colors.primary, colors.onPrimary, iconShare = 0.42f)
        val preview = scrub.previewMs
        PlayShapeButton(
            model,
            look,
            actions.onPlayPause,
            Modifier.size(play),
            inside = preview?.let { { WheelTarget(it, it - scrub.fromMs, model) } },
        )
    }
}

private const val PLAY_SHARE = 0.43f

/** The way round: a wave behind the dot for what has played, and small dots ahead of it for the rest. */
@Composable
private fun WheelTrack(model: PlayerStyleModel, scrub: PlayerScrub, modifier: Modifier) {
    val played = model.colors.primary
    val rest = model.colors.onPrimaryContainer.copy(alpha = 0.38f)
    val dragging = scrub.previewMs != null
    val swing by animateFloatAsState(if (model.isMoving && !dragging) 1f else 0f, tween(450), label = "wheelWave")
    val grip by animateFloatAsState(if (dragging) 1.18f else 1f, spring(0.6f, 420f), label = "wheelDot")
    val flow = rememberTurn(model.isMoving && !dragging, WAVE_MS)
    val wave = remember { Path() }
    Canvas(modifier) {
        val track = size.minDimension / 2f * TRACK_SHARE
        val dot = size.minDimension / 2f * DOT_SHARE
        val angle = wheelAngle(scrub.shownMs, model.state.duration)
        val clear = Math.toDegrees(((dot * grip + 7.dp.toPx()) / track).toDouble()).toFloat()
        repeat(TRACK_DOTS) { index ->
            val at = index * 360f / TRACK_DOTS
            // The start is a short line instead, like twelve o'clock.
            if (index > 0 && at > angle + clear) drawCircle(rest, 3.dp.toPx(), onTrack(at, track))
        }
        val line = 6.dp.toPx()
        if (angle > clear) {
            wave.rewind()
            val amplitude = 3.5.dp.toPx() * swing
            var at = 0f
            while (at <= angle) {
                val point = onTrack(at, track + amplitude * sin((at * WAVES - flow.floatValue) / 180f * PI.toFloat()))
                if (at == 0f) wave.moveTo(point.x, point.y) else wave.lineTo(point.x, point.y)
                at += WAVE_STEP
            }
            drawPath(wave, played, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            drawLine(rest, onTrack(0f, track - 7.dp.toPx()), onTrack(0f, track + 7.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(played, dot * grip, onTrack(angle, track))
    }
}

/** The point [degrees] clockwise from the top, [radius] from the middle. */
private fun DrawScope.onTrack(degrees: Float, radius: Float): Offset {
    val angle = (degrees - 90f) / 180f * PI.toFloat()
    return Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
}

private const val TRACK_SHARE = 0.73f
private const val DOT_SHARE = 0.125f
private const val TRACK_DOTS = 24
private const val WAVES = 18f
private const val WAVE_STEP = 1.5f
private const val WAVE_MS = 1_500

/** While the wheel turns, Play gives way to where it points and how far that is. */
@Composable
private fun WheelTarget(target: Long, moved: Long, model: PlayerStyleModel) {
    val ink = model.colors.onPrimary
    Column(Modifier.fillMaxSize(0.74f), Arrangement.Center, Alignment.CenterHorizontally) {
        FittedLine(formatTime(target), MaterialTheme.typography.headlineLarge.copy(fontWeight = GoogleSansWeight.bold, fontFeatureSettings = "tnum"), ink)
        val sign = if (moved < 0) "\u2212" else "+"
        FittedLine(sign + formatTime(abs(moved)), MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.medium, fontFeatureSettings = "tnum"), ink)
    }
}

/** The ring follows a finger round and seeks on release; a plain tap, the Play button and the corners are left alone. */
@Composable
private fun Modifier.wheelGesture(model: PlayerStyleModel, scrub: PlayerScrub, play: Dp, onSeek: (Long) -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val seek by rememberUpdatedState(onSeek)
    val durationMs = model.state.duration
    if (durationMs <= 0L) return this
    return pointerInput(durationMs, scrub) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val middle = Offset(size.width / 2f, size.height / 2f)
            fun fromMiddle(at: Offset) = at - middle
            val touch = fromMiddle(down.position)
            if (!touchesWheelRing(touch.x, touch.y, play.toPx() / 2f, size.width / 2f)) return@awaitEachGesture
            val begin = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
            val at = fromMiddle(begin.position)
            // Counted from where the finger went down, so a dot it lands on stays under it.
            val turn = WheelTurn(scrub.position.value, durationMs, touchAngle(touch.x, touch.y))
            turn.moveTo(touchAngle(at.x, at.y))
            try {
                scrub.preview(turn.targetMs)
                val finished = drag(begin.id) { change ->
                    if (change.positionChange() == Offset.Zero) return@drag
                    val point = fromMiddle(change.position)
                    if (turn.moveTo(touchAngle(point.x, point.y))) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    scrub.preview(turn.targetMs)
                    change.consume()
                }
                if (finished) seek(turn.targetMs)
            } finally {
                // Turning the phone mid-drag takes this wheel away; the next one shows the real position.
                scrub.preview(null)
            }
        }
    }
}
