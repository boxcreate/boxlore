package cx.aswin.boxlore.core.analytics

/**
 * Server cards report in the message event family: `feature_announcement_action` with `surface`
 * `card`, the card's `place`, `card_id` and `rev`, and `action` `viewed`, `acted` (a button; its
 * position in `button`, 0 for the main one) or `dismissed` (the ×). Callers send `viewed` at most
 * once per card id, rev and place a day.
 *
 * Called directly, not through [AnalyticsHelper]: that file is past the source-size limit.
 */
object ServerCardAnalyticsTracks {
    private const val EVENT = "feature_announcement_action"
    const val SURFACE = "card"

    fun trackViewed(cardId: String, rev: Int, place: String) = emit("viewed", cardId, rev, place)

    /** Button [button] (0 is the main one) was tapped and its link opened. */
    fun trackActed(cardId: String, rev: Int, place: String, button: Int) = emit("acted", cardId, rev, place, mapOf("button" to button))

    fun trackDismissed(cardId: String, rev: Int, place: String) = emit("dismissed", cardId, rev, place)

    private fun emit(action: String, cardId: String, rev: Int, place: String, extra: Map<String, Any> = emptyMap()) =
        AnalyticsEmit.event(
            EVENT,
            mapOf("action" to action, "surface" to SURFACE, "place" to place, "card_id" to cardId, "rev" to rev) + extra,
        )
}
