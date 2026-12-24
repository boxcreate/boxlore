package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import cx.aswin.boxlore.core.designsystem.theme.ArtworkColorTransitionMillis
import cx.aswin.boxlore.core.designsystem.theme.ArtworkDuotone
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.prefs.HeroCoverShade

/** The solid hero cards' colours for the listener's [mode]: near black, the theme's [primary], or the cover's own colour. */
internal fun heroTones(mode: String, palette: ArtworkPalette?, primary: Color, dark: Boolean): ArtworkTones = when (HeroCoverShade.sanitize(mode)) {
    HeroCoverShade.DARK -> ArtworkTones.Dark
    HeroCoverShade.THEME -> ArtworkTones.fromColor(primary, dark)
    else -> ArtworkTones.fromPalette(palette, dark)
}

/**
 * [heroTones] for the cover at [imageUrl]. A cover already read colours the card from its first frame;
 * otherwise the card eases into its colours, on the page colours' clock, once the picker returns.
 */
@Composable
internal fun rememberHeroTones(imageUrl: String?): ArtworkTones {
    val mode = HeroCoverShade.sanitize(LocalHeroCoverShade.current)
    val primary = MaterialTheme.colorScheme.primary
    val dark = LocalEffectiveDarkTheme.current
    val palette = rememberHeroArtworkPalette(imageUrl, mode)
    return remember(mode, palette, primary, dark) { heroTones(mode, palette, primary, dark) }.eased()
}

/** Whether a card may ease between two sets: between a light and a dark one the words would vanish on the way. */
internal fun heroTonesEase(from: ArtworkTones, to: ArtworkTones): Boolean = (from.field.luminance() < 0.5f) == (to.field.luminance() < 0.5f)

@Composable
private fun ArtworkTones.eased(): ArtworkTones {
    val target = this
    var start by remember { mutableStateOf(target) }
    var stop by remember { mutableStateOf(target) }
    val fraction = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (stop == target) return@LaunchedEffect
        if (!heroTonesEase(stop, target)) {
            start = target
            stop = target
            fraction.snapTo(1f)
            return@LaunchedEffect
        }
        start = ArtworkTones.between(start, stop, fraction.value)
        fraction.snapTo(0f)
        stop = target
        fraction.animateTo(1f, tween(ArtworkColorTransitionMillis, easing = FastOutSlowInEasing))
    }
    return if (fraction.value >= 1f) stop else ArtworkTones.between(start, stop, fraction.value)
}

/** Redraws a cover in the tones' two inks. */
@Composable
internal fun ArtworkTones.inkFilter(): ColorFilter = remember(inkShadow, inkHighlight) { ArtworkDuotone(inkShadow, inkHighlight).colorFilter() }
