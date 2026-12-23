package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LoreLookTest {
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun `every word's text stays readable in light, dark and true black`() {
        for (look in LoreLook.entries) {
            for (colors in listOf(look.palette(dark = false), look.palette(dark = true), look.palette(dark = true, pureBlack = true))) {
                assertTrue(contrast(colors.ink, colors.ground) >= 4.5f, "$look page text")
                assertTrue(contrast(colors.ink, colors.soft) >= 4.5f, "$look quiet buttons")
                assertTrue(contrast(colors.onShape, colors.shape) >= 4.5f, "$look question")
                assertTrue(contrast(colors.word, colors.shape) >= 3f, "$look big word")
                assertTrue(contrast(colors.onAnswer, colors.answer) >= 4.5f, "$look hint")
                val bar = colors.navigationColors(lightColorScheme())
                assertTrue(contrast(bar.onSurfaceVariant, bar.surfaceContainerHigh) >= 4.5f, "$look navigation labels")
                assertTrue(contrast(bar.onPrimary, bar.primary) >= 4.5f, "$look selected tab")
                // The sheen over the Lore tab lightens it by up to a fifth.
                assertTrue(contrast(bar.onPrimaryContainer, lerp(bar.primaryContainer, bar.onPrimaryContainer, 0.2f)) >= 3f, "$look Lore tab")
            }
        }
    }

    @Test
    fun `the first word picks the look and the rest keeps the whole question`() {
        assertEquals(LoreLook.Why, LoreSlide.of("1", "Why were twins separated?").look)
        assertEquals(LoreLook.Is, LoreSlide.of("1", "  is it?").look)
        assertEquals(LoreLook.Other, LoreSlide.of("1", "Shouldn’t we ask?").look)
        assertEquals(LoreLook.Other, LoreSlide.of("1", "Trouble sleeping?").look)
        val slide = LoreSlide.of("1", " How  did\nit end? ")
        assertEquals("How" to "did it end?", slide.word to slide.rest)
        assertEquals("Why?", LoreSlide.of("1", "Why?").sentence)
        assertEquals("", LoreSlide.of("1", "").sentence)
    }

    @Test
    fun `every shape has room for words`() {
        for (look in LoreLook.entries) {
            val outline = look.outline
            assertTrue(outline.holds(0.5f, -0.35f, 0.35f), "$look holds a block of text")
        }
    }
}
