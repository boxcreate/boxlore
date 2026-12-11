package cx.aswin.boxlore.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.feature.onboarding.OnboardingViewModel
import cx.aswin.boxlore.updates.AppUpdates

/** The extra boxlore's own notifications carry their link in. */
internal const val TARGET_ROUTE_EXTRA = "target_route"

/** The app's ends of a link: navigation, the browser and the updater. Each reads live state when called. */
internal data class AppLinkTargets(
    /** Opens a registered deep link; receives an Intent built from the URI alone. */
    val handleDeepLink: (Intent) -> Boolean,
    /** Whether a registered deep link matches the URI. */
    val canOpenLink: (Uri) -> Boolean,
    /** Whether a plain route names a destination on the primary pane. */
    val canNavigate: (String) -> Boolean,
    val navigate: (String) -> Unit,
    /** Opens a web link outside boxlore; false when nothing can open it. */
    val openExternal: (Uri) -> Boolean,
    val openUpdater: (download: Boolean) -> Unit,
    /** The full player, for `player` links. */
    val player: LinkedScreen = LinkedScreen.Unavailable,
    /** Echo, for `echo` and `onboarding` links. */
    val echo: LinkedScreen = LinkedScreen.Unavailable,
)

/**
 * The one set of link targets that push taps, outside links and in-app announcement buttons share, above
 * both tablet panes. Every target reads the current activity, navigation, updater, player and onboarding,
 * never ones captured when it was first composed.
 */
@Composable
internal fun rememberAppLinkTargets(
    activity: Activity,
    navigation: TabletDetailNavigation,
    updates: AppUpdates,
    player: PlayerLinkState,
    onboarding: OnboardingViewModel,
): AppLinkTargets {
    val currentActivity by rememberUpdatedState(activity)
    val currentNavigation by rememberUpdatedState(navigation)
    val currentUpdates by rememberUpdatedState(updates)
    val currentPlayer by rememberUpdatedState(player)
    val currentOnboarding by rememberUpdatedState(onboarding)
    val scope = rememberCoroutineScope()
    return remember {
        val links = tabletLinkTargets(
            navigation = { currentNavigation },
            openExternal = { uri ->
                runCatching { currentActivity.startActivity(externalPushActionIntent(uri)) }
                    .onFailure { Log.w("AppLinks", "Nothing can open a web link", it) }
                    .isSuccess
            },
            openUpdater = { download ->
                if (download) currentUpdates.openAndDownload() else currentUpdates.open(checkNow = true)
            },
        )
        links.copy(
            player = playerLinkTarget({ currentPlayer }, scope),
            echo = echoLinkTarget(
                onboardingCompleted = { currentOnboarding.isOnboardingCompleted() },
                currentRoute = { currentNavigation.primary.currentDestination?.route },
                start = { currentOnboarding.startOnboarding("app_link") },
                navigate = links.navigate,
            ),
        )
    }
}

/**
 * Link targets over both tablet panes, reading [navigation] when called. A linked screen opens in front of
 * the full player, on a phone or a tablet; an open detail closes only as [routeClosesDetails] says, and a
 * page of another tab opens on that tab ([enterLinkTab]).
 */
internal fun tabletLinkTargets(
    navigation: () -> TabletDetailNavigation,
    openExternal: (Uri) -> Boolean,
    openUpdater: (download: Boolean) -> Unit,
) = AppLinkTargets(
    handleDeepLink = { navigation().handleDeepLink(it) },
    canOpenLink = { navigation().primary.hasLink(it) },
    canNavigate = { navigation().primary.hasRoute(it) },
    navigate = { route ->
        val tablet = navigation()
        if (routeClosesDetails(route, tablet.detailCoversPrimaryWhenShown)) tablet.closeDetails()
        tablet.closeFullPlayer()
        tablet.navigate(tablet.primary, route, tablet.primary.enterLinkTab(route))
    },
    openExternal = openExternal,
    openUpdater = openUpdater,
)

/**
 * A link [openIntentLink] handled: its [scheme], its [host] (never its path or query) and whether it
 * [opened], known only once a player link has waited for the last session.
 */
internal data class IntentLinkOpened(val scheme: String, val host: String?, val opened: Boolean)

/**
 * Opens what a launch or notification Intent points to. Its data URI is an outside link; a
 * [TARGET_ROUTE_EXTRA] comes from boxlore's own notifications. Returns false when nothing opened.
 * [onLink] hears, once its outcome is known, every outside link boxlore reads, whatever it asks for,
 * and a notification's link to a page or a website. A notification's player, updater or Echo link, or
 * plain route, is counted as its tap instead.
 */
internal fun openIntentLink(intent: Intent, targets: AppLinkTargets, onLink: (IntentLinkOpened) -> Unit = {}): Boolean {
    val data = intent.data
    val origin = if (data != null) LinkOrigin.External else LinkOrigin.Trusted
    val action = parseAppAction(data?.toString() ?: intent.getStringExtra(TARGET_ROUTE_EXTRA), origin)
    if (action == null) {
        // An outside link boxlore won't open (an Echo link from outside, say) still counts, as not opened.
        if (data != null) onLink(IntentLinkOpened(data.scheme ?: "unknown", data.host, opened = false))
        return false
    }
    // boxlore://player and boxlore://updates name their screen as the host, as a link's own URI does.
    val uri = (action as? AppAction.Link)?.uri ?: data
    return dispatchAppAction(action, targets) { opened ->
        if (uri != null) onLink(IntentLinkOpened(uri.scheme ?: "unknown", uri.host, opened))
    }
}

/**
 * Opens each link MainActivity hands the router ([openIntentLink]) and sends it as `deep_link_opened`.
 * [launchLink] is the link MainActivity.onCreate was created with, so it is the one that counts as a
 * cold start; [launchFirstOpen] says that creation was this install's first launch (claimed once per
 * process, so a later screen in the same process never counts again).
 */
internal class IntentLinkOpener(
    private val launchLink: Intent?,
    private val launchFirstOpen: Boolean,
) {
    companion object {
        /** The opener for [activity]'s screen, from what it knew when it was created. */
        fun forLaunch(activity: cx.aswin.boxlore.MainActivity?) =
            IntentLinkOpener(launchLink = activity?.launchLink, launchFirstOpen = activity?.launchFirstOpen == true)
    }

    fun open(intent: Intent, targets: AppLinkTargets): Boolean = openIntentLink(intent, targets) { link ->
        AnalyticsHelper.trackDeepLinkOpened(
            linkScheme = link.scheme,
            // A later link in the same process, a widget tap included, never opened boxlore for the first time.
            isFirstOpen = intent === launchLink && launchFirstOpen,
            linkHost = link.host,
            coldStart = intent === launchLink,
            opened = link.opened,
        )
    }
}
