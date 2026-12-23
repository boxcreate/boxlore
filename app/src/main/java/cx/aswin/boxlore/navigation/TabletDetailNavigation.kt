package cx.aswin.boxlore.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.BundleCompat
import androidx.navigation.NavController
import androidx.navigation.NavDeepLinkRequest
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import cx.aswin.boxlore.feature.player.v2.PlayerPresentationController

internal const val TabletContextRoot = "tablet_context_root"

internal val LocalTabletDetailNavigation = staticCompositionLocalOf<TabletDetailNavigation?> { null }

/** Two retained route owners share application repositories, never destination ViewModels. */
@Stable
internal class TabletDetailNavigation(
    val primary: NavHostController,
    val detail: NavHostController,
    immersive: MutableState<Boolean>,
    hostEnabled: MutableState<Boolean>,
    playerDocked: MutableState<Boolean> = mutableStateOf(false),
) {
    var immersive by immersive
    var hostEnabled by hostEnabled
    var playerDocked by playerDocked
    var splitAllowed by mutableStateOf(false)
    var hasDetail by mutableStateOf(false)
    var detailActive by mutableStateOf(false)

    /** True when undocking would show the player in a context pane beside browsing. */
    var playerPaneAvailable by mutableStateOf(false)

    /** True when the visible detail occupies the primary pane's bounds instead of sitting beside it. */
    var detailCoversPrimary by mutableStateOf(false)

    /**
     * True when an open detail, shown or hidden for now (behind Account, say), covers the primary pane
     * whenever it shows: this window has no pane beside browsing. Links read it, so a screen they open
     * is never covered when a hidden detail comes back.
     */
    var detailCoversPrimaryWhenShown by mutableStateOf(false)

    /** The full player's open state, which the shell hands over once composed; links close the player through it. */
    var playerPresentation: PlayerPresentationController? = null

    fun navigate(source: NavHostController, route: String, options: NavOptionsBuilder.() -> Unit = {}) {
        if (isArtworkDetailRoute(route) && (splitAllowed || source === detail)) {
            immersive = false
            detail.navigate(route, options)
        } else if (source === detail) {
            // Brief redirects leave the detail graph; its local popUpTo does not belong to primary.
            closeDetails()
            primary.navigate(route) { launchSingleTop = true }
        } else {
            if (isArtworkDetailRoute(route) && hasDetail) closeDetails()
            primary.navigate(route, options)
        }
    }

    /**
     * Opens a link's screen in front of the player, over the screen showing, which Back returns to; a page of
     * another tab opens on that tab ([enterLinkTab]). A link neither graph knows changes nothing here, so a
     * caller's fallback decides what closes.
     */
    fun handleDeepLink(intent: Intent): Boolean {
        val request = intent.data?.let { deepLinkRequest(intent, it) }
        if (splitAllowed && request != null && openDetailLink(request)) {
            closeFullPlayer()
            return true
        }
        val graphSet = primary.currentBackStackEntry != null
        if (request != null && graphSet && !primary.graph.hasDeepLink(request)) return false
        closeFullPlayer()
        if (hasDetail) closeDetails()
        // NavController.handleDeepLink would replace the whole back stack, so Back would leave boxlore.
        if (request == null || !graphSet) return primary.handleDeepLink(intent)
        // On a cold start Navigation has already opened the launch Intent's screen itself.
        if (!showsLink(request)) {
            val options = linkedRoute(request)?.let(primary::enterLinkTab) ?: {}
            primary.navigate(request, navOptions(options))
        }
        // A link tapped again while its page shows runs again there, without a second copy of the page.
        primary.currentBackStackEntry?.noteLinkArrived()
        return true
    }

    /** The route of the primary screen whose registered link matches [request]. */
    private fun linkedRoute(request: NavDeepLinkRequest): String? = primary.graph.firstOrNull { it.hasDeepLink(request) }?.route

    /** Closes the full player, a phone's open sheet or a tablet's full screen, so a linked screen shows. */
    fun closeFullPlayer() {
        immersive = false
        playerPresentation?.expanded = false
    }

    /**
     * Whether the primary pane already shows the screen that [request]'s link opened. Navigation also hands a
     * cold start's link to the start destination, so the screen showing must be one the link opens.
     */
    private fun showsLink(request: NavDeepLinkRequest): Boolean {
        val entry = primary.currentBackStackEntry ?: return false
        if (!entry.destination.hasDeepLink(request)) return false
        val arguments = entry.arguments ?: return false
        return BundleCompat.getParcelable(arguments, NavController.KEY_DEEP_LINK_INTENT, Intent::class.java)?.data == request.uri
    }

    /**
     * NavController.handleDeepLink replaces the whole graph, which would drop the context root and leave
     * Back and closeDetails() nothing to return to. The linked screen replaces any open details instead.
     */
    private fun openDetailLink(request: NavDeepLinkRequest): Boolean {
        // Until the detail host has set its graph, links open in the primary pane.
        if (detail.currentBackStackEntry == null || !detail.graph.hasDeepLink(request)) return false
        detail.navigate(request, navOptions { popUpTo(TabletContextRoot) })
        return true
    }

    private fun deepLinkRequest(intent: Intent, uri: Uri): NavDeepLinkRequest =
        NavDeepLinkRequest.Builder.fromUri(uri).apply {
            intent.action?.let(::setAction)
            intent.type?.let(::setMimeType)
        }.build()

    fun closeDetails() {
        detail.popBackStack(TabletContextRoot, inclusive = false)
    }

    /**
     * Rail and bottom-bar taps navigate the primary pane, so a detail covering it closes first.
     * Returns true when a covering detail closed, so that tap only reveals the primary pane.
     */
    fun revealPrimary(): Boolean {
        if (!detailCoversPrimary) return false
        closeDetails()
        return true
    }
}

@Composable
internal fun rememberTabletDetailNavigation(primary: NavHostController): TabletDetailNavigation {
    // Only the primary controller consumes the Activity's launch Intent automatically.
    lateinit var detail: NavHostController
    CompositionLocalProvider(LocalContext provides LocalContext.current.applicationContext) {
        detail = rememberNavController()
    }
    val immersive = rememberSaveable { mutableStateOf(false) }
    val enabled = rememberSaveable { mutableStateOf(false) }
    val playerDocked = rememberSaveable { mutableStateOf(false) }
    val state = remember(primary, detail) { TabletDetailNavigation(primary, detail, immersive, enabled, playerDocked) }
    DisposableEffect(state) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, _ ->
            state.hasDetail = destination.route != TabletContextRoot
        }
        detail.addOnDestinationChangedListener(listener)
        onDispose { detail.removeOnDestinationChangedListener(listener) }
    }
    return state
}
