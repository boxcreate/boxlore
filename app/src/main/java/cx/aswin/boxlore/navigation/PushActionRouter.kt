@file:Suppress("TooManyFunctions") // Every rule a link passes, from parsing to the launch Intent, stays in one file.

package cx.aswin.boxlore.navigation

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.navigation.NavController
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.MainActivity
import cx.aswin.boxlore.fcm.isBoxloreReleaseApk

/**
 * Where a link came from. [Trusted] links come from boxlore itself: an in-app announcement button or the
 * `target_route` extra of boxlore's own notifications. [External] links arrive as an Intent's data URI,
 * which any web page or app can send.
 */
internal enum class LinkOrigin { Trusted, External }

/** What a push tap, an outside link or an in-app announcement button asks the app to do. */
internal sealed interface AppAction {
    /** Opens an in-app route on the primary pane. */
    data class Navigate(val route: String) : AppAction

    /**
     * Opens [uri] through the registered deep links; otherwise [fallbackRoute] for an app-scheme link,
     * or the browser for a web link.
     */
    data class Link(val uri: Uri, val fallbackRoute: String?) : AppAction

    /** Opens the updater, downloading the update when [download] is true. */
    data class Updater(val download: Boolean) : AppAction

    /** Opens the full player. [panel] names one of its sheets; reserved, so the player opens as it is. */
    data class OpenPlayer(val panel: String?) : AppAction

    /** Starts a fresh conversation with Echo. */
    data object Echo : AppAction
}

private val updaterLinks = setOf("boxlore://updates", "boxlore://updates/download", "boxcast://updates", "boxcast://updates/download")
private val launchQueryFlags = setOf("fromOnboarding", "fromImport")
private val trustedFeedbackQuery = setOf("prompt", "source")

/**
 * Turns a raw link into the action it asks for, or null when boxlore must not open it. Push taps,
 * outside links and in-app announcement buttons all pass through here. Only a [LinkOrigin.Trusted] link
 * may start Echo.
 */
internal fun parseAppAction(raw: String?, origin: LinkOrigin): AppAction? {
    val route = PushTargetRouteAllowlist.sanitize(raw) ?: return null
    if (isBoxloreReleaseApk(route)) return AppAction.Updater(download = true)
    if (route in updaterLinks) return AppAction.Updater(download = route.endsWith("/download"))
    val uri = route.takeIf(PushTargetRouteAllowlist::isAppOrWebUri)?.let(Uri::parse)
    if (uri != null && uri.isWebLink()) {
        return if (uri.host.isNullOrBlank()) null else AppAction.Link(uri, fallbackRoute = null)
    }
    val appRoute = uri?.appRoute() ?: route
    linkedScreenAction(appRoute)?.let { action ->
        // A web page or another app must never start Echo: that would wipe a conversation in progress.
        return action.takeUnless { it == AppAction.Echo && origin != LinkOrigin.Trusted }
    }
    if (uri == null) return AppAction.Navigate(origin.normalizeRoute(route))
    val fallback = PushTargetRouteAllowlist.sanitize(appRoute)?.takeUnless(PushTargetRouteAllowlist::isAppOrWebUri)
    return AppAction.Link(uri, fallback?.let(origin::normalizeRoute))
}

/** An app-scheme link names the same route as its plain form, without a fragment: boxlore://player is player. */
private fun Uri.appRoute(): String = host.orEmpty() + encodedPath.orEmpty() + (encodedQuery?.let { "?$it" } ?: "")

/**
 * The in-app route [raw] names, read as [parseAppAction] reads it: trimmed, and an app-scheme link
 * (boxlore:// or the older boxcast://) in its plain form; null for a web link or one boxlore won't open.
 */
internal fun appRouteOf(raw: String?): String? {
    val route = PushTargetRouteAllowlist.sanitize(raw) ?: return null
    val uri = route.takeIf(PushTargetRouteAllowlist::isAppOrWebUri)?.let(Uri::parse) ?: return route
    return uri.takeUnless { it.isWebLink() }?.appRoute()
}

