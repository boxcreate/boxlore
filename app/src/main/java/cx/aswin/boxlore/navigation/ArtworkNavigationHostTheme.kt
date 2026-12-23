package cx.aswin.boxlore.navigation

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.currentBackStackEntryAsState
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkColorsEnabled
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkLoaderColors
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationBaseColors
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationColors
import cx.aswin.boxlore.core.designsystem.theme.rememberAnimatedArtworkColors

/** Navigation owns only temporary visuals; route actions and transition geometry stay unchanged. */
@Composable
internal fun ArtworkNavigationHostTheme(navController: NavHostController, content: @Composable (Modifier) -> Unit) {
    val palettes = LocalArtworkNavigationColors.current
    val base = MaterialTheme.colorScheme
    val enabled = LocalArtworkColorsEnabled.current
    val currentBase by rememberUpdatedState(base)
    val currentEnabled by rememberUpdatedState(enabled)
    DisposableEffect(navController, palettes) {
        val listener = NavController.OnDestinationChangedListener { controller, _, _ ->
            controller.currentBackStackEntry?.id?.let { palettes?.beginEntry(it, currentBase, currentEnabled) }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
            palettes?.previewAppTheme(null)
        }
    }
    val entry by navController.currentBackStackEntryAsState()
    val visibleEntries by navController.visibleEntries.collectAsState()
    val transitioning = visibleEntries.count { it.destination is ComposeNavigator.Destination } > 1
    val previewAppEntry = rememberAppThemePreviewEntry(navController, entry, transitioning)
    val isDetail = startsInDepartingColors(entry?.destination?.route)
    // Only these pages inherit the departing colours. Going back to a regular page shows the
    // app's own colours from the first frame, rather than the detail page's lingering on.
    val initial = if (enabled && isDetail) palettes?.initialColorsFor(entry?.id) ?: base else base
    val handoffKey = entry?.id to palettes?.handoffKeyFor(entry?.id)
    val colors = rememberAnimatedArtworkColors(if (transitioning) initial else base, initialColors = initial, animationKey = handoffKey)
    SideEffect {
        palettes?.previewAppTheme(previewAppEntry)
        // Detail pages publish their own clock, including the entire loading phase.
        if (!isDetail) entry?.id?.let { palettes?.update(it, base) }
    }
    val backdrop = if (enabled && previewAppEntry == null) {
        artworkNavigationBackdrop(palettes, entry?.id, transitioning, isDetail, base.background, initial.background)
    } else {
        base.background
    }
    CompositionLocalProvider(LocalArtworkNavigationBaseColors provides base, LocalArtworkLoaderColors provides colors) {
        content(Modifier.background(backdrop))
    }
}

/** What shows behind the pages: regular destinations always show the app's own background, even mid-transition. */
internal fun artworkNavigationBackdrop(
    palettes: cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationColors?,
    entryId: String?,
    transitioning: Boolean,
    isDetail: Boolean,
    base: androidx.compose.ui.graphics.Color,
    initial: androidx.compose.ui.graphics.Color,
): androidx.compose.ui.graphics.Color = when {
    !isDetail -> base
    transitioning -> palettes?.transitionColors?.background ?: initial
    else -> palettes?.colorsFor(entryId)?.background ?: initial
}

/** Native Back starts the previous page's lifecycle before changing the current entry. */
@Composable
private fun rememberAppThemePreviewEntry(navController: NavHostController, entry: NavBackStackEntry?, transitioning: Boolean): String? {
    var settledEntryId by remember(navController) { mutableStateOf<String?>(null) }
    val previous = navController.previousBackStackEntry
    val entryLifecycle = entry?.lifecycle?.currentStateFlow?.collectAsState()?.value
    val previousLifecycle = previous?.lifecycle?.currentStateFlow?.collectAsState()?.value
    SideEffect {
        if (!transitioning && entryLifecycle == Lifecycle.State.RESUMED) settledEntryId = entry.id
    }
    // visibleEntries can still contain only the source during a native preview.
    // Remembering the resumed source also excludes an ordinary forward slide.
    if (entry == null || entry.id != settledEntryId || !hasOwnNavigationColors(entry.destination.route)) return null
    return previous?.takeIf {
        previousLifecycle?.isAtLeast(Lifecycle.State.STARTED) == true && !hasOwnNavigationColors(it.destination.route)
    }?.id
}

/** Pages that give the navigation bar their own colours: show and episode pages, the Brief, and Lore with its history. */
internal fun hasOwnNavigationColors(route: String?): Boolean = startsInDepartingColors(route) || route == "learn" || route == "learn/history"

/** Pages coloured by their artwork or edition, which start in the departing page's colours. Lore only lends its own to the bar. */
internal fun startsInDepartingColors(route: String?): Boolean = isArtworkDetailRoute(route) || isBriefRoute(route)

/** Whether the bar takes [route]'s colours. The Brief's are its edition's, so the artwork colours switch leaves them on. */
internal fun tintsNavigationBar(route: String?, artworkColorsEnabled: Boolean): Boolean = isBriefRoute(route) || (artworkColorsEnabled && isArtworkDetailRoute(route))

private fun isBriefRoute(route: String?): Boolean = route?.substringBefore('?') == "briefing"

internal fun isArtworkDetailRoute(route: String?): Boolean = route?.let { it.startsWith("podcast/") || it.startsWith("episode/") } == true
