package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct

/**
 * A card's solid colours, built from one source colour: bright in light theme, deep in dark theme.
 *
 * [field] fills the card and [raised] what sits on it (tracks, tiles, secondary buttons); [content] and
 * [softContent] read on both. [accent] fills the main button with [onAccent] on it, and [tertiary] is a
 * neighbouring hue for a second shape or tile. [track] and [fill] are a button that doubles as a
 * progress bar: its label, [onTrack], runs across both. [inkShadow] and [inkHighlight] are the two
 * tones a cover is redrawn in ([ArtworkDuotone]).
 *
 * Only hue and colourfulness come from the source; every tone is fixed, so each pair keeps at least
 * 4.5:1 whatever cover or theme colour it starts from.
 */
@Immutable
data class ArtworkTones(
    val field: Color,
    val raised: Color,
    val content: Color,
    val softContent: Color,
    val accent: Color,
    val onAccent: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val track: Color,
    val fill: Color,
    val onTrack: Color,
    val inkShadow: Color,
    val inkHighlight: Color,
) {
    companion object {
        /** Neutral, near-black cards in light and dark theme alike. */
        val Dark: ArtworkTones = tones(hue = 0.0, chroma = 0.0, dark = true, field = NearBlackTone, tertiaryChroma = 0.0)

        /** Tones of [color]; one with no meaningful colour gives a warm sand rather than grey or black. */
        fun fromColor(color: Color, dark: Boolean): ArtworkTones {
            val hct = Hct.fromInt(color.toArgb())
            return if (hct.chroma < ArtworkNeutralChroma) sand(dark) else tones(hct.hue, hct.chroma.coerceAtLeast(MinChroma), dark)
        }

        /** The cover's seed, the same colour its pages and the player are built from; sand while it is unknown. */
        fun fromPalette(palette: ArtworkPalette?, dark: Boolean): ArtworkTones =
            if (palette == null) sand(dark) else fromColor(Color(palette.seed), dark)

        private fun sand(dark: Boolean) = tones(SandHue, SandChroma, dark, tertiaryChroma = SandChroma)

        /** Every colour [fraction] of the way from [start] to [stop]. */
        fun between(start: ArtworkTones, stop: ArtworkTones, fraction: Float): ArtworkTones = ArtworkTones(
            field = lerp(start.field, stop.field, fraction),
            raised = lerp(start.raised, stop.raised, fraction),
            content = lerp(start.content, stop.content, fraction),
            softContent = lerp(start.softContent, stop.softContent, fraction),
            accent = lerp(start.accent, stop.accent, fraction),
            onAccent = lerp(start.onAccent, stop.onAccent, fraction),
            tertiary = lerp(start.tertiary, stop.tertiary, fraction),
            onTertiary = lerp(start.onTertiary, stop.onTertiary, fraction),
            track = lerp(start.track, stop.track, fraction),
            fill = lerp(start.fill, stop.fill, fraction),
            onTrack = lerp(start.onTrack, stop.onTrack, fraction),
            inkShadow = lerp(start.inkShadow, stop.inkShadow, fraction),
            inkHighlight = lerp(start.inkHighlight, stop.inkHighlight, fraction),
        )
    }
}

private const val MinChroma = 24.0
private const val MaxChroma = 56.0
private const val MaxDarkFieldChroma = 30.0
private const val SandHue = 75.0
private const val SandChroma = 10.0
private const val TertiaryTurn = 60.0
private const val DarkFieldTone = 20.0
private const val NearBlackTone = 10.0

private fun tones(
    hue: Double,
    chroma: Double,
    dark: Boolean,
    field: Double = DarkFieldTone,
    tertiaryChroma: Double = chroma.coerceAtMost(MaxDarkFieldChroma),
): ArtworkTones {
    // Yellows turn olive at low tones, so dark tones borrow the pages' warmer hue.
    fun at(tone: Double, max: Double = MaxChroma, of: Double = hue) =
        Color(Hct.from(if (tone < 50.0) artworkHueForDarkTone(of) else of, chroma.coerceAtMost(max), tone).toInt())
    val second = (hue + TertiaryTurn) % 360.0
    return if (dark) {
        ArtworkTones(
            field = at(field, MaxDarkFieldChroma),
            raised = at(30.0, MaxDarkFieldChroma),
            content = at(92.0),
            softContent = at(82.0),
            accent = at(80.0),
            onAccent = at(10.0, MaxDarkFieldChroma),
            tertiary = at(30.0, tertiaryChroma, second),
            onTertiary = at(92.0, tertiaryChroma, second),
            track = at(30.0, MaxDarkFieldChroma),
            fill = at(44.0),
            onTrack = at(97.0),
            inkShadow = at(10.0, MaxDarkFieldChroma),
            inkHighlight = at(80.0),
        )
    } else {
        ArtworkTones(
            field = at(90.0),
            raised = at(81.0),
            content = at(10.0),
            softContent = at(28.0),
            accent = at(40.0),
            onAccent = Color.White,
            tertiary = at(85.0, tertiaryChroma, second),
            onTertiary = at(10.0, tertiaryChroma, second),
            track = at(81.0),
            fill = at(66.0),
            onTrack = at(8.0),
            inkShadow = at(20.0),
            inkHighlight = at(90.0),
        )
    }
}
