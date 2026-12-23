package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.formatTime
import cx.aswin.boxlore.feature.player.v2.logic.chapterFractions
import kotlin.math.roundToInt

/**
 * Shape board's bar: one solid block, filled up to now, with the times inside it and a dot for each
 * chapter along its foot.
 */
@Composable
internal fun BlockProgress(model: PlayerStyleModel, scrub: PlayerScrub, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val colors = model.colors
    val duration = model.state.duration
    val chapters = remember(model.state.currentChapters, duration) { chapterFractions(model.state.currentChapters, duration) }
    val handle by animateDpAsState(if (scrub.previewMs != null) 8.dp else 5.dp, label = "blockHandle")
    val fill = remember { Path() }
    MediaDirection {
        Box(modifier.fillMaxWidth().clip(RoundedCornerShape(percent = 50)).background(colors.surfaceContainerHigh).playerSeekBar(duration, scrub, onSeek)) {
            Canvas(Modifier.fillMaxSize()) {
                val end = size.width * scrub.fraction
                val round = 14.dp.toPx()
                // Early on, the fill is narrower than its handle; both grow in from the start.
                if (end > 1f) {
                    fill.rewind()
                    fill.addRoundRect(RoundRect(Rect(0f, 0f, end, size.height), CornerRadius.Zero, CornerRadius(round), CornerRadius(round), CornerRadius.Zero))
                    drawPath(fill, colors.primaryContainer)
                }
                val handleX = (end - 14.dp.toPx()).coerceAtLeast(14.dp.toPx())
                val handleHeight = size.height - 24.dp.toPx()
                drawRoundRect(colors.primary, Offset(handleX, (size.height - handleHeight) / 2f), Size(handle.toPx(), handleHeight), CornerRadius(handle.toPx() / 2f))
                if (chapters.size <= MAX_CHAPTER_MARKS) {
                    chapters.forEach { drawCircle(colors.onSurface.copy(alpha = 0.45f), 2.5.dp.toPx(), Offset(size.width * it, size.height - 7.dp.toPx())) }
                }
            }
            CappedText(MOST_TIME_SCALE) { BlockTimes(model, scrub) }
        }
    }
}

/** The times keep clear of the handle: each steps to its other side when the handle would cross it. */
@Composable
private fun BlockTimes(model: PlayerStyleModel, scrub: PlayerScrub) {
    val style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", fontWeight = GoogleSansWeight.semiBold)
    val duration = model.state.duration
    val total = if (duration > 0L) formatTime(duration) else stringResource(R.string.minimal_unknown_duration)
    Layout(
        content = {
            Text(formatTime(scrub.shownMs), color = model.colors.onSurface, style = style, maxLines = 1, softWrap = false)
            Text(total, color = model.colors.onSurfaceVariant, style = style, maxLines = 1, softWrap = false)
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val (played, length) = measurables.map { it.measure(loose) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val places = blockTimePlaces(constraints.maxWidth.toFloat(), scrub.fraction, played.width.toFloat(), length.width.toFloat(), BlockTimeSpace(22.dp.toPx(), 14.dp.toPx(), 12.dp.toPx()))
            played.place(places.first.roundToInt(), (constraints.maxHeight - played.height) / 2)
            length.place(places.second.roundToInt(), (constraints.maxHeight - length.height) / 2)
        }
    }
}

/** [edge]: the times' distance from the bar's ends; [handleInset]: the handle's from the fill's end; [clear]: around the handle. */
internal data class BlockTimeSpace(val edge: Float, val handleInset: Float, val clear: Float)

/** Where the played time and the length start on a bar [width] wide, so the handle never crosses either. */
internal fun blockTimePlaces(width: Float, fraction: Float, played: Float, length: Float, space: BlockTimeSpace): Pair<Float, Float> {
    val handle = (width * fraction - space.handleInset).coerceAtLeast(space.handleInset)
    val lengthAtEnd = width - space.edge - length
    // The length waits at the bar's end until the handle comes close, then moves in front of it.
    val lengthX = if (handle + space.clear <= lengthAtEnd) lengthAtEnd else handle - space.clear - length
    val playedX = if (space.edge + played + space.clear <= handle) space.edge else handle + space.clear + space.handleInset / 2f
    return playedX to lengthX
}
