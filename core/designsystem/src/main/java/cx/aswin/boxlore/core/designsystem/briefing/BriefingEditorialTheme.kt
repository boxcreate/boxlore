package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.core.model.BriefingArtwork

/** One edition's ink and paper on the page and the card, taken from its covers. */
private class EditionPalette(
    val page: Color,
    val tile: Color,
    val line: Color,
    val button: Color,
    val onButton: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val quietText: Color,
)

private val Blue = EditionPalette(
    page = Color(0xFF0B3A8F),
    tile = Color(0xFF1A4AA3),
    line = Color(0xFF5C86D6),
    button = Color(0xFFD9E2FF),
    onButton = Color(0xFF00174A),
    accent = Color(0xFFFFD9D2),
    onAccent = Color(0xFF5A1A10),
    text = Color.White,
    quietText = Color(0xFFD9E2FF),
)

private val BlueDark = EditionPalette(
    page = Color(0xFF0B1B3F),
    tile = Color(0xFF182C5C),
    line = Color(0xFF4F6FB3),
    button = Color(0xFFB3C6FF),
    onButton = Color(0xFF0A245E),
    accent = Color(0xFFFFB5A3),
    onAccent = Color(0xFF561F12),
    text = Color(0xFFE3E8F8),
    quietText = Color(0xFFB8C4E3),
)

private val Green = EditionPalette(
    page = Color(0xFF0E4A31),
    tile = Color(0xFF1C5C41),
    line = Color(0xFF5E9C80),
    button = Color(0xFFC8F0D9),
    onButton = Color(0xFF00210F),
    accent = Color(0xFFFFDCC2),
    onAccent = Color(0xFF4A2300),
    text = Color.White,
    quietText = Color(0xFFCDEBD8),
)

private val GreenDark = EditionPalette(
    page = Color(0xFF08251A),
    tile = Color(0xFF143A2A),
    line = Color(0xFF457A60),
    button = Color(0xFFA4D8BC),
    onButton = Color(0xFF003822),
    accent = Color(0xFFFFB986),
    onAccent = Color(0xFF4A2300),
    text = Color(0xFFE0EDE5),
    quietText = Color(0xFFB3CABD),
)

/** One edition's menus and sheets, which open over the page. */
private class SheetPalette(
    val sheet: Color,
    val row: Color,
    val chosen: Color,
    val onChosen: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val quietText: Color,
    val line: Color,
)

private val BlueSheet = SheetPalette(
    sheet = Color(0xFFEFEDF6),
    row = Color(0xFFE2DFEC),
    chosen = Color(0xFFD9E2FF),
    onChosen = Color(0xFF00174A),
    accent = Color(0xFF0B3A8F),
    onAccent = Color.White,
    text = Color(0xFF1A1B23),
    quietText = Color(0xFF494854),
    line = Color(0xFF6B6875),
)

private val BlueSheetDark = SheetPalette(
    sheet = Color(0xFF1E3163),
    row = Color(0xFF2C427D),
    chosen = Color(0xFF3F5EB5),
    onChosen = Color.White,
    accent = Color(0xFFB3C6FF),
    onAccent = Color(0xFF0A245E),
    text = Color(0xFFE3E8F8),
    quietText = Color(0xFFB8C4E3),
    line = Color(0xFF8E9CC4),
)

private val GreenSheet = SheetPalette(
    sheet = Color(0xFFEBF2EC),
    row = Color(0xFFDAE5DC),
    chosen = Color(0xFFBDEBCF),
    onChosen = Color(0xFF00210F),
    accent = Color(0xFF0E4A31),
    onAccent = Color.White,
    text = Color(0xFF171D19),
    quietText = Color(0xFF414943),
    line = Color(0xFF66716A),
)

private val GreenSheetDark = SheetPalette(
    sheet = Color(0xFF194232),
    row = Color(0xFF265643),
    chosen = Color(0xFF337A5B),
    onChosen = Color.White,
    accent = Color(0xFFA4D8BC),
    onAccent = Color(0xFF003822),
    text = Color(0xFFE0EDE5),
    quietText = Color(0xFFB3CABD),
    line = Color(0xFF86A596),
)

