package cx.aswin.boxlore.core.designsystem.briefing

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationColors
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationEntryId
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.designsystem.theme.rememberAnimatedArtworkColors

/** The page is dark in both themes, so while it [spansWindow] the system's icons above and below it are white. */
@Composable
fun BriefingPageSystemBars(spansWindow: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = WindowCompat.getInsetsController(window, view)
    val dark = LocalEffectiveDarkTheme.current
    val defaultLightAppearance by rememberUpdatedState(!dark)
    fun setLight(light: Boolean) {
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }
    DisposableEffect(view) {
        onDispose { setLight(defaultLightAppearance) }
    }
    SideEffect { setLight(!spansWindow && !dark) }
}

/**
 * Gives the app's navigation bar the edition's colours while the page is open. They come in with the
 * page, from the colours of the page before it. Call it inside a [BriefingEditorialTheme].
 */
@Composable
fun BriefingNavigationBarColors() {
    val bars = LocalArtworkNavigationColors.current ?: return
    val entryId = LocalArtworkNavigationEntryId.current ?: return
    val edition = MaterialTheme.colorScheme
    val colors = rememberAnimatedArtworkColors(edition, initialColors = bars.initialColorsFor(entryId) ?: edition, animationKey = entryId to bars.handoffKeyFor(entryId))
    SideEffect { bars.update(entryId, colors) }
    DisposableEffect(bars, entryId) {
        onDispose { bars.update(entryId, null) }
    }
}