/** The player and Echo, which open through app state rather than a route; null for any other route. */
private fun linkedScreenAction(appRoute: String): AppAction? = when {
    appRoute == "player" || appRoute.startsWith("player?") -> AppAction.OpenPlayer(playerPanel(appRoute))
    // `onboarding` is Echo's older name, kept so links that use it still work.
    appRoute == "echo" || appRoute == ECHO_ROUTE -> AppAction.Echo
    else -> null
}

private val playerPanels = setOf("queue", "sleep", "chapters", "speed")

/** A player link's `panel` when it names one of the player's sheets; anything else is dropped. */
private fun playerPanel(appRoute: String): String? = appRoute.substringAfter('?', "").split('&')
    .firstOrNull { it.startsWith("panel=") }?.substringAfter('=')?.takeIf { it in playerPanels }

/**
 * The route a link may open. Settings' `fromOnboarding` and `fromImport` belong to flows inside the app,
 * so a link never carries them: they would change what Back does and could finish onboarding. Feedback's
 * `prompt` and `source` are dropped from an [LinkOrigin.External] link, so a web page's link can pick a
 * topic but can't put its words in boxlore's form or claim to be one of boxlore's messages. A
 * [TARGET_ROUTE_EXTRA] is kept whole, and an installed app can still forge one.
 */
internal fun LinkOrigin.normalizeRoute(route: String): String {
    val path = route.substringBefore('?')
    val dropped = when {
        path == "settings" -> launchQueryFlags
        path == "feedback" && this == LinkOrigin.External -> trustedFeedbackQuery
        else -> return route
    }
    if ('?' !in route) return route
    val kept = route.substringAfter('?').split('&').filter { part ->
        part.isNotEmpty() && Uri.decode(part.substringBefore('=')).trim() !in dropped
    }
    return if (kept.isEmpty()) path else "$path?" + kept.joinToString("&")
}

/**
 * Carries out [action]; false when nothing opened, so a caller can keep what led to it. [settled] hears
 * once whether it opened: later than this returns for a player link that waits for the last session.
 */
internal fun dispatchAppAction(action: AppAction, targets: AppLinkTargets, settled: (Boolean) -> Unit = {}): Boolean {
    val opened = when (action) {
        is AppAction.Updater -> {
            targets.openUpdater(action.download)
            true
        }
        is AppAction.Navigate -> navigateIfKnown(action.route, targets)
        is AppAction.OpenPlayer -> return targets.player.openThen(settled)
        AppAction.Echo -> return targets.echo.openThen(settled)
        is AppAction.Link -> when {
            // The Intent carries the URI alone: never a caller's extras, flags or Navigation's own keys.
            targets.handleDeepLink(Intent(Intent.ACTION_VIEW, action.uri)) -> true
            action.fallbackRoute != null -> navigateIfKnown(action.fallbackRoute, targets)
            action.uri.isWebLink() -> targets.openExternal(action.uri)
            else -> false
        }
    }
    settled(opened)
    return opened
}

/** Opens [raw] the way [dispatchAppAction] would; false when boxlore can't open it. */
internal fun openAppLink(raw: String?, origin: LinkOrigin, targets: AppLinkTargets, settled: (Boolean) -> Unit = {}): Boolean =
    parseAppAction(raw, origin)?.let { dispatchAppAction(it, targets, settled) } == true

/** Whether [openAppLink] could open [raw] now, without opening it. Web links count, as the browser opens them. */
internal fun canOpenAppLink(raw: String?, origin: LinkOrigin, targets: AppLinkTargets): Boolean =
    when (val action = parseAppAction(raw, origin)) {
        null -> false
        is AppAction.Updater -> true
        is AppAction.Navigate -> targets.canNavigate(action.route)
        is AppAction.OpenPlayer -> targets.player.canOpen()
        AppAction.Echo -> targets.echo.canOpen()
        is AppAction.Link -> action.uri.isWebLink() ||
            targets.canOpenLink(action.uri) ||
            action.fallbackRoute?.let(targets.canNavigate) == true
    }

