package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.formatTime
import cx.aswin.boxlore.feature.player.v2.logic.chapterFractions
import cx.aswin.boxlore.feature.player.v2.logic.playbackFraction
import cx.aswin.boxlore.feature.player.v2.logic.seekPosition
import cx.aswin.boxlore.feature.player.v2.seekbarGestures
import kotlin.math.PI
import kotlin.math.sin

/** Where the episode is, and where a finger on the bar or the wheel is about to take it. Shared by one player's bar, times, chapter and wheel. */
@Stable
internal class PlayerScrub(val position: State<Long>, val buffered: State<Long>, private val durationMs: Long) {
    /** The moment under the finger while it drags; null otherwise. */
    var previewMs by mutableStateOf<Long?>(null)
        private set

    /** Where the drag began, to say how far it has come. */
    var fromMs by mutableLongStateOf(0L)
        private set

    val shownMs: Long get() = previewMs ?: position.value
    val fraction: Float get() = playbackFraction(shownMs, durationMs)
    val bufferedFraction: Float get() = playbackFraction(buffered.value, durationMs)

    fun previewFraction(fraction: Float?) = preview(fraction?.let { seekPosition(it, durationMs) })

    /** Points at [target], or lets go with null. */
    fun preview(target: Long?) {
        if (previewMs == null && target != null) fromMs = position.value
        previewMs = target
    }
}

@Composable
internal fun rememberPlayerScrub(model: PlayerStyleModel): PlayerScrub {
    val position = model.flows.position.collectAsStateWithLifecycle(initialValue = model.state.position)
    val buffered = model.flows.bufferedPosition.collectAsStateWithLifecycle(initialValue = 0L)
    return remember(position, buffered, model.state.duration, model.episode.id) { PlayerScrub(position, buffered, model.state.duration) }
}

