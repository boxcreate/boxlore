package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import cx.aswin.boxlore.core.designsystem.briefing.briefingEditionColors
import cx.aswin.boxlore.core.designsystem.briefing.briefingSheetColors
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BriefingEditorialColorsTest {
    @Test fun `every edition keeps readable ink and visible progress in both themes`() = everyEdition(::briefingEditionColors) { edition, name ->
        listOf(edition.surface, edition.surfaceContainer).forEach { paper ->
            listOf(edition.onSurface, edition.onSurfaceVariant, edition.primary, edition.tertiary, edition.error).forEach { ink ->
                assertTrue(contrast(paper, ink) >= 4.5f, "$name: text on its page")
            }
        }
        assertTrue(contrast(edition.primary, edition.onPrimary) >= 4.5f, "$name: buttons")
        assertTrue(contrast(edition.tertiary, edition.onTertiary) >= 4.5f, "$name: the date and the playing story")
        assertTrue(contrast(edition.outline, edition.tertiary) >= 2f, "$name: the heard part of the line")
    }

    @Test fun `every edition's menus and sheets stay readable in both themes`() = everyEdition(::briefingSheetColors) { sheet, name ->
        listOf(sheet.surfaceContainer, sheet.surfaceContainerHigh).forEach { paper ->
            listOf(sheet.onSurface, sheet.onSurfaceVariant, sheet.primary).forEach { ink ->
                assertTrue(contrast(paper, ink) >= 4.5f, "$name: text on a sheet and its rows")
            }
        }
        assertTrue(contrast(sheet.primaryContainer, sheet.onPrimaryContainer) >= 4.5f, "$name: the chosen row")
        assertTrue(contrast(sheet.primaryContainer, sheet.primary) >= 3f, "$name: the chosen row's radio button")
    }

    @Test fun `editions differ, and each is deeper in the dark theme`() {
        listOf("global", "in").forEach { region ->
            val light = briefingEditionColors(ClassicBrandColors.light, region).surface
            assertTrue(briefingEditionColors(ClassicBrandColors.dark, region).surface.luminance() < light.luminance(), region)
        }
        assertNotEquals(briefingEditionColors(ClassicBrandColors.dark, "global").surface, briefingEditionColors(ClassicBrandColors.dark, "in").surface)
    }

    private fun everyEdition(colors: (ColorScheme, String) -> ColorScheme, check: (ColorScheme, String) -> Unit) {
        listOf("light" to ClassicBrandColors.light, "dark" to ClassicBrandColors.dark).forEach { (theme, app) ->
            listOf("global", "us", "gb", "in").forEach { region -> check(colors(app, region), "$region, $theme") }
        }
    }

    private fun contrast(one: Color, other: Color): Float =
        (maxOf(one.luminance(), other.luminance()) + 0.05f) / (minOf(one.luminance(), other.luminance()) + 0.05f)
}
