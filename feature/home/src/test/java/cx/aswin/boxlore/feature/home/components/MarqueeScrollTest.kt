package cx.aswin.boxlore.feature.home.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Marquee scrolls with Home as one piece: its words fade under the top bar, and the cover stays in view. */
class MarqueeScrollTest {
    @Test fun `words draw as they are until they reach the top bar`() {
        // A 100px bar; the words start 120px down the hero.
        assertNull("at rest", marqueeFadeUnderBar(barBottom = 100f, scroll = 0, top = 120f, fade = 50f))
        assertNull("still below the bar", marqueeFadeUnderBar(barBottom = 100f, scroll = 15, top = 120f, fade = 50f))
        assertNull("the hero has scrolled away", marqueeFadeUnderBar(barBottom = 100f, scroll = Int.MAX_VALUE, top = 120f, fade = 50f))
    }

    @Test fun `words fade over the stretch just above the bar's foot as they slide under it`() {
        // Scrolled 80px: the bar's foot is 60px into the words, so they are clear above 10px and whole below 60px.
        assertEquals(10f to 60f, marqueeFadeUnderBar(barBottom = 100f, scroll = 80, top = 120f, fade = 50f))
        // The band moves down the words at the scroll's pace, so the fade stays fixed under the bar on screen.
        assertEquals(30f to 80f, marqueeFadeUnderBar(barBottom = 100f, scroll = 100, top = 120f, fade = 50f))
    }

    @Test fun `every fade eases in and out, so neither end shows as a line`() {
        val fade = marqueeEasedFade(0f, 1f, 0f, 1f)
        assertEquals(0f to 0f, fade.first())
        assertEquals(1f to 1f, fade.last())
        val alphas = fade.map { it.second }
        assertEquals("never goes back", alphas.sorted(), alphas)
        val step = 1f / (fade.size - 1)
        assertTrue("starts gentler than a straight ramp", alphas[1] < step)
        assertTrue("settles gentler than a straight ramp", 1f - alphas[alphas.size - 2] < step)
    }
}
