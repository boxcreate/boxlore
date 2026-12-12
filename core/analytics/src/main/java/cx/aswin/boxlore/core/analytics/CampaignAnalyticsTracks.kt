package cx.aswin.boxlore.core.analytics

/**
 * Campaign logo, hero and pill promos: one `campaign_action` event for what no other event covers.
 * `shown` goes out once per campaign id, rev and entry per install; `page_failed` once per page
 * open; `rejected` once per payload or spec digest (callers dedupe); `hidden` per × tap; `unhidden`
 * per Undo that restored it; `capped` once per campaign. Taps from the page are the usual detail and
 * play events, with the `campaign` entry point and screen. The pill's `shown` and `page_opened` also
 * carry `surface` `pill`; `placement` says where the hero or pill was (see [trackPageOpened]).
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object CampaignAnalyticsTracks {
    /** The `entry_point` and screen name for plays and visits that start on a campaign page. */
    const val ENTRY_POINT = "campaign"

    private const val EVENT = "campaign_action"

    /**
     * [entry] (`logo`, `hero` or `pill`) of campaign [id] at [rev] was on screen with Home resumed;
     * [surface] is `pill` for the pill, left out otherwise; [placement] is the hero's or pill's, as on [trackPageOpened].
     */
    fun trackShown(id: String, rev: Int, entry: String, surface: String? = null, placement: String? = null) =
        AnalyticsEmit.event(
            EVENT,
            buildMap {
                put("action", "shown")
                put("campaign_id", id)
                put("campaign_rev", rev)
                put("entry", entry)
                surface?.let { put("surface", it) }
                placement?.let { put("placement", it) }
            },
        )

    /**
     * The page opened from [entry] as [presentation] (`fullscreen`), [openedIn] `app` or `browser`
     * (the payload sends it there, or no web view can host it); [surface] is `pill` from the pill. [placement]
     * is where the tapped element was: the hero `first` (at its payload position, after Resume
     * included) or at the `end`; the pill `listed` when the spec lists it, even after the hero's rules
     * also moved the hero into it, else `from_hero`. Left out for the logo.
     */
    @Suppress("LongParameterList") // One event, one property each.
    fun trackPageOpened(
        id: String,
        rev: Int,
        entry: String,
        presentation: String,
        openedIn: String,
        surface: String? = null,
        placement: String? = null,
    ) =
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
                placement?.let { put("placement", it) }
            },
        )

    /**
     * The listener tapped [surface]'s × (`hero` or `pill`); [outcome] is where it went (`end`, `pill`
     * or `hide`). An Undo that restores it sends [trackUnhidden].
     */
    fun trackHidden(id: String, rev: Int, surface: String, outcome: String) =
        AnalyticsEmit.event(
            EVENT,
            mapOf("action" to "hidden", "campaign_id" to id, "campaign_rev" to rev, "surface" to surface, "outcome" to outcome),
        )

    /** The listener's Undo after [surface]'s × (`hero` or `pill`) restored it on campaign [id] at [rev]. */
    fun trackUnhidden(id: String, rev: Int, surface: String) =
        AnalyticsEmit.event(EVENT, mapOf("action" to "unhidden", "campaign_id" to id, "campaign_rev" to rev, "surface" to surface))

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
