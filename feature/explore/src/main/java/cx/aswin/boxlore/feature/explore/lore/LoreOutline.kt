package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.TransformResult
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * One Material shape, centred on 0,0 with its longer side running from -1 to 1, and how far text can
 * reach inside it. [polygon] is the shape itself, for drawing and morphing.
 */
internal class LoreOutline(source: RoundedPolygon) {
    val polygon: RoundedPolygon = centred(source)

    /** The edge as points, clockwise from the top middle: where the playback ring starts. */
    val edge: List<Offset> = edgeFromTop(polygon.cubics)

    /** At each height, how far the shape runs both left and right of its middle; negative outside it. */
    private val reach = FloatArray(ROWS + 1) { row -> reachAt(-1f + 2f * row / ROWS) }

    /** How high and how low the bottom edge runs within [halfWidth] of the middle line. */
    fun bottomEdge(halfWidth: Float): ClosedFloatingPointRange<Float> {
        val below = edge.filter { it.y > 0f && abs(it.x) <= halfWidth }.map { it.y }
        return below.min()..below.max()
    }

    /** The largest circle around the middle that stays inside the shape. */
    val inner: Float = edge.minOf { it.getDistance() }

    /** How large the shape must be drawn for its top half to cover a page [halfWidth] each way. */
    fun reachToCover(halfWidth: Float): Float {
        val middle = (ROWS * COVER_FROM).toInt()..(ROWS * COVER_TO).toInt()
        return halfWidth / middle.minOf { reach[it] }
    }

    /**
     * Whether a box centred on the shape's middle line, [halfWidth] wide each way and running from
     * [top] to [bottom], is wholly inside the shape. Every row the box touches counts, so a notch in
     * the edge can't slip between two checks.
     */
    fun holds(halfWidth: Float, top: Float, bottom: Float): Boolean {
        if (top < -1f || bottom > 1f) return false
        val first = floor((top + 1f) * ROWS / 2f).toInt().coerceIn(0, ROWS)
        val last = ceil((bottom + 1f) * ROWS / 2f).toInt().coerceIn(0, ROWS)
        return (first..last).all { reach[it] >= halfWidth }
    }

    private fun reachAt(y: Float): Float {
        var left = Float.NEGATIVE_INFINITY
        var right = Float.POSITIVE_INFINITY
        var crossingsRight = 0
        for (i in edge.indices) {
            val a = edge[i]
            val b = edge[(i + 1) % edge.size]
            if ((a.y > y) == (b.y > y)) continue
            val x = a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x)
            if (x > 0f) {
                crossingsRight++
                right = min(right, x)
            } else {
                left = max(left, x)
            }
        }
        // An even number of edges to the right means the middle line is outside the shape here.
        return if (crossingsRight % 2 == 0) -1f else min(-left, right)
    }

    companion object {
        /** Rows across the shape: about one every 1.6dp on a phone. */
        private const val ROWS = 240
        private const val STEPS = 16

        /** The part of the shape that lies over the page's top, down to where its bottom edge starts to curve in. */
        private const val COVER_FROM = 0.36f
        private const val COVER_TO = 0.66f

        fun centred(source: RoundedPolygon): RoundedPolygon {
            val bounds = source.calculateBounds(approximate = false)
            val middleX = (bounds[0] + bounds[2]) / 2f
            val middleY = (bounds[1] + bounds[3]) / 2f
            val scale = 2f / max(bounds[2] - bounds[0], bounds[3] - bounds[1])
            return source.transformed { x, y -> TransformResult((x - middleX) * scale, (y - middleY) * scale) }
        }

        private fun edgeFromTop(cubics: List<Cubic>): List<Offset> {
            val points = cubics.flatMap { cubic -> List(STEPS) { cubic.pointAt(it / STEPS.toFloat()) } }
            val turn = points.indices.sumOf { i ->
                val a = points[i]
                val b = points[(i + 1) % points.size]
                (a.x * b.y - b.x * a.y).toDouble()
            }
            val clockwise = if (turn < 0) points.reversed() else points
            val start = clockwise.indices.filter { clockwise[it].y < 0f }.minBy { abs(clockwise[it].x) }
            return clockwise.drop(start) + clockwise.take(start)
        }

        private fun Cubic.pointAt(t: Float): Offset {
            val u = 1f - t
            val a = u * u * u
            val b = 3f * u * u * t
            val c = 3f * u * t * t
            val d = t * t * t
            return Offset(
                a * anchor0X + b * control0X + c * control1X + d * anchor1X,
                a * anchor0Y + b * control0Y + c * control1Y + d * anchor1Y,
            )
        }
    }
}

/** Where a shape sits on the page and how much it is stretched each way, in pixels. */
internal data class LoreSeat(val centre: Offset, val reachX: Float, val reachY: Float = reachX)

/** Redraws [path] as this morph at [amount] on [seat]. */
internal fun Morph.drawInto(path: Path, amount: Float, seat: LoreSeat) = path.retrace(asCubics(amount.coerceIn(0f, 1f)), seat)

/** Redraws [path] as this shape on [seat]. */
internal fun LoreOutline.drawInto(path: Path, seat: LoreSeat) = path.retrace(polygon.cubics, seat)

private fun Path.retrace(cubics: List<Cubic>, seat: LoreSeat) {
    rewind()
    fun x(value: Float) = seat.centre.x + value * seat.reachX

    fun y(value: Float) = seat.centre.y + value * seat.reachY
    cubics.forEachIndexed { index, cubic ->
        if (index == 0) moveTo(x(cubic.anchor0X), y(cubic.anchor0Y))
        cubicTo(x(cubic.control0X), y(cubic.control0Y), x(cubic.control1X), y(cubic.control1Y), x(cubic.anchor1X), y(cubic.anchor1Y))
    }
    close()
}

/** The outline as a Compose shape, for tap targets, ripples and the next question's button. */
internal data class LoreOutlineShape(private val look: LoreLook) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val reach = size.minDimension / 2f
        return Outline.Generic(Path().also { look.outline.drawInto(it, LoreSeat(Offset(size.width / 2f, size.height / 2f), reach)) })
    }
}

/** The shapes Lore's loading page moves through, holding each for a moment. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object LoreLoadingShapes {
    private val polygons = listOf(
        MaterialShapes.SoftBurst,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Pentagon,
        MaterialShapes.Pill,
        MaterialShapes.Sunny,
        MaterialShapes.Cookie4Sided,
        MaterialShapes.Oval,
    ).map(LoreOutline::centred)
    private val morphs = polygons.indices.map { Morph(polygons[it], polygons[(it + 1) % polygons.size]) }

    val count: Int = polygons.size

    /** [position] counts shapes: 1.5 is halfway from the second to the third. */
    fun drawInto(path: Path, position: Float, seat: LoreSeat) {
        val index = floor(position).toInt()
        val amount = ((position - index - HOLD) / (1f - HOLD)).coerceIn(0f, 1f)
        morphs[index % count].drawInto(path, loreEase(amount), seat)
    }

    private const val HOLD = 0.25f
}
