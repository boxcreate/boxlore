package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** Where the arrows go: [away] from the shape's middle, up and, with [hasBack], down. */
@Immutable
internal data class LoreArrowSeat(val x: Float, val y: Float, val away: Float, val hasBack: Boolean) {
    companion object {
        /** Above and below a shape [side] wide, or beside it where the window is too short for that. */
        fun of(frame: LoreFrame, textScale: Float, side: Float, hasBack: Boolean): LoreArrowSeat {
            val beside = frame.arrowsBeside
            return LoreArrowSeat(
                x = if (beside) frame.centreX() + side / 2f + LoreFrame.ARROWS_BESIDE_WIDTH / 2f else frame.centreX(),
                y = frame.centreY(textScale),
                away = if (beside) BESIDE_GAP else side / 2f + LoreFrame.ARROW_ROOM / 2f,
                hasBack = hasBack,
            )
        }
    }
}

/**
 * The slow arrows above and below the shape that show it can be swiped. The lower one only appears
 * when there is a question to go back to. They fade as soon as a swipe starts, so they never cross
 * the stretching shape, and come back once the next question has settled.
 */
@Composable
internal fun LoreArrows(key: String, seat: LoreArrowSeat, color: Color, turn: () -> Float, visible: () -> Float) {
    // The first question's arrows are there from the start; later ones fade in after the turn.
    val shown = remember { ShownOnce() }
    val arrival = remember(key) { Animatable(if (shown.before) 0f else 1f).also { shown.before = true } }
    LaunchedEffect(arrival) { arrival.animateTo(1f, tween(ARRIVE_MS)) }
    // Starts and ends fully visible, so a phone with animations turned off shows still arrows.
    val loop = rememberInfiniteTransition(label = "LoreArrows")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(LOOP_MS, easing = LinearEasing)), label = "LoreArrowsLoop")
    val alpha = { arrival.value * visible() * (1f - abs(turn()) * FADE_RATE).coerceIn(0f, 1f) }
    LoreArrow(up = true, color, loop, alpha, turn, Modifier.arrowAt(seat.x, seat.y - seat.away).testTag(LORE_ARROW_UP_TAG))
    if (seat.hasBack) LoreArrow(up = false, color, loop, alpha, turn, Modifier.arrowAt(seat.x, seat.y + seat.away).testTag(LORE_ARROW_DOWN_TAG))
}

private fun Modifier.arrowAt(x: Float, y: Float): Modifier =
    offset((x - LoreFrame.ARROW_WIDTH / 2f).dp, (y - LoreFrame.ARROW_HEIGHT / 2f).dp).size(LoreFrame.ARROW_WIDTH.dp, LoreFrame.ARROW_HEIGHT.dp)

@Composable
private fun LoreArrow(up: Boolean, color: Color, loop: State<Float>, alpha: () -> Float, turn: () -> Float, modifier: Modifier) {
    val path = remember { Path() }
    Canvas(
        modifier.graphicsLayer {
            this.alpha = alpha()
            translationY = -turn() * SHIFT_DP.dp.toPx()
        },
    ) {
        val outward = if (up) -1f else 1f
        // The one nearer the shape leads, so the pair drifts away from it.
        drawChevron(path, color, outward, fromMiddle = -CHEVRON_GAP / 2f, phase = loop.value)
        drawChevron(path, color, outward, fromMiddle = CHEVRON_GAP / 2f, phase = loop.value - DELAY_SHARE)
    }
}

private fun DrawScope.drawChevron(path: Path, color: Color, outward: Float, fromMiddle: Float, phase: Float) {
    val wave = (1f + cos(phase * 2f * PI.toFloat())) / 2f
    val y = center.y + outward * (fromMiddle + lerp(-DRIFT_DP, DRIFT_DP, wave)).dp.toPx()
    val half = CHEVRON_WIDTH.dp.toPx() / 2f
    val rise = CHEVRON_HEIGHT.dp.toPx() / 2f
    path.rewind()
    path.moveTo(center.x - half, y - outward * rise)
    path.lineTo(center.x, y + outward * rise)
    path.lineTo(center.x + half, y - outward * rise)
    drawPath(path, color, alpha = lerp(FAINT, STRONG, wave), style = Stroke(STROKE.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

internal const val LORE_ARROW_UP_TAG = "lore_arrow_up"
internal const val LORE_ARROW_DOWN_TAG = "lore_arrow_down"

private const val ARRIVE_MS = 450
private const val LOOP_MS = 3_800
private const val DELAY_SHARE = 0.13f
private const val FADE_RATE = 5f
private const val SHIFT_DP = 22
private const val DRIFT_DP = 1.5f
private const val FAINT = 0.2f
private const val STRONG = 0.8f
private const val BESIDE_GAP = 22f
private const val CHEVRON_GAP = 10f
private const val CHEVRON_WIDTH = 27f
private const val CHEVRON_HEIGHT = 7.5f
private const val STROKE = 4.5f
