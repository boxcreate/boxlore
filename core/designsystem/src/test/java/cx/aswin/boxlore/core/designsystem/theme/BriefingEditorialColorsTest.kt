package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import cx.aswin.boxlore.core.designsystem.briefing.briefingEditionColors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BriefingEditorialColorsTest {
    @Test fun `every edition keeps readable ink and visible progress, the same in both themes`() {
        listOf("global", "us", "gb", "in").forEach { region ->
            val edition = briefingEditionColors(ClassicBrandColors.light, region)
            assertEquals(edition.surface, briefingEditionColors(ClassicBrandColors.dark, region).surface)
            listOf(edition.surface, edition.surfaceContainer).forEach { paper ->
                listOf(edition.onSurface, edition.onSurfaceVariant, edition.primary, edition.tertiary, edition.error).forEach { ink ->
                    assertTrue(contrast(paper, ink) >= 4.5f, "$region: text on its page")
                }
            }
            assertTrue(contrast(edition.primary, edition.onPrimary) >= 4.5f, "$region: buttons")
            assertTrue(contrast(edition.tertiary, edition.onTertiary) >= 4.5f, "$region: the date and the playing story")
            assertTrue(contrast(edition.outline, edition.tertiary) >= 2f, "$region: the heard part of the line")
        }
        assertNotEquals(briefingEditionColors(ClassicBrandColors.light, "global").surface, briefingEditionColors(ClassicBrandColors.light, "in").surface)
    }

    private fun contrast(one: Color, other: Color): Float =
        (maxOf(one.luminance(), other.luminance()) + 0.05f) / (minOf(one.luminance(), other.luminance()) + 0.05f)
}
