package cx.aswin.boxlore.core.analytics

/**
 * Campaign logo, hero and pill promos: one `campaign_action` event for what no other event covers.
 * `shown` goes out once per campaign id, rev and entry per install; `page_failed` once per page
 * open; `rejected` once per payload or spec digest (callers dedupe); `hidden` per × tap; `capped`
 * once per campaign. Taps from the page are the usual detail and play events, with the `campaign`
 * entry point and screen. The pill's `shown` and `page_opened` also carry `surface` `pill`.
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object CampaignAnalyticsTracks {
    /** The `entry_point` and screen name for plays and visits that start on a campaign page. */
    const val ENTRY_POINT = "campaign"

    private const val EVENT = "campaign_action"

    /**
     * [entry] (`logo`, `hero` or `pill`) of campaign [id] at [rev] was on screen with Home resumed;
     * [surface] is `pill` for the pill, left out otherwise.
     */
    fun trackShown(id: String, rev: Int, entry: String, surface: String? = null) =
        AnalyticsEmit.event(
            EVENT,
            buildMap {
                put("action", "shown")
                put("campaign_id", id)
                put("campaign_rev", rev)
                put("entry", entry)
                surface?.let { put("surface", it) }
            },
        )

    /**
     * The page opened from [entry] as [presentation] (`fullscreen`), [openedIn] `app` or `browser`
     * (the fallback when the web view can't host it); [surface] is `pill` from the pill.
     */
    @Suppress("LongParameterList") // One event, one property each.
    fun trackPageOpened(id: String, rev: Int, entry: String, presentation: String, openedIn: String, surface: String? = null) =
        AnalyticsEmit.event(
            EVENT,
            buildMap {
                put("action", "page_opened")
                put("campaign_id", id)
                put("campaign_rev", rev)
                put("entry", entry)
                put("presentation", presentation)
                put("opened_in", openedIn)
                surface?.let { put("surface", it) }
            },
        )

    /**
     * The listener tapped [surface]'s × (`hero` or `pill`); [outcome] is where it went (`end`, `pill`
     * or `hide`). An Undo sends nothing.
     */
    fun trackHidden(id: String, rev: Int, surface: String, outcome: String) =
        AnalyticsEmit.event(
            EVENT,
            mapOf("action" to "hidden", "campaign_id" to id, "campaign_rev" to rev, "surface" to surface, "outcome" to outcome),
        )

    /** The hero was the main card in its `maxSessions`th session; its `afterCap` rule applies from the next one. Once per campaign. */
    fun trackCapped(id: String, rev: Int) =
        AnalyticsEmit.event(EVENT, mapOf("action" to "capped", "campaign_id" to id, "campaign_rev" to rev, "surface" to "hero"))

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
