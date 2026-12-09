package cx.aswin.boxlore.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
)

/**
 * The one set of link targets that push taps, outside links and in-app announcement buttons share, above
 * both tablet panes. Every target reads the current activity, navigation and updater, never ones captured
 * when it was first composed.
 */
@Composable
internal fun rememberAppLinkTargets(activity: Activity, navigation: TabletDetailNavigation, updates: AppUpdates): AppLinkTargets {
    val currentActivity by rememberUpdatedState(activity)
    val currentNavigation by rememberUpdatedState(navigation)
    val currentUpdates by rememberUpdatedState(updates)
    return remember {
        AppLinkTargets(
            handleDeepLink = { currentNavigation.handleDeepLink(it) },
            canOpenLink = { currentNavigation.primary.hasLink(it) },
            canNavigate = { currentNavigation.primary.hasRoute(it) },
            navigate = { route ->
                val tablet = currentNavigation
                if (routeClosesDetails(route, tablet.detailCoversPrimary)) tablet.closeDetails()
                tablet.navigate(tablet.primary, route)
            },
            openExternal = { uri ->
                runCatching { currentActivity.startActivity(externalPushActionIntent(uri)) }
                    .onFailure { Log.w("AppLinks", "Nothing can open a web link", it) }
                    .isSuccess
            },
            openUpdater = { download ->
                if (download) currentUpdates.openAndDownload() else currentUpdates.open(checkNow = true)
            },
        )
    }
}

/**
 * Opens what a launch or notification Intent points to. Its data URI is an outside link; a
 * [TARGET_ROUTE_EXTRA] comes from boxlore's own notifications. Returns false when nothing opened.
 */
internal fun openIntentLink(intent: Intent, targets: AppLinkTargets): Boolean {
    val data = intent.data
    return if (data != null) {
        openAppLink(data.toString(), LinkOrigin.External, targets)
    } else {
        openAppLink(intent.getStringExtra(TARGET_ROUTE_EXTRA), LinkOrigin.Trusted, targets)
    }
}
