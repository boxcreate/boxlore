package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ExpressivePlayerColorSchemeTest {
    private fun scheme(palette: ArtworkPalette, dark: Boolean, style: String, accent: Color? = null) = expressivePlayerColorScheme(artworkPlayerColorScheme(palette, dark, style), accent, dark)

    /** What these players write on, beyond the shared pairs: cards, buttons, accents, and the time while it is dragged. */
    private fun ownPairs(scheme: ColorScheme) = with(scheme) {
        listOf(surfaceContainerLow, surfaceContainerHigh, surfaceContainerHighest).map { onSurface to it } +
            listOf(onSurfaceVariant to surfaceContainerLow, onTertiaryContainer to tertiaryContainer, primary to surface)
    }

    @Test
    fun `text and buttons read on the page, on Headline's strong page and on Stack's card, for any cover, mode and pure style`() {
        val failures = ArtworkSchemeFixtures.palettes.flatMap { palette ->
            ArtworkSchemeFixtures.styles.flatMap { (dark, style) ->
                val page = scheme(palette, dark, style)
                listOf("page" to page, "strong" to page.onStrongGround(dark), "card" to page.onPrimaryContainerGround()).flatMap { (ground, colors) ->
                    val label = "$ground palette=$palette dark=$dark style=$style"
                    // Shape board writes the length in the quieter ink on a button's colour.
                    val quiet = listOf(colors.onSurfaceVariant to colors.surfaceContainerHigh).filter { ground == "page" }
                    ArtworkSchemeFixtures.unreadable(colors, 4.5f, label) + (ownPairs(colors) + quiet).filter { (ink, on) -> artworkContrast(ink, on) < 4.5f }.map { (ink, on) -> "$label $ink on $on: ${artworkContrast(ink, on)}" }
                }
            }
        }
        assertTrue("${failures.size}\n" + failures.take(20).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `a queued card's text reads in any show's colour, and neighbours of one show differ`() {
        ArtworkSchemeFixtures.palettes.forEach { palette ->
            listOf(false, true).forEach { dark ->
                val pair = listOf(false, true).map { artworkCardColors(Color(palette.seed), dark, alternate = it) }
                pair.forEach { assertTrue("$palette dark=$dark", artworkContrast(it.ink, it.ground) >= 4.5f) }
                assertNotEquals(pair[0].ground, pair[1].ground)
            }
        }
    }

    @Test
    fun `accents take the cover's second colour, or a neighbouring hue without one`() {
        val blue = ArtworkPalette(seed = ArtworkSchemeFixtures.hct(250.0, 50.0, 45.0), average = 0)
        fun accentHue(accent: Color?) = Hct.fromInt(scheme(blue, false, SurfaceStyles.STANDARD, accent).tertiaryContainer.toArgb()).hue
        assertTrue(hueDistance(accentHue(Color(ArtworkSchemeFixtures.hct(90.0, 70.0, 80.0))), 90.0) < 20.0)
        assertTrue(hueDistance(accentHue(null), 250.0) > 30.0)
    }

    @Test
    fun `pure black and white pages stay pure`() {
        val red = ArtworkPalette(seed = ArtworkSchemeFixtures.hct(20.0, 70.0, 45.0), average = 0)
        assertEquals(Color.Black, scheme(red, true, SurfaceStyles.AMOLED).surface)
        assertEquals(Color.White, scheme(red, false, SurfaceStyles.PURE_WHITE).surface)
    }
}
