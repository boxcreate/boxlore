package cx.aswin.boxlore.feature.briefing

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.briefing.BriefingProgress
import cx.aswin.boxlore.core.designsystem.briefing.BriefingTimeline
import cx.aswin.boxlore.core.designsystem.briefing.briefingClock
import cx.aswin.boxlore.core.designsystem.briefing.briefingLengthText
import cx.aswin.boxlore.core.designsystem.briefing.briefingTextStyle
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.briefing.R as BriefingR

/**
 * The Brief's length as one piece per story, which fills as it plays, with the time left beside it.
 * It seeks once the player knows the length ([seekable]); until then it only shows the stories.
 */
@Composable
internal fun BriefingSeekBar(progress: BriefingProgress, seekable: Boolean, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val timeline = progress.timeline
    if (timeline.totalMs <= 0) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (seekable) {
            StorySlider(progress, onSeek, Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f).height(TOUCH_HEIGHT), contentAlignment = Alignment.Center) { StoryTrack(timeline, 0f, Modifier.padding(horizontal = HANDLE_WIDTH / 2)) }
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
private fun StorySlider(progress: BriefingProgress, onSeek: (Long) -> Unit, modifier: Modifier) {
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
        track = { StoryTrack(progress.timeline, it.value) },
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
private fun StoryTrack(timeline: BriefingTimeline, share: Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val piece = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(TRACK_HEIGHT)) {
        val draw: DrawScope.() -> Unit = { drawPieces(timeline, share, piece, scheme.outline, scheme.tertiary) }
        if (layoutDirection == LayoutDirection.Rtl) scale(-1f, 1f, block = draw) else draw()
    }
}

private fun DrawScope.drawPieces(timeline: BriefingTimeline, share: Float, piece: Path, rest: Color, heard: Color) {
    val pieces = timeline.storyCount.coerceAtLeast(1)
    val half = PIECE_GAP.toPx() / 2
    val outer = CornerRadius(5.dp.toPx())
    val inner = CornerRadius(3.dp.toPx())
    val filled = share * size.width
    var left = 0f
    for (story in 0 until pieces) {
        val right = if (story == pieces - 1) size.width else left + timeline.shareOf(story) * size.width
        val first = if (story == 0) outer else inner
        val last = if (story == pieces - 1) outer else inner
        val start = if (story == 0) left else left + half
        val end = (if (story == pieces - 1) right else right - half).coerceAtLeast(start)
        val (from, to) = besideHandle(start, end, filled)
        piece.rewind()
        piece.addRoundRect(RoundRect(Rect(from, 0f, to, size.height), topLeft = first, topRight = last, bottomRight = last, bottomLeft = first))
        drawPath(piece, rest)
        if (filled > from) clipPath(piece) { drawRect(heard, size = size.copy(width = filled)) }
        left = right
    }
}

/** What shows of a piece with the handle at [filled]: beside it, an end too short to read as part of the bar is left out. */
private fun DrawScope.besideHandle(start: Float, end: Float, filled: Float): Pair<Float, Float> {
    val handle = HANDLE_WIDTH.toPx() / 2
    val sliver = TRACK_HEIGHT.toPx() / 2
    val from = if (filled > start && filled - handle - start < sliver) minOf(filled, end) else start
    val to = if (filled < end && end - filled - handle < sliver) maxOf(filled, from) else end
    return from to to
}

internal const val BRIEFING_SEEKBAR_TAG = "briefingSeekbar"

private val TOUCH_HEIGHT = 48.dp
private val TRACK_HEIGHT = 10.dp

/** The slider starts half a handle in from its edge, which the page's margin takes back. */
private val HANDLE_WIDTH = 11.dp
private val PIECE_GAP = 4.dp
