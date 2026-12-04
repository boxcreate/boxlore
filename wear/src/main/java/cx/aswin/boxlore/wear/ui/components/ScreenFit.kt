package cx.aswin.boxlore.wear.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The screens are drawn for a 225dp watch. A smaller watch gets the same layout scaled down, and
 * below [COMPACT_BELOW] the screens also drop what no longer fits (a second title line, tile
 * labels). Nothing is ever scaled up.
 */
internal object ScreenFit {
    const val DESIGN_DP = 225f
    const val SMALLEST = 0.8f
    const val COMPACT_BELOW = 0.92f

    fun scale(screenDp: Int): Float = (screenDp / DESIGN_DP).coerceIn(SMALLEST, 1f)

    fun isCompact(scale: Float): Boolean = scale < COMPACT_BELOW
}

/** How much this watch's screen shrinks the 225dp design; 1 on a large watch. */
@Composable
internal fun rememberScreenScale(): Float {
    val configuration = LocalConfiguration.current
    return ScreenFit.scale(minOf(configuration.screenWidthDp, configuration.screenHeightDp))
}

internal fun Dp.fit(scale: Float): Dp = this * scale

/** How much room a round screen leaves near its edge. Every size is in one unit, such as pixels. */
internal object RoundEdge {
    /**
     * The widest pill of [height] that sits [bottomGap] above the bottom of a round screen of
     * [diameter] and keeps [margin] from the edge, or 0 when none fits. The pill's rounded ends are
     * what reach the curve first, so they decide its width.
     */
    fun pillWidth(diameter: Float, bottomGap: Float, height: Float, margin: Float): Float {
        val radius = diameter / 2
        val end = height / 2
        // The farthest the centre of either rounded end may sit from the centre of the screen.
        val reach = radius - end - margin
        // How far below the centre of the screen the centres of the rounded ends sit.
        val drop = radius - bottomGap - end
        if (reach <= 0f || abs(drop) >= reach) return 0f
        return 2 * (sqrt(reach * reach - drop * drop) + end)
    }
}

/** How much a fixed screen shrinks when its content is taller than the room it has. */
internal object ShrinkRules {
    /** 1 when [content] fits in [room], otherwise the share of its size that does. */
    fun factor(content: Int, room: Int): Float = if (content <= room || content <= 0) 1f else (room.toFloat() / content).coerceAtLeast(0f)
}

/**
 * Lays out [content] centred at its natural size. When it is taller than the screen less [reserve]
 * at the top and the bottom (where the time and the curve are), it is scaled down to fit, so a large
 * text size shrinks the screen a little instead of pushing it under the time or past the edge.
 */
@Composable
internal fun ShrinkToFit(reserve: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val child = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val room = constraints.maxHeight - 2 * reserve.roundToPx()
        val factor = ShrinkRules.factor(child.height, room)
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (constraints.maxWidth - child.width) / 2
            val y = (constraints.maxHeight - child.height) / 2
            child.placeWithLayer(x, y) {
                scaleX = factor
                scaleY = factor
                transformOrigin = TransformOrigin.Center
            }
        }
    }
}
