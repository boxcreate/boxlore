package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * One sign that bends between play and pause: the triangle is cut down the middle and each half
 * becomes a bar. [playing] is 0 for the play triangle and 1 for the pause bars, read while drawing.
 */
@Composable
fun BriefingPlayPauseIcon(playing: () -> Float, modifier: Modifier = Modifier, size: Dp = 26.dp, tint: Color = LocalContentColor.current) {
    val path = remember { Path() }
    Canvas(modifier.size(size)) {
        val bend = playing()
        path.rewind()
        path.addBent(PlayLeft, PauseLeft, bend, this.size.width / ICON_GRID)
        path.addBent(PlayRight, PauseRight, bend, this.size.width / ICON_GRID)
        drawPath(path, tint)
    }
}

private fun Path.addBent(from: List<Offset>, to: List<Offset>, bend: Float, scale: Float) {
    from.indices.forEach { index ->
        val x = (from[index].x + (to[index].x - from[index].x) * bend) * scale
        val y = (from[index].y + (to[index].y - from[index].y) * bend) * scale
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private const val ICON_GRID = 24f

/** Points along each quarter of a half: the same count on both signs, so each point has one to move to. */
private const val QUARTER = 6

/** Where the triangle is cut, and its top and bottom edge there. */
private const val CUT_X = 12.6f
private const val CUT_TOP = 7.92f
private const val CUT_BOTTOM = 16.08f

// The rounded play triangle from Material's icon set, split at CUT_X. The halves overlap a hair so no seam shows.
private val PlayLeft: List<Offset> =
    curve(Offset(8f, 6.82f), Offset(8f, 6.03f), Offset(8.87f, 5.55f), Offset(9.54f, 5.98f)) +
        List(QUARTER) { Offset(CUT_X + 0.12f, CUT_TOP) } +
        List(QUARTER) { Offset(CUT_X + 0.12f, CUT_BOTTOM) } +
        curve(Offset(9.54f, 18.02f), Offset(8.87f, 18.45f), Offset(8f, 17.97f), Offset(8f, 17.18f))

private val PlayRight: List<Offset> =
    List(QUARTER) { Offset(CUT_X, CUT_TOP) } +
        curve(TipTop, TipUpper, TipLower, TipBottom, 0f, 0.5f) +
        curve(TipTop, TipUpper, TipLower, TipBottom, 0.5f, 1f) +
        List(QUARTER) { Offset(CUT_X, CUT_BOTTOM) }

private val TipTop get() = Offset(17.68f, 11.15f)
private val TipUpper get() = Offset(18.3f, 11.55f)
private val TipLower get() = Offset(18.3f, 12.45f)
private val TipBottom get() = Offset(17.68f, 12.84f)

private val PauseLeft: List<Offset> = bar(6f)
private val PauseRight: List<Offset> = bar(14f)

/** A 4 by 14 bar with round ends, from its top left corner clockwise. */
private fun bar(left: Float): List<Offset> =
    arc(left + 2, 7f, 180f) + arc(left + 2, 7f, 270f) + arc(left + 2, 17f, 0f) + arc(left + 2, 17f, 90f)

private fun arc(centerX: Float, centerY: Float, startDegrees: Float): List<Offset> = List(QUARTER) { index ->
    val angle = (startDegrees + 90f * index / (QUARTER - 1)) * PI.toFloat() / 180f
    Offset(centerX + 2 * cos(angle), centerY + 2 * sin(angle))
}

private fun curve(start: Offset, first: Offset, second: Offset, end: Offset, from: Float = 0f, to: Float = 1f): List<Offset> = List(QUARTER) { index ->
    val t = from + (to - from) * index / (QUARTER - 1)
    val u = 1 - t
    start * (u * u * u) + first * (3 * u * u * t) + second * (3 * u * t * t) + end * (t * t * t)
}