private val ErrorOnEdition = Color(0xFFFFB4AB)
private val OnErrorOnEdition = Color(0xFF690005)

private fun isGreen(region: String): Boolean = BriefingArtwork.forRegion(region) == BriefingArtwork.INDIA

private fun ColorScheme.isDark(): Boolean = background.luminance() < 0.5f

/**
 * The Brief's colour roles for [region], from its covers: the page is `surface`, blocks on it are
 * `surfaceContainer`, buttons are `primary`, and the date, what is playing and progress are `tertiary`
 * on an `outline` track. Dark on its own in a light theme; deeper and softer in a dark one, as [base] is.
 */
fun briefingEditionColors(base: ColorScheme, region: String): ColorScheme {
    val palette = if (isGreen(region)) (if (base.isDark()) GreenDark else Green) else (if (base.isDark()) BlueDark else Blue)
    return with(palette) {
        base.copy(
            primary = button, onPrimary = onButton, primaryContainer = tile, onPrimaryContainer = text,
            secondary = button, onSecondary = onButton, secondaryContainer = tile, onSecondaryContainer = text,
            tertiary = accent, onTertiary = onAccent, tertiaryContainer = accent, onTertiaryContainer = onAccent,
            background = page, onBackground = text, surface = page, onSurface = text,
            surfaceVariant = tile, onSurfaceVariant = quietText, surfaceTint = button,
            surfaceDim = page, surfaceBright = tile, surfaceContainerLowest = page, surfaceContainerLow = page,
            surfaceContainer = tile, surfaceContainerHigh = tile, surfaceContainerHighest = tile,
            outline = line, outlineVariant = line,
            error = ErrorOnEdition, onError = OnErrorOnEdition,
        )
    }
}

/**
 * The colour roles of [region]'s menus and sheets, light or dark as [base] is: the sheet is
 * `surfaceContainer`, its rows `surfaceContainerHigh` and the chosen one `primaryContainer`.
 */
fun briefingSheetColors(base: ColorScheme, region: String): ColorScheme {
    val palette = if (isGreen(region)) (if (base.isDark()) GreenSheetDark else GreenSheet) else (if (base.isDark()) BlueSheetDark else BlueSheet)
    return with(palette) {
        base.copy(
            primary = accent, onPrimary = onAccent, primaryContainer = chosen, onPrimaryContainer = onChosen,
            secondary = accent, onSecondary = onAccent, secondaryContainer = chosen, onSecondaryContainer = onChosen,
            tertiary = accent, onTertiary = onAccent, tertiaryContainer = chosen, onTertiaryContainer = onChosen,
            background = sheet, onBackground = text, surface = sheet, onSurface = text,
            surfaceVariant = row, onSurfaceVariant = quietText, surfaceTint = accent,
            surfaceDim = row, surfaceBright = sheet, surfaceContainerLowest = sheet, surfaceContainerLow = sheet,
            surfaceContainer = sheet, surfaceContainerHigh = row, surfaceContainerHighest = row,
            outline = line, outlineVariant = line,
        )
    }
}

/** The app's own colours, which say whether the Brief's are light or dark. */
private val LocalAppColors = staticCompositionLocalOf<ColorScheme?> { null }

/** Draws [content] in [region]'s edition colours. */
@Composable
fun BriefingEditorialTheme(region: String, content: @Composable () -> Unit) = EditionTheme(region, ::briefingEditionColors, content)

/** Draws [content], a menu or sheet over the Brief, in [region]'s sheet colours. */
@Composable
fun BriefingSheetTheme(region: String, content: @Composable () -> Unit) = EditionTheme(region, ::briefingSheetColors, content)

@Composable
private fun EditionTheme(region: String, colors: (ColorScheme, String) -> ColorScheme, content: @Composable () -> Unit) {
    val app = LocalAppColors.current ?: MaterialTheme.colorScheme
    val edition = remember(app, region, colors) { colors(app, region) }
    MaterialTheme(colorScheme = edition) {
        CompositionLocalProvider(LocalAppColors provides app, LocalContentColor provides edition.onSurface, content = content)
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
