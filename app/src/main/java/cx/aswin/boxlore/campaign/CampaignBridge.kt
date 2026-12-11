package cx.aswin.boxlore.campaign

import java.net.URI
import kotlinx.serialization.json.JsonObject

/** One message as the web view delivered it, with the state of the page and its host at that moment. */
internal data class CampaignInbound(
    val data: String?,
    val sourceOrigin: String,
    val isMainFrame: Boolean,
    /** The web view's current address. */
    val pageUrl: String?,
    /** The campaign route is resumed and the page is the visible host. */
    val hostResumed: Boolean,
)

/** What to answer ([reply], null for none) and what to do ([effect]). */
internal data class CampaignBridgeResult(val reply: String? = null, val effect: CampaignEffect? = null) {
    companion object {
        val DROPPED = CampaignBridgeResult()
    }
}

/**
 * The app side of the campaign page bridge, for one page of campaign [campaignId]. Pure: the
 * session feeds it messages and activations and carries out its effects.
 *
 * - Every message must come from the main frame of `https://boxlore.in` while the web view shows a
 *   path under `/c/<id>/`; anything else is dropped without an answer.
 * - Until a `hello` naming [campaignId] (or a `missing` hello) arrives for the current load, every
 *   other message is dropped. A main-frame navigation ([onMainFrameNavigation]) starts over.
 * - `hello` and `ready` also work while the page is preloaded; actions need the route resumed.
 * - `openScreen`, `playEpisode` and `share` need a recent activation ([onActivation]); `close`
 *   doesn't, because Back closes the page anyway. All four are limited to one a second.
 * - There is no `track` call: analytics only come from native actions.
 */
