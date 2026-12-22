package cx.aswin.boxlore.feature.player.v2.styles

import androidx.graphics.shapes.RoundedPolygon
import kotlin.math.hypot
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

class StageShapesTest {
    @Test fun `the cover's corners stay on every stage shape at any turn`() {
        val corner = COVER_SHARE * (sqrt(2f) / 2f - COVER_ROUND * (sqrt(2f) - 1f))
        PlayerShapes.StageCycle.forEachIndexed { step, shape ->
            assertTrue("step $step", corner < shape.innerReach() * FRONT_SCALE)
        }
    }

    /** The distance from the middle to the shape's nearest edge. */
    private fun RoundedPolygon.innerReach(): Float = cubics.flatMap { curve ->
        (0..20).map { step ->
            val t = step / 20f
            val u = 1f - t
            val x = u * u * u * curve.anchor0X + 3 * u * u * t * curve.control0X + 3 * u * t * t * curve.control1X + t * t * t * curve.anchor1X
            val y = u * u * u * curve.anchor0Y + 3 * u * u * t * curve.control0Y + 3 * u * t * t * curve.control1Y + t * t * t * curve.anchor1Y
            hypot(x - centerX, y - centerY)
        }
    }.min()
}