/** Time runs left to right in every language, and Back stays left of Forward, as on other players. */
@Composable
internal fun MediaDirection(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** A wavy bar's proportions: [Regular], or Headline's [Bold]. */
internal data class WaveSpec(val height: Dp, val stroke: Dp, val amplitude: Dp, val wavelength: Dp, val handleWidth: Dp, val handleHeight: Dp) {
    companion object {
        val Regular = WaveSpec(44.dp, 6.dp, 3.5.dp, 40.dp, 6.dp, 32.dp)
        val Bold = WaveSpec(56.dp, 12.dp, 7.dp, 68.dp, 10.dp, 44.dp)
    }
}

/** The bar's colours; [ground] is the solid colour behind it, which the gaps show. */
internal data class WaveColors(val played: Color, val rest: Color, val buffered: Color, val ground: Color)

internal fun waveColors(colors: ColorScheme) = WaveColors(
    played = colors.primary,
    rest = colors.outlineVariant,
    buffered = androidx.compose.ui.graphics.lerp(colors.outlineVariant, colors.primary, 0.3f),
    ground = colors.surface,
)

/**
 * The played part waves while the episode plays and lies flat otherwise; gaps mark the chapters. Tap
 * or drag anywhere on it to move. With an unknown length it stays empty and takes no touches. The
 * episode starts [lead] in, and the played part runs up to there from the bar's own edge.
 */
@Composable
internal fun WaveProgress(
    model: PlayerStyleModel,
    scrub: PlayerScrub,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    spec: WaveSpec = WaveSpec.Regular,
    colors: WaveColors = waveColors(model.colors),
    lead: Dp = 0.dp,
) {
    val durationMs = model.state.duration
    val dragging = scrub.previewMs != null
    val amplitude by animateFloatAsState(if (model.isMoving && !dragging) 1f else 0f, tween(450), label = "waveAmplitude")
    val handleStretch by animateFloatAsState(if (dragging) 1.22f else 1f, spring(0.7f, 500f), label = "waveHandle")
    val turn = rememberTurn(model.isMoving && !dragging, WAVE_PERIOD_MS)
    val chapters = remember(model.state.currentChapters, durationMs) { chapterFractions(model.state.currentChapters, durationMs) }
    val wave = remember { Path() }
    MediaDirection {
        Box(modifier.fillMaxWidth().height(spec.height)) {
            Canvas(Modifier.fillMaxSize()) {
                if (size.width <= lead.toPx()) return@Canvas
                drawWaveBar(WaveBar(spec, colors, scrub.fraction, scrub.bufferedFraction, amplitude, turn.floatValue, handleStretch, chapters, lead), wave)
            }
            Box(Modifier.fillMaxSize().padding(start = lead).playerSeekBar(durationMs, scrub, onSeek))
        }
    }
}

private const val WAVE_PERIOD_MS = 1_500

private class WaveBar(
    val spec: WaveSpec,
    val colors: WaveColors,
    val fraction: Float,
    val buffered: Float,
    val amplitude: Float,
    val turnDegrees: Float,
    val handleStretch: Float,
    val chapters: List<Float>,
    val lead: Dp,
)

/** Where a share of the episode falls along the bar. */
private fun DrawScope.along(bar: WaveBar, fraction: Float): Float = bar.lead.toPx().let { it + (size.width - it) * fraction }

private fun DrawScope.drawWaveBar(bar: WaveBar, wave: Path) {
    val spec = bar.spec
    val stroke = spec.stroke.toPx()
    val middle = size.height / 2f
    val handleWidth = spec.handleWidth.toPx()
    val first = along(bar, 0f) + handleWidth / 2f
    val handleX = along(bar, bar.fraction).coerceIn(first, (size.width - handleWidth / 2f).coerceAtLeast(first))
    val gap = handleWidth / 2f + HANDLE_GAP.toPx()
    drawRest(bar, handleX + gap, middle, stroke)
    val end = handleX - gap
    // With a lead the wave comes in from beyond the edge; without one it starts inside the bar.
    val start = if (bar.lead > 0.dp) -stroke / 2f else stroke / 2f
    if (end > start) {
        val wavelength = spec.wavelength.toPx()
        // Early in an episode the played part is too short to show a wave: it lies flat, and rises as it grows.
        val swing = spec.amplitude.toPx() * bar.amplitude * ((end - along(bar, 0f)) / wavelength).coerceIn(0f, 1f)
        val phase = -bar.turnDegrees / 180f * PI.toFloat()
        wave.rewind()
        var x = start
        wave.moveTo(x, middle + swing * sin(phase))
        while (x < end) {
            x = (x + WAVE_STEP).coerceAtMost(end)
            wave.lineTo(x, middle + swing * sin(phase + (x - start) / wavelength * 2f * PI.toFloat()))
        }
        drawPath(wave, bar.colors.played, style = Stroke(stroke, cap = StrokeCap.Round))
        drawChapterGaps(bar, 0f, end, middle, stroke + spec.amplitude.toPx() * 2f + 2f)
    }
    val handleHeight = (spec.handleHeight.toPx() * bar.handleStretch).coerceAtMost(size.height)
    drawRoundRect(bar.colors.played, Offset(handleX - handleWidth / 2f, middle - handleHeight / 2f), Size(handleWidth, handleHeight), CornerRadius(handleWidth / 2f))
}

private fun DrawScope.drawRest(bar: WaveBar, from: Float, middle: Float, stroke: Float) {
    val start = from + stroke / 2f
    val end = size.width - stroke / 2f
    if (start >= end) return
    drawLine(bar.colors.rest, Offset(start, middle), Offset(end, middle), stroke, StrokeCap.Round)
    val loaded = along(bar, bar.buffered).coerceAtMost(end)
    if (loaded > start) drawLine(bar.colors.buffered, Offset(start, middle), Offset(loaded, middle), stroke, StrokeCap.Round)
    drawChapterGaps(bar, from, size.width, middle, stroke + 2f)
}

private fun DrawScope.drawChapterGaps(bar: WaveBar, from: Float, to: Float, middle: Float, height: Float) {
    val width = CHAPTER_GAP.toPx()
    // A crowd of chapters would chop the bar to bits; there the chapter's name says enough.
    if (bar.chapters.size > MAX_CHAPTER_MARKS) return
    bar.chapters.forEach { fraction ->
        val x = along(bar, fraction)
        if (x - width > from && x + width < to) drawRect(bar.colors.ground, Offset(x - width / 2f, middle - height / 2f), Size(width, height))
    }
}

private val HANDLE_GAP = 5.dp
private val CHAPTER_GAP = 4.dp
private const val WAVE_STEP = 3f
internal const val MAX_CHAPTER_MARKS = 24

/** What makes any bar the player's position control: touches, and the same action for screen readers. */
@Composable
internal fun Modifier.playerSeekBar(durationMs: Long, scrub: PlayerScrub, onSeek: (Long) -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    // The gesture outlives an episode change; these always reach the episode on screen.
    val shown by rememberUpdatedState(scrub)
    val seek by rememberUpdatedState(onSeek)
    // Turning the phone mid-drag takes this bar away; the next one shows the real position.
    DisposableEffect(Unit) { onDispose { shown.preview(null) } }
    return playerPosition(durationMs, scrub, onSeek).seekbarGestures(durationMs, haptics, { shown.previewFraction(it) }, { seek(it) })
}

/** The position as screen readers see it, on a bar or a wheel: where it is, and an action to move it. */
@Composable
internal fun Modifier.playerPosition(durationMs: Long, scrub: PlayerScrub, onSeek: (Long) -> Unit): Modifier {
    val description = stringResource(R.string.player_seek)
    return semantics {
        contentDescription = description
        progressBarRangeInfo = ProgressBarRangeInfo(scrub.fraction, 0f..1f)
        stateDescription = formatTime(scrub.shownMs)
        setProgress { fraction ->
            if (durationMs <= 0L) return@setProgress false
            onSeek(seekPosition(fraction, durationMs))
            true
        }
    }
}

/** Time played on the left, time left on the right (a tap shows the full length), and [middle] between them. */
@Composable
internal fun ProgressTimes(
    model: PlayerStyleModel,
    scrub: PlayerScrub,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    color: Color = model.colors.onSurfaceVariant,
    middle: @Composable RowScope.() -> Unit = {},
) {
    val dragging = scrub.previewMs != null
    CappedText(MOST_TIME_SCALE) {
        MediaDirection {
            Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                val numbers = style.copy(fontFeatureSettings = "tnum", fontWeight = GoogleSansWeight.semiBold)
                Text(formatTime(scrub.shownMs), Modifier.widthIn(min = 44.dp), color = if (dragging) model.colors.primary else color, style = numbers, maxLines = 1, softWrap = false)
                Row(Modifier.weight(1f).padding(horizontal = 8.dp), Arrangement.Center, Alignment.CenterVertically) { middle() }
                TimeLeft(model, scrub, numbers, color)
            }
        }
    }
}

