package cx.aswin.boxlore.core.analytics

/**
 * boxlore's server asking this version to update: one `app_update_ask_action` when the update prompt
 * or the update page shows, and one for each choice the listener makes on it.
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object AppUpdateAskAnalyticsTracks {
    /**
     * [kind] is `soft` (the prompt) or `required` (the page); [action] is `shown`, `update`, `not_now`
     * (the prompt's Not now, Back or a tap outside), `check` (the page's Check for updates) or
     * `continue` (the page's Continue without updating). [offer] is what the updater had found when
     * the listener chose on the page: `available`, `current` (nothing newer for this store),
     * `incompatible` (it can't be installed here), `checking` (no answer yet) or `failed`.
     */
    fun trackAppUpdateAskAction(kind: String, action: String, offer: String? = null) = AnalyticsEmit.event(
        "app_update_ask_action",
        mapOf("kind" to kind, "action" to action) + listOfNotNull(offer?.let { "offer" to it }),
    )
}
