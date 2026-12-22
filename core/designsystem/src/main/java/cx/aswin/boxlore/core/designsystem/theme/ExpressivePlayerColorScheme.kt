package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance as relativeLuminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct

/**
 * The expressive players' colours (every full-player look but Standard), built from [base], the
 * player's own scheme. Pages, cards and buttons sit at fixed Material tones of [base]'s primary hue,
 * so the page is clearly the cover's colour and each surface stays apart from the next, and the
 * tertiary roles take the cover's second colour ([accent], or a neighbouring hue without one). Every
 * pair keeps at least 50 tones between ground and ink. Pure black and white styles keep their ground.
 *
 * Roles: `surface` is the page, `surfaceContainerLow` a card on it, `surfaceContainerHigh` a button,
 * `primaryContainer` a strong button, `outlineVariant` the unplayed track.
 */
fun expressivePlayerColorScheme(base: ColorScheme, accent: Color?, isDark: Boolean): ColorScheme {
    val main = ToneSource.of(base.primary)
    val second = accent?.let { ToneSource.of(it) } ?: ToneSource((main.hue + NeighbourHue) % 360.0, main.chroma)
    val pure = base.surface.takeIf { it.relativeLuminance() < PureBlackLuminance || it.relativeLuminance() > PureWhiteLuminance }
    return if (isDark) darkRoles(base, main, second, pure) else lightRoles(base, main, second, pure)
}

private const val NeighbourHue = 60.0
private const val PureBlackLuminance = 0.0016f
private const val PureWhiteLuminance = 0.985f

private class ToneSource(val hue: Double, val chroma: Double) {
    /** This colour at [tone] with at most [maxChroma]; dark yellows turn gold instead of olive. */
    fun at(tone: Double, maxChroma: Double): Color {
        val shadeHue = if (tone <= DarkTone) artworkHueForDarkTone(hue) else hue
        return Color(Hct.from(shadeHue, chroma.coerceAtMost(maxChroma), tone).toInt())
    }

    companion object {
        private const val DarkTone = 45.0

        fun of(color: Color): ToneSource = Hct.fromInt(color.toArgb()).let { ToneSource(it.hue, it.chroma) }
    }
}

private fun lightRoles(base: ColorScheme, main: ToneSource, second: ToneSource, pure: Color?): ColorScheme {
    val page = pure ?: main.at(92.0, 22.0)
    val ink = main.at(10.0, 20.0)
    val card = if (pure == null) main.at(98.0, 8.0) else main.at(95.0, 12.0)
    return base.copy(
        primary = main.at(38.0, 80.0),
        onPrimary = main.at(100.0, 10.0),
        primaryContainer = main.at(78.0, 46.0),
        onPrimaryContainer = main.at(12.0, 40.0),
        secondaryContainer = main.at(84.0, 36.0),
        onSecondaryContainer = main.at(14.0, 36.0),
        tertiary = second.at(38.0, 70.0),
        onTertiary = second.at(100.0, 10.0),
        tertiaryContainer = second.at(86.0, 70.0),
        onTertiaryContainer = second.at(14.0, 40.0),
        background = page,
        onBackground = ink,
        surface = page,
        onSurface = ink,
        surfaceVariant = main.at(86.0, 30.0),
        onSurfaceVariant = main.at(28.0, 26.0),
        surfaceContainerLowest = main.at(100.0, 4.0),
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = main.at(86.0, 30.0),
        surfaceContainerHighest = main.at(82.0, 34.0),
        outline = main.at(48.0, 30.0),
        outlineVariant = main.at(75.0, 34.0),
    )
}

