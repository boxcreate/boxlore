package cx.aswin.boxlore.core.analytics

/**
 * Campaign logo and hero promos: one `campaign_action` event for what no other event covers.
 * `shown` goes out once per campaign id, rev and entry per install; `page_failed` once per page
 * open; `rejected` once per payload or spec digest (callers dedupe). Taps from the page are the
 * usual detail and play events, with the `campaign` entry point and screen.
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object CampaignAnalyticsTracks {
    /** The `entry_point` and screen name for plays and visits that start on a campaign page. */
    const val ENTRY_POINT = "campaign"

    private const val EVENT = "campaign_action"

    /** [entry] (`logo` or `hero`) of campaign [id] at [rev] was on screen with Home resumed. */
    fun trackShown(id: String, rev: Int, entry: String) =
        AnalyticsEmit.event(EVENT, mapOf("action" to "shown", "campaign_id" to id, "campaign_rev" to rev, "entry" to entry))

    /**
     * The page opened from [entry] as [presentation] (`fullscreen`), [openedIn] `app` or `browser`
     * (the fallback when the web view can't host it).
     */
    fun trackPageOpened(id: String, rev: Int, entry: String, presentation: String, openedIn: String) =
        AnalyticsEmit.event(
            EVENT,
            mapOf(
                "action" to "page_opened",
                "campaign_id" to id,
                "campaign_rev" to rev,
                "entry" to entry,
                "presentation" to presentation,
                "opened_in" to openedIn,
            ),
        )

    /**
     * The page couldn't show; [reason] is one of `offline`, `http_error`, `timeout`,
     * `renderer_gone`, `no_handshake`, `missing`, `ended` or `webview_unavailable`.
     */
    fun trackPageFailed(id: String, rev: Int, reason: String) =
        AnalyticsEmit.event(EVENT, mapOf("action" to "page_failed", "campaign_id" to id, "campaign_rev" to rev, "reason" to reason))

    /**
     * The listener shared from campaign [id]'s page: the page itself ([contentType] `page`) or a show
     * on it (`podcast`, with [podcastId]). Sent as `share_content` with `surface` `campaign`.
     */
    fun trackShared(id: String, contentType: String, podcastId: String? = null) =
        LibraryAnalyticsTracks.trackShareContent(contentType = contentType, podcastId = podcastId, surface = ENTRY_POINT, campaignId = id)

    /**
     * A payload or its files were refused; [reason] is one of `invalid_payload`, `too_big`,
     * `asset_hash`, `asset_size`, `asset_type` or `art_limits`. [id] and [rev] are left out when
     * the payload couldn't be read far enough to know them.
     */
    fun trackRejected(id: String?, rev: Int?, reason: String) =
        AnalyticsEmit.event(
            EVENT,
            buildMap {
                put("action", "rejected")
                id?.let { put("campaign_id", it) }
                rev?.let { put("campaign_rev", it) }
                put("reason", reason)
            },
        )
}