internal class CampaignBridge(
    private val campaignId: String,
    private val clock: () -> Long,
    /** The current environment, for `getEnvironment`. */
    private val environment: () -> JsonObject,
) {
    private val gestures = CampaignGestureGate(clock)
    private val limits = CampaignRateLimits(clock)

    /** The current load's hello, or null before it. */
    var pageKind: CampaignPageKind? = null
        private set

    /** A main-frame navigation began: the next page must say hello again and gets no earlier tap. */
    fun onMainFrameNavigation() {
        pageKind = null
        gestures.clear()
    }

    fun onActivation() = gestures.record()

    /** Spends an activation for a gated navigation the page started (a link), within the action limit. */
    fun allowGatedNavigation(): Boolean = gated { true } != null

    fun receive(inbound: CampaignInbound): CampaignBridgeResult {
        if (!passesGate(inbound)) return CampaignBridgeResult.DROPPED
        val request =
            when (val parsed = CampaignBridgeProtocol.parse(inbound.data)) {
                CampaignBridgeProtocol.Parsed.Unreadable -> return CampaignBridgeResult.DROPPED
                // Answering costs from the same budget as any message, so unsupported ones can't flood replies.
                is CampaignBridgeProtocol.Parsed.Unsupported ->
                    return refuse(parsed.id, if (limits.allowMessage()) CampaignBridgeError.UNSUPPORTED else CampaignBridgeError.RATE_LIMITED)
                is CampaignBridgeProtocol.Parsed.Request -> parsed.request
            }
        if (request.type != HELLO && pageKind == null) return CampaignBridgeResult.DROPPED
        if (!limits.allowMessage()) return refuse(request.id, CampaignBridgeError.RATE_LIMITED)
        return when (request.type) {
            HELLO -> hello(request)
            "ready" -> ready(request)
            "getEnvironment" -> CampaignBridgeResult(CampaignBridgeProtocol.ok(request.id, environment()))
            else -> if (inbound.hostResumed) action(request) else CampaignBridgeResult.DROPPED
        }
    }

    private fun hello(request: CampaignRequest): CampaignBridgeResult {
        val kind = CampaignPageKind.fromWire(request.args.string("kind")) ?: return refuse(request.id, CampaignBridgeError.INVALID_ARGS)
        // A missing page can't know which campaign it stands in for; the address gate already matched.
        if (kind != CampaignPageKind.MISSING && request.args.string("campaignId") != campaignId) return CampaignBridgeResult.DROPPED
        pageKind = kind
        return CampaignBridgeResult(CampaignBridgeProtocol.ok(request.id, environment()), CampaignEffect.Hello(kind))
    }

    private fun ready(request: CampaignRequest): CampaignBridgeResult =
        if (pageKind == CampaignPageKind.PAGE) {
            CampaignBridgeResult(CampaignBridgeProtocol.ok(request.id), CampaignEffect.Ready)
        } else {
            refuse(request.id, CampaignBridgeError.NOT_ALLOWED)
        }

    private fun action(request: CampaignRequest): CampaignBridgeResult {
        if (request.type == "close") {
            if (!limits.canAct()) return refuse(request.id, CampaignBridgeError.RATE_LIMITED)
            limits.acted()
            return CampaignBridgeResult(CampaignBridgeProtocol.ok(request.id), CampaignEffect.Close)
        }
        // Only a live campaign page opens screens, plays or shares; an ended or missing page can only close.
        if (pageKind != CampaignPageKind.PAGE) return refuse(request.id, CampaignBridgeError.NOT_ALLOWED)
        val effect =
            when (request.type) {
                "openScreen" -> CampaignActions.openScreen(request.args)
                "playEpisode" -> CampaignActions.playEpisode(request.args)
                "share" -> CampaignActions.share(request.args)?.let(CampaignEffect::Share)
                else -> return refuse(request.id, CampaignBridgeError.UNSUPPORTED)
            } ?: return refuse(request.id, CampaignBridgeError.INVALID_ARGS)
        if (!limits.canAct()) return refuse(request.id, CampaignBridgeError.RATE_LIMITED)
        return gated { CampaignBridgeResult(CampaignBridgeProtocol.ok(request.id), effect) } ?: refuse(request.id, CampaignBridgeError.NOT_ALLOWED)
    }

    /** [allowed] when an activation is waiting and the action limit allows it; null otherwise. */
    private fun <T> gated(allowed: () -> T): T? {
        if (!limits.canAct() || !gestures.consume()) return null
        limits.acted()
        return allowed()
    }

    private fun passesGate(inbound: CampaignInbound): Boolean {
        if (!inbound.isMainFrame || inbound.sourceOrigin != CampaignBridgeProtocol.ORIGIN) return false
        val url = inbound.pageUrl ?: return false
        return isUnderCampaignPath(url, campaignId)
    }

    private fun refuse(id: String, error: CampaignBridgeError) = CampaignBridgeResult(CampaignBridgeProtocol.error(id, error))

    private companion object {
        const val HELLO = "hello"
    }
}

/** Whether [url] is on `https://boxlore.in` (no port or user info) at `/c/<campaignId>` or under `/c/<campaignId>/`. */
internal fun isUnderCampaignPath(url: String, campaignId: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val bare = uri.rawUserInfo == null && uri.port == -1
    val origin = uri.scheme == "https" && uri.host == CampaignBridgeProtocol.ORIGIN.removePrefix("https://")
    val path = uri.rawPath.orEmpty()
    return origin && bare && (path == "/c/$campaignId" || path.startsWith("/c/$campaignId/"))
}

/**
 * Whether [url] is the page at [pageUrl] itself, at most with a different `#` part (no query, port or
 * user info). boxlore.in serves a page at one address and redirects the others to it, so a path with
 * or without its trailing `/`, `.html` or `/index.html` is the same page.
 */
internal fun isSamePage(url: String, pageUrl: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val page = runCatching { URI(pageUrl) }.getOrNull() ?: return false
    val bare = uri.rawUserInfo == null && uri.port == -1 && uri.rawQuery == null
    val sameHost = uri.scheme == "https" && page.scheme == "https" && uri.host != null && uri.host == page.host
    val pageBare = page.rawUserInfo == null && page.port == -1 && page.rawQuery == null && page.rawFragment == null
    return bare && sameHost && pageBare && servedPath(uri.rawPath) == servedPath(page.rawPath)
}

/** [path] without the parts the host drops when it redirects: a trailing `/index.html`, `.html` or `/`. */
private fun servedPath(path: String?): String = path.orEmpty().removeSuffix("/index.html").removeSuffix(".html").removeSuffix("/")
