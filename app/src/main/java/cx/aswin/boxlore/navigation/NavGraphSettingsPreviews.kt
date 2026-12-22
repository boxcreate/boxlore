package cx.aswin.boxlore.navigation

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.feature.player.v2.styles.PlayerStylePreview
import cx.aswin.boxlore.feature.settings.pages.AppearancePlayerPreview
import cx.aswin.boxlore.feature.settings.pages.AppearanceWidgetPreview
import cx.aswin.boxlore.widgets.HomeScreenWidgetPreview
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Appearance › Widgets draws the real widgets, again whenever a setting changes how they look. */
internal fun widgetPreview(w: NavGraphWiring): AppearanceWidgetPreview = { widget, modifier ->
    val settings = w.settingsState
    val look =
        listOf(
            settings.widgetAppearance,
            settings.widgetShowsArtwork,
            settings.themeConfig,
            settings.themeBrand,
            settings.surfaceStyle,
            settings.useDynamicColor,
            settings.fontRoundness,
            settings.savedCustomTheme,
        )
    HomeScreenWidgetPreview(widget.key, DpSize(widget.previewWidthDp.dp, widget.previewHeightDp.dp), look, modifier)
}

/** The Player page draws the real full players, showing what is playing now when something is. */
internal fun playerPreview(w: NavGraphWiring): AppearancePlayerPreview = { style, special, moves, modifier ->
    val playing by remember(w) { w.playbackRepository.playerState.map { it.copy(position = 0L, bufferedPosition = 0L) }.distinctUntilChanged() }
        .collectAsState(initial = w.playbackRepository.playerState.value)
    PlayerStylePreview(style, playing, special, moves, modifier)
}