/** The times share one row with the chapter, or a bar with its handle, so they stop growing here. */
internal const val MOST_TIME_SCALE = 1.5f

@Composable
private fun TimeLeft(model: PlayerStyleModel, scrub: PlayerScrub, style: TextStyle, color: Color) {
    val duration = model.state.duration
    var showTotal by model.showTotalDuration
    val label = when {
        duration <= 0L -> stringResource(R.string.minimal_unknown_duration)
        showTotal -> formatTime(duration)
        else -> "-" + formatTime((duration - scrub.shownMs).coerceAtLeast(0L))
    }
    Text(
        label,
        Modifier.widthIn(min = 44.dp)
            .fillMaxHeight()
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = duration > 0L) { showTotal = !showTotal }
            .wrapContentHeight(),
        color = color,
        style = style,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
    )
}

/** A wavy bar over its times, with the chapter playing now between them when the episode has chapters. */
@Composable
internal fun WaveProgressWithTimes(model: PlayerStyleModel, scrub: PlayerScrub, actions: PlayerStyleActions, modifier: Modifier = Modifier, colors: WaveColors = waveColors(model.colors)) {
    Column(modifier) {
        WaveProgress(model, scrub, actions.onSeek, colors = colors)
        ProgressTimes(model, scrub, Modifier.weight(1f)) {
            if (model.hasChapters || model.chaptersLoading) ChapterChip(model, scrub, actions.onChapters)
        }
    }
}
