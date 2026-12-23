package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp

/**
 * These colours for the app's navigation bar or rail: the shape's colour marks the open tab, on a bar
 * as quiet as the page's round buttons. Everything the bar doesn't use keeps the app's own colours.
 */
internal fun LorePalette.navigationColors(app: ColorScheme): ColorScheme = app.copy(
    primary = shape,
    onPrimary = onShape,
    primaryContainer = shape,
    onPrimaryContainer = onShape,
    secondary = ink,
    onSecondary = ground,
    secondaryContainer = shape,
    onSecondaryContainer = onShape,
    background = ground,
    onBackground = ink,
    surface = ground,
    onSurface = ink,
    onSurfaceVariant = ink,
    surfaceContainer = soft,
    surfaceContainerHigh = soft,
    surfaceContainerHighest = soft,
    outlineVariant = lerp(soft, ink, OUTLINE),
)

private const val OUTLINE = 0.2f
