package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkTonesTest {
    @Test fun `every pair stays readable whatever colour the tones start from`() {
        val sources = (0 until 360 step 15).map { Color.hsv(it.toFloat(), 0.9f, 0.8f) } + listOf(Color.White, Color.Black, Color.Gray, Color(0xFFFFEB3B))
        val all = sources.flatMap { listOf(ArtworkTones.fromColor(it, dark = false), ArtworkTones.fromColor(it, dark = true)) } + ArtworkTones.Dark
        val failures = all.flatMap { tones ->
            listOf(
                "content/field" to contrast(tones.content, tones.field),
                "content/raised" to contrast(tones.content, tones.raised),
                "soft/field" to contrast(tones.softContent, tones.field),
                "soft/raised" to contrast(tones.softContent, tones.raised),
                "accent" to contrast(tones.onAccent, tones.accent),
                "tertiary" to contrast(tones.onTertiary, tones.tertiary),
                "track" to contrast(tones.onTrack, tones.track),
                "fill" to contrast(tones.onTrack, tones.fill),
            ).filter { it.second < 4.5f }.map { "$it in $tones" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun `light theme cards are bright, dark theme cards deep, and colourless covers warm rather than black`() {
        val light = ArtworkTones.fromColor(Color(0xFF00796B), dark = false)
        val dark = ArtworkTones.fromColor(Color(0xFF00796B), dark = true)
        assertTrue(light.field.luminance() > 0.6f && dark.field.luminance() < 0.1f)
        val sand = ArtworkTones.fromColor(Color.Gray, dark = false)
        assertTrue(sand.field.luminance() > 0.6f && sand.field.red > sand.field.blue)
        assertEquals("an unread cover uses the same sand", sand, ArtworkTones.fromPalette(null, dark = false))
        assertNotEquals(light.field, light.tertiary)
    }

    @Test fun `between runs from one set of tones to the other`() {
        val start = ArtworkTones.Dark
        val stop = ArtworkTones.fromColor(Color.Red, dark = false)
        assertEquals(start.field, ArtworkTones.between(start, stop, 0f).field)
        assertEquals(stop.field, ArtworkTones.between(start, stop, 1f).field)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }
}
