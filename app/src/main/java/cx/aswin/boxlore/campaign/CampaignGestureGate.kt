package cx.aswin.boxlore.campaign

/**
 * The listener's own activations of the page: a tap, a confirm key or an accessibility click a
 * service performs, recorded natively by [CampaignActivationContainer] and [CampaignWebView], so page
 * script can't fake one. Each
 * activation admits one gated call (open a screen, play, share, follow a link) within [WINDOW_MS].
 */
internal class CampaignGestureGate(private val clock: () -> Long) {
    private var activatedAtMs: Long? = null

    fun record() {
        activatedAtMs = clock()
    }

    /** Drops an unused activation: a new document never inherits a tap made on the last one. */
    fun clear() {
        activatedAtMs = null
    }

    /** Whether a recent activation is still unused; using it spends it. */
    fun consume(): Boolean {
        val at = activatedAtMs ?: return false
        activatedAtMs = null
        return clock() - at in 0..WINDOW_MS
    }

    companion object {
        const val WINDOW_MS = 1_000L
    }
}

/**
 * The bridge's rate limits: at most [MAX_MESSAGES] messages in [MESSAGE_WINDOW_MS], and at most one
 * gated call or close per [ACTION_SPACING_MS].
 */
internal class CampaignRateLimits(private val clock: () -> Long) {
    private val messages = ArrayDeque<Long>()
    private var lastActionMs: Long? = null

    /** Counts one message; false once the window is full. */
    fun allowMessage(): Boolean {
        val now = clock()
        while (messages.isNotEmpty() && now - messages.first() >= MESSAGE_WINDOW_MS) messages.removeFirst()
        if (messages.size >= MAX_MESSAGES) return false
        messages.addLast(now)
        return true
    }

    fun canAct(): Boolean = lastActionMs?.let { clock() - it >= ACTION_SPACING_MS } ?: true

    fun acted() {
        lastActionMs = clock()
    }

    companion object {
        const val MAX_MESSAGES = 30
        const val MESSAGE_WINDOW_MS = 10_000L
        const val ACTION_SPACING_MS = 1_000L
    }
}
