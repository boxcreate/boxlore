package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.core.model.BriefingArtwork

/** One edition's ink and paper, taken from its covers. */
private class EditionPalette(
    val page: Color,
    val tile: Color,
    val line: Color,
    val button: Color,
    val onButton: Color,
    val accent: Color,
    val onAccent: Color,
    val quietText: Color,
)

private val BluePalette = EditionPalette(
    page = Color(0xFF0B3A8F),
    tile = Color(0xFF1A4AA3),
    line = Color(0xFF5C86D6),
    button = Color(0xFFD9E2FF),
    onButton = Color(0xFF00174A),
    accent = Color(0xFFFFD9D2),
    onAccent = Color(0xFF5A1A10),
    quietText = Color(0xFFD9E2FF),
)

private val GreenPalette = EditionPalette(
    page = Color(0xFF0E4A31),
    tile = Color(0xFF1C5C41),
    line = Color(0xFF5E9C80),
    button = Color(0xFFC8F0D9),
    onButton = Color(0xFF00210F),
    accent = Color(0xFFFFDCC2),
    onAccent = Color(0xFF4A2300),
    quietText = Color(0xFFCDEBD8),
)

private val ErrorOnEdition = Color(0xFFFFB4AB)
private val OnErrorOnEdition = Color(0xFF690005)

/**
 * The Brief's colour roles for [region], from its covers: the page is `surface`, blocks on it are
 * `surfaceContainer`, buttons are `primary`, and the date, the playing story and progress are
 * `tertiary` on an `outline` track. The same in light and dark themes, as the covers are.
 */
fun briefingEditionColors(base: ColorScheme, region: String): ColorScheme {
    val palette = if (BriefingArtwork.forRegion(region) == BriefingArtwork.INDIA) GreenPalette else BluePalette
    return with(palette) {
        base.copy(
            primary = button, onPrimary = onButton, primaryContainer = tile, onPrimaryContainer = Color.White,
            secondary = button, onSecondary = onButton, secondaryContainer = tile, onSecondaryContainer = Color.White,
            tertiary = accent, onTertiary = onAccent, tertiaryContainer = accent, onTertiaryContainer = onAccent,
            background = page, onBackground = Color.White, surface = page, onSurface = Color.White,
            surfaceVariant = tile, onSurfaceVariant = quietText, surfaceTint = button,
            surfaceDim = page, surfaceBright = tile, surfaceContainerLowest = page, surfaceContainerLow = page,
            surfaceContainer = tile, surfaceContainerHigh = tile, surfaceContainerHighest = tile,
            outline = line, outlineVariant = line,
            error = ErrorOnEdition, onError = OnErrorOnEdition,
        )
    }
}

/** The app's own colours, kept for the menus and sheets the Brief opens. */
private val LocalAppColors = staticCompositionLocalOf<ColorScheme?> { null }

/** Draws [content] in [region]'s edition colours. */
@Composable
fun BriefingEditorialTheme(region: String, content: @Composable () -> Unit) {
    val app = LocalAppColors.current ?: MaterialTheme.colorScheme
    val edition = remember(app, region) { briefingEditionColors(app, region) }
    MaterialTheme(colorScheme = edition) {
        CompositionLocalProvider(LocalAppColors provides app, LocalContentColor provides edition.onSurface, content = content)
    }
}

/** Back to the app's own colours inside a [BriefingEditorialTheme], for a menu or sheet over the Brief. */
@Composable
fun BriefingAppTheme(content: @Composable () -> Unit) {
    val app = LocalAppColors.current ?: MaterialTheme.colorScheme
    MaterialTheme(colorScheme = app) {
        CompositionLocalProvider(LocalContentColor provides app.onSurface, content = content)
    }
}

/** The Brief's text: Google Sans at [size] on [line], in the weight its font is drawn at. */
@Composable
fun briefingTextStyle(size: Int, line: Int, weight: FontWeight = GoogleSansWeight.semiBold): TextStyle = TextStyle(
    fontFamily = rememberGoogleSansFamily(weight.weight),
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

/** The Brief's headline: long words, such as German compounds, break with a hyphen instead of mid-word. */
@Composable
fun briefingHeadlineStyle(size: Int, line: Int): TextStyle = briefingTextStyle(size, line).copy(letterSpacing = (-0.2).sp, hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)