/**
 * Whether [raw] names something boxlore can open, checked without any screen: a notification's button is
 * set when the notification is posted. An app-scheme link must name a screen boxlore knows, as every
 * registered one does, so a typo in it gets no button. A web link counts, as the browser opens it.
 */
internal fun isOpenableLink(raw: String?): Boolean = when (val action = parseAppAction(raw, LinkOrigin.Trusted)) {
    null -> false
    is AppAction.Link -> action.uri.isWebLink() || action.fallbackRoute?.let(PushTargetRouteAllowlist::namesScreen) == true
    is AppAction.Navigate -> PushTargetRouteAllowlist.namesScreen(action.route)
    else -> true
}

/** Whether [route] names a destination of this controller's graph; false until the graph is set. */
internal fun NavController.hasRoute(route: String): Boolean = currentBackStackEntry != null && graph.findNode(route) != null

/** Whether a registered deep link of this controller's graph matches [uri]; false until the graph is set. */
internal fun NavController.hasLink(uri: Uri): Boolean = currentBackStackEntry != null && graph.hasDeepLink(uri)

private fun navigateIfKnown(route: String, targets: AppLinkTargets): Boolean {
    if (!targets.canNavigate(route)) return false
    return try {
        targets.navigate(route)
        true
    } catch (e: IllegalArgumentException) {
        android.util.Log.w("AppLinks", "No destination for a link", e)
        false
    }
}

private fun Uri.isWebLink(): Boolean = scheme == "https" || scheme == "http"

private const val NAVIGATION_EXTRA_PREFIX = "android-support-nav:controller:"
private val launchLinkSchemes = setOf("boxlore", "boxcast", "https")

/**
 * Strips what Navigation would read from a launch Intent before any NavController sees it: its own
 * `android-support-nav:controller:` extras, which name destinations by id, and data outside boxlore's
 * link schemes, such as Navigation's `android-app://androidx.navigation/<route>` form. MainActivity is
 * exported, so without this any app could open any destination, Debug included, past the allowlist.
 */
internal fun sanitizeLaunchIntent(intent: Intent) {
    val keys = try {
        intent.extras?.keySet().orEmpty().toList()
    } catch (e: RuntimeException) {
        // Extras that can't be read can't be checked either.
        android.util.Log.w("AppLinks", "Dropped unreadable launch extras", e)
        intent.replaceExtras(null as Bundle?)
        emptyList()
    }
    keys.filter { it.startsWith(NAVIGATION_EXTRA_PREFIX) }.forEach(intent::removeExtra)
    val data = intent.data ?: return
    if (data.scheme?.lowercase() !in launchLinkSchemes) intent.data = null
}

/**
 * MainActivity's one intake for a launch or new Intent, run before any NavController reads it: strips
 * what Navigation would read with [sanitizeLaunchIntent], lets [handle] act on what is left, then returns
 * the Intent when it still carries a link for the router. A [restored] activity's launch Intent is the
 * one whose link already opened before the activity was recreated, so it returns null.
 */
internal fun takeLaunchIntent(intent: Intent, restored: Boolean = false, handle: (Intent) -> Unit): Intent? {
    sanitizeLaunchIntent(intent)
    handle(intent)
    if (restored) return null
    return intent.takeIf { it.data != null || !it.getStringExtra(TARGET_ROUTE_EXTRA).isNullOrBlank() }
}

/** Prevents unrecognized verified App Links from dispatching back to MainActivity. */
internal fun externalPushActionIntent(uri: Uri): Intent {
    val intent = Intent(Intent.ACTION_VIEW, uri)
    if (!WebAppLinks.isClaimed(uri)) return intent
    return Intent.createChooser(intent, null).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(BuildConfig.APPLICATION_ID, MainActivity::class.java.name)))
    }
}
