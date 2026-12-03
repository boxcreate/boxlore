package cx.aswin.boxlore.wear.ui.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScreenFitTest {
    @Test
    fun `the design size and larger watches are never scaled`() {
        assertEquals(1f, ScreenFit.scale(225))
        assertEquals(1f, ScreenFit.scale(227))
        assertEquals(1f, ScreenFit.scale(240))
        assertFalse(ScreenFit.isCompact(ScreenFit.scale(227)))
    }

    @Test
    fun `a small round watch is scaled down and treated as compact`() {
        val scale = ScreenFit.scale(192)

        assertEquals(192f / 225f, scale, 0.0001f)
        assertTrue(ScreenFit.isCompact(scale))
    }

    @Test
    fun `a slightly smaller watch scales without dropping anything`() {
        val scale = ScreenFit.scale(213)

        assertTrue(scale < 1f)
        assertFalse(ScreenFit.isCompact(scale))
    }

    @Test
    fun `tiny screens stop shrinking at the smallest scale`() {
        assertEquals(ScreenFit.SMALLEST, ScreenFit.scale(120))
    }

    @Test
    fun `a pill near the bottom of a round screen stays inside the circle`() {
        val diameter = 192f
        val gap = 23f
        val height = 26f
        val margin = 4f
        val width = RoundEdge.pillWidth(diameter, gap, height, margin)

        // The far edge of each rounded end, measured from the centre of the screen, keeps the margin.
        val end = height / 2
        val endCentreX = width / 2 - end
        val endCentreY = diameter / 2 - gap - end
        val farthest = kotlin.math.sqrt(endCentreX * endCentreX + endCentreY * endCentreY) + end
        assertEquals(diameter / 2 - margin, farthest, 0.01f)
    }

    @Test
    fun `lifting the pill away from the edge widens it, and a wider margin narrows it`() {
        val low = RoundEdge.pillWidth(diameter = 192f, bottomGap = 23f, height = 28f, margin = 4f)
        val lifted = RoundEdge.pillWidth(diameter = 192f, bottomGap = 33f, height = 28f, margin = 4f)
        val wideMargin = RoundEdge.pillWidth(diameter = 192f, bottomGap = 23f, height = 28f, margin = 10f)

        assertTrue(lifted > low)
        assertTrue(wideMargin < low)
    }

    @Test
    fun `no pill fits right at the edge`() {
        assertEquals(0f, RoundEdge.pillWidth(diameter = 192f, bottomGap = 0f, height = 26f, margin = 4f))
    }

    @Test
    fun `a screen that fits keeps its size, and one too tall shrinks to the room it has`() {
        assertEquals(1f, ShrinkRules.factor(content = 300, room = 320))
        assertEquals(1f, ShrinkRules.factor(content = 320, room = 320))
        assertEquals(0.8f, ShrinkRules.factor(content = 400, room = 320), 0.0001f)
    }
}
