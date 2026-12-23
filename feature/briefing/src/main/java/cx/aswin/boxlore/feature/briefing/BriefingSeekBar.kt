package cx.aswin.boxlore.feature.briefing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingTimeline
import cx.aswin.boxlore.core.designsystem.briefing.briefingClock
import cx.aswin.boxlore.core.designsystem.briefing.briefingLengthText
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.briefing.R as BriefingR
import kotlin.math.PI
import kotlin.math.sin

/**
 * The Brief's length as one piece per story, which fills as it plays, with the time left beside it.
 * The heard part waves while the Brief is [playing], as in the player, and settles flat when paused.
 * It seeks once the player knows the length ([seekable]); until then it only shows the stories.
 */
@Composable
internal fun BriefingSeekBar(progress: BriefingProgress, seekable: Boolean, playing: Boolean, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val timeline = progress.timeline
    if (timeline.totalMs <= 0) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (seekable) {
            StorySlider(progress, playing, onSeek, Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f).height(TOUCH_HEIGHT), contentAlignment = Alignment.Center) { StoryTrack(timeline, 0f, waving = false, Modifier.padding(horizontal = HANDLE_WIDTH / 2)) }
        }
        Text(
            if (progress.finished) stringResource(R.string.briefing_finished) else briefingLengthText(timeline.totalMs, progress.minutesLeft),
            Modifier.widthIn(min = 68.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            style = briefingTextStyle(13, 18, GoogleSansWeight.regular),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorySlider(progress: BriefingProgress, playing: Boolean, onSeek: (Long) -> Unit, modifier: Modifier) {
    val totalMs = progress.timeline.totalMs
    var dragged by remember(progress.timeline) { mutableStateOf<Float?>(null) }
    val interactions = remember { MutableInteractionSource() }
    val share = dragged ?: when {
        progress.started -> (progress.placeMs.toFloat() / totalMs).coerceIn(0f, 1f)
        progress.finished -> 1f
        else -> 0f
    }
    val slider = remember { SliderState(share) }
    slider.value = share
    // TalkBack hears what the slider is and where it is, "12:03 of 58:00", not just a percentage.
    val name = stringResource(BriefingR.string.briefing_screen_seek_name)
    val spoken = stringResource(BriefingR.string.briefing_screen_seek_position, briefingClock((share * totalMs).toLong()), briefingClock(totalMs))
    val handleShown = progress.started || dragged != null
    Slider(
        state = slider,
        onValueChange = { dragged = it },
        onValueChangeFinished = {
            dragged?.let { onSeek((it * totalMs).toLong()) }
            dragged = null
        },
        interactionSource = interactions,
        thumb = { Handle(handleShown) },
        track = { StoryTrack(progress.timeline, it.value, waving = playing && dragged == null) },
        modifier = modifier.height(TOUCH_HEIGHT).testTag(BRIEFING_SEEKBAR_TAG).semantics {
            contentDescription = name
            stateDescription = spoken
        },
    )
}

/** A thin bar at the listener's place, cut out of the track with an edge of the page's colour. Hidden before the Brief starts. */
@Composable
private fun Handle(shown: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(HANDLE_WIDTH, TOUCH_HEIGHT), contentAlignment = Alignment.Center) {
        if (!shown) return@Box
        Box(Modifier.background(scheme.surface, RoundedCornerShape(5.dp)).padding(horizontal = 3.dp).size(5.dp, 28.dp).background(scheme.tertiary, RoundedCornerShape(2.5.dp)))
    }
}

@Composable
private fun StoryTrack(timeline: BriefingTimeline, share: Float, waving: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val path = remember { Path() }
    val height = animateFloatAsState(if (waving) 1f else 0f, tween(WAVE_SETTLE_MS), label = "briefWave")
    val phase = rememberWavePhase(waving)
    Canvas(modifier.fillMaxWidth().height(TRACK_HEIGHT)) {
        // The wave is read here, so its frames only redraw the bar.
        val look = TrackLook(path, scheme.outline, scheme.tertiary, scheme.onTertiary, height.value, phase.value)
        val draw: DrawScope.() -> Unit = { drawTrack(timeline, share * size.width, look) }
        if (layoutDirection == LayoutDirection.Rtl) scale(-1f, 1f, block = draw) else draw()
    }
}

/** The wave's place, which runs forward while [waving] and stays where it is after that. */
@Composable
private fun rememberWavePhase(waving: Boolean): State<Float> {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(waving) {
        if (!waving) return@LaunchedEffect
        phase.snapTo(phase.value % FULL_TURN)
        phase.animateTo(phase.value + FULL_TURN, infiniteRepeatable(tween(WAVE_TURN_MS, easing = LinearEasing)))
    }
    return phase.asState()
}

/** The track's colours, and its wave: [height] from 0 (flat) to 1, and [phase] along the bar. */
private class TrackLook(val path: Path, val rest: Color, val heard: Color, val dot: Color, val height: Float, val phase: Float)

/** What is heard up to [filled] is one line with a dot where each next story starts; the stories to come are pieces of the bar. */
private fun DrawScope.drawTrack(timeline: BriefingTimeline, filled: Float, look: TrackLook) {
    drawRest(timeline, filled, look)
    if (filled <= 0f) return
    val end = if (filled < size.width) filled - HANDLE_WIDTH.toPx() / 2 else size.width
    drawHeard(end, look)
    val room = DOT_RADIUS.toPx() * 2
    timeline.startsHeardBy((end - room) / size.width).forEach { start ->
        val x = start * size.width
        drawCircle(look.dot, DOT_RADIUS.toPx(), Offset(x, waveAt(x, look)))
    }
}

/** Where the stories after the first start, as shares of the whole, up to the share [heard]. */
internal fun BriefingTimeline.startsHeardBy(heard: Float): List<Float> =
    (0 until storyCount - 1).runningFold(0f) { start, story -> start + shareOf(story) }.drop(1).takeWhile { it <= heard }

private fun DrawScope.drawRest(timeline: BriefingTimeline, filled: Float, look: TrackLook) {
    val pieces = timeline.storyCount.coerceAtLeast(1)
    val half = PIECE_GAP.toPx() / 2
    val outer = CornerRadius(5.dp.toPx())
    val inner = CornerRadius(3.dp.toPx())
    val sliver = (HANDLE_WIDTH + TRACK_HEIGHT).toPx() / 2
    var left = 0f
    for (story in 0 until pieces) {
        val right = if (story == pieces - 1) size.width else left + timeline.shareOf(story) * size.width
        val first = if (story == 0) outer else inner
        val last = if (story == pieces - 1) outer else inner
        val start = if (story == 0) left else left + half
        val end = (if (story == pieces - 1) right else right - half).coerceAtLeast(start)
        // Beside the handle, an end too short to read as part of the bar is left out.
        if (filled <= 0f || end - filled >= sliver) {
            look.path.rewind()
            look.path.addRoundRect(RoundRect(Rect(start, 0f, end, size.height), topLeft = first, topRight = last, bottomRight = last, bottomLeft = first))
            clipRect(left = filled) { drawPath(look.path, look.rest) }
        }
        left = right
    }
}

/** The heard part up to [to]: a line as thick as the track, which thins into a wave. */
private fun DrawScope.drawHeard(to: Float, look: TrackLook) {
    if (to <= 0f) return
    val thickness = lerp(TRACK_HEIGHT, WAVE_THICKNESS, look.height).toPx()
    val start = thickness / 2
    val end = to - thickness / 2
    if (end <= start) {
        // Too short for a line with round ends.
        drawRoundRect(look.heard, Offset(0f, (size.height - thickness) / 2), Size(to, thickness), CornerRadius(to / 2))
        return
    }
    look.path.rewind()
    look.path.moveTo(start, waveAt(start, look))
    var x = start
    while (x < end) {
        x = minOf(x + WAVE_STEP, end)
        look.path.lineTo(x, waveAt(x, look))
    }
    drawPath(look.path, look.heard, style = Stroke(thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The heard line's middle at [x]. */
private fun DrawScope.waveAt(x: Float, look: TrackLook): Float =
    center.y + WAVE_SWING.toPx() * look.height * sin(x * FULL_TURN / WAVE_LENGTH.toPx() - look.phase)

internal const val BRIEFING_SEEKBAR_TAG = "briefingSeekbar"

private val TOUCH_HEIGHT = 48.dp
private val TRACK_HEIGHT = 10.dp

/** The slider starts half a handle in from its edge, which the page's margin takes back. */
private val HANDLE_WIDTH = 11.dp
private val PIECE_GAP = 4.dp

/** As fast as the player's wave, but as short as the mini player's, so even a short story shows one. */
private val WAVE_LENGTH = 24.dp
private val WAVE_SWING = 2.5.dp
private val WAVE_THICKNESS = 8.dp
private val DOT_RADIUS = 2.25.dp
private const val WAVE_STEP = 3f
private const val WAVE_TURN_MS = 1200
private const val WAVE_SETTLE_MS = 450
private const val FULL_TURN = (2 * PI).toFloat()
