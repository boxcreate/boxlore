package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.max

/** The edge of the shape filling up as its episode plays, from the top middle and clockwise. It turns [over] with the shape. */
@Composable
internal fun LoreRing(scene: LoreScene, alpha: () -> Float, over: () -> Float, played: () -> Float, modifier: Modifier = Modifier) {
    val measured = remember(scene) {
        val stroke = scene.side * RING_STROKE
        val reach = scene.side / 2f - stroke / 2f
        val outline = Path().apply {
            scene.look.outline.edge.forEachIndexed { index, point ->
                val x = scene.centre.x + point.x * reach
                val y = scene.centre.y + point.y * reach
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        PathMeasure().apply { setPath(outline, forceClosed = true) } to stroke
    }
    val part = remember { Path() }
    Canvas(
        modifier.fillMaxSize().graphicsLayer {
            this.alpha = alpha()
            scaleY = loreTilt(over())
            if (size.height > 0f) transformOrigin = TransformOrigin(0.5f, scene.centre.y / size.height)
        },
    ) {
        val (outline, stroke) = measured
        val style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val share = played().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
        // Round ends reach past their line, so the gap between the two parts is measured from there.
        val gap = stroke * 2f / max(1f, outline.length)
        if (share + gap < 1f - gap) {
            part.rewind()
            outline.getSegment((share + gap) * outline.length, (1f - gap) * outline.length, part, startWithMoveTo = true)
            drawPath(part, scene.palette.track, style = style)
        }
        if (share > 0f) {
            part.rewind()
            outline.getSegment(0f, share * outline.length, part, startWithMoveTo = true)
            drawPath(part, scene.palette.ink, style = style)
        }
    }
}

/** 0 to 1 as the ring appears. There from the start for a page opened on the episode that is playing. */
@Composable
internal fun rememberLoreRing(key: String, shown: Boolean): Animatable<Float, AnimationVector1D> {
    val first = remember { ShownOnce() }
    val ring = remember(key) { Animatable(if (shown && !first.before) 1f else 0f).also { first.before = true } }
    LaunchedEffect(ring, shown) { ring.animateTo(if (shown) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
    return ring
}

/** Remembers that something has been on screen before, so only later arrivals animate in. */
internal class ShownOnce(var before: Boolean = false)

private const val RING_STROKE = 0.025f
