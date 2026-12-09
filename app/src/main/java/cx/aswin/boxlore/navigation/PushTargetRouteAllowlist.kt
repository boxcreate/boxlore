package cx.aswin.boxlore.navigation

/**
 * Allowlist for links that push taps, outside apps and in-app announcement buttons may open:
 * plain in-app routes, plus http(s) and app-scheme URIs. Rejects anything outside known destinations.
 * Debug is never reachable from a link; it opens only from inside the app.
 */
object PushTargetRouteAllowlist {
    private val exactRoutes = setOf(
        "home",
        "explore",
        "library",
        "settings",
        "feedback",
        "learn",
        "learn/history",
        "smart_downloads_settings",
        "auto_download_settings",
        "onboarding",
        "echo",
        "player",
        "briefing",
        "library/liked",
        "library/history",
        "library/downloads",
        "library/subscriptions",
        "library/downloads/settings",
        "library/auto_downloads/settings",
    )

    private val prefixRoutes = listOf(
        "podcast/",
        "episode/",
        "settings?",
        "explore?",
        "briefing?",
        "player?",
        "library/",
        "feedback?",
    )

    private val appOrWebSchemes = listOf("http://", "https://", "boxlore://", "boxcast://")

    fun isAppOrWebUri(route: String): Boolean = appOrWebSchemes.any { route.startsWith(it) }

    fun isAllowed(route: String): Boolean {
        val trimmed = route.trim()
        if (trimmed.isEmpty()) return false
        if (isAppOrWebUri(trimmed)) return true
        if (trimmed in exactRoutes) return true
        return prefixRoutes.any { trimmed.startsWith(it) }
    }

    /**
     * Returns a navigable route string, or null if not allowed.
     * App-scheme URIs are returned unchanged for [androidx.navigation.NavController.handleDeepLink].
     */
    fun sanitize(route: String?): String? {
        if (route.isNullOrBlank()) return null
        val trimmed = route.trim()
        return if (isAllowed(trimmed)) trimmed else null
    }
}

/**
 * Whether a linked [route] closes an open tablet detail before it opens. Feedback (a reply notification)
 * always replaces the detail; any other screen except a show or episode closes it only when the detail
 * covers the primary pane whenever it shows (even while hidden for now), so the linked screen is never
 * left beneath it. In a split the detail stays beside the linked screen.
 */
fun routeClosesDetails(route: String, detailCoversPrimary: Boolean): Boolean = when {
    route == "feedback" || route.startsWith("feedback?") -> true
    isArtworkDetailRoute(route) -> false
    else -> detailCoversPrimary
}