private fun darkRoles(base: ColorScheme, main: ToneSource, second: ToneSource, pure: Color?): ColorScheme {
    val page = pure ?: main.at(9.0, 18.0)
    val ink = main.at(94.0, 10.0)
    val card = main.at(if (pure == null) 16.0 else 12.0, 18.0)
    return base.copy(
        primary = main.at(80.0, 52.0),
        onPrimary = main.at(16.0, 50.0),
        primaryContainer = main.at(32.0, 50.0),
        onPrimaryContainer = main.at(94.0, 30.0),
        secondaryContainer = main.at(28.0, 36.0),
        onSecondaryContainer = main.at(92.0, 24.0),
        tertiary = second.at(80.0, 60.0),
        onTertiary = second.at(16.0, 40.0),
        tertiaryContainer = second.at(80.0, 70.0),
        onTertiaryContainer = second.at(14.0, 40.0),
        background = page,
        onBackground = ink,
        surface = page,
        onSurface = ink,
        surfaceVariant = main.at(23.0, 24.0),
        onSurfaceVariant = main.at(80.0, 20.0),
        surfaceContainerLowest = main.at(5.0, 12.0),
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = main.at(23.0, 24.0),
        surfaceContainerHighest = main.at(28.0, 26.0),
        outline = main.at(60.0, 20.0),
        outlineVariant = main.at(38.0, 30.0),
    )
}

/**
 * The same colours with the ground and the strong colour swapped, for a page that is the cover's
 * colour itself (the Headline player). Its accents stay the tertiary roles.
 */
fun ColorScheme.onStrongGround(isDark: Boolean): ColorScheme {
    // Dark pages stay dark; there the strong colour becomes the ink. A light page goes a shade deeper than its buttons, so words still read on those.
    val ground = if (isDark) surface else ToneSource.of(primary).at(StrongGroundTone, 80.0)
    val ink = if (isDark) primary else surface.takeIf { artworkContrast(it, ground) >= StrongGroundContrast } ?: onPrimary
    fun blend(share: Float) = lerp(ground, ink, share)
    return copy(
        surface = ground,
        background = ground,
        onSurface = ink,
        onBackground = ink,
        onSurfaceVariant = blend(0.86f),
        surfaceContainerLow = blend(0.07f),
        surfaceContainer = blend(0.1f),
        surfaceContainerHigh = blend(0.13f),
        surfaceContainerHighest = blend(0.15f),
        surfaceVariant = blend(0.13f),
        primary = tertiaryContainer,
        onPrimary = onTertiaryContainer,
        primaryContainer = ink,
        onPrimaryContainer = ground,
        secondaryContainer = blend(0.13f),
        onSecondaryContainer = ink,
        outlineVariant = blend(0.34f),
    )
}

private const val StrongGroundContrast = 4.5f
private const val StrongGroundTone = 34.0

/** The same colours for a page or card painted in `primaryContainer` (the Stack player's card). */
fun ColorScheme.onPrimaryContainerGround(): ColorScheme {
    fun blend(share: Float) = lerp(primaryContainer, onPrimaryContainer, share)
    return copy(
        // Also the colour of the time while it is dragged, so it has to read on the card.
        primary = primary.takeIf { artworkContrast(it, primaryContainer) >= StrongGroundContrast } ?: ToneSource.of(primary).at(CardAccentTone, 80.0),
        surface = primaryContainer,
        background = primaryContainer,
        onSurface = onPrimaryContainer,
        onBackground = onPrimaryContainer,
        onSurfaceVariant = blend(0.86f),
        surfaceContainerLow = blend(0.08f),
        surfaceContainer = blend(0.1f),
        surfaceContainerHigh = blend(0.13f),
        surfaceContainerHighest = blend(0.18f),
        surfaceVariant = blend(0.13f),
        outlineVariant = blend(0.27f),
    )
}

private const val CardAccentTone = 32.0

/** A card painted in a cover's own colour: the [ground] and the [ink] that reads on it. */
data class ArtworkCardColors(val ground: Color, val ink: Color)

/**
 * A queued episode's card in its show's colour ([seed]). Neighbours step between two tones
 * ([alternate]), so two episodes of one show still read as two cards.
 */
fun artworkCardColors(seed: Color, isDark: Boolean, alternate: Boolean): ArtworkCardColors {
    val source = ToneSource.of(seed)
    return if (isDark) {
        ArtworkCardColors(source.at(if (alternate) 24.0 else 29.0, 36.0), source.at(93.0, 20.0))
    } else {
        ArtworkCardColors(source.at(if (alternate) 80.0 else 86.0, 42.0), source.at(12.0, 34.0))
    }
}
