package cx.aswin.boxlore.campaign

import android.content.Context
import android.view.View
import android.view.ViewGroup
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignPageSignal
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject

/** What the campaign route shows over (or instead of) the page. */
internal enum class CampaignPageStatus {
    /** The native placeholder, until a bridged page says hello and ready, or a plain page has loaded and named itself. */
    LOADING,

    /** The page itself. */
    READY,

    /** Offline with no cached copy: Try again and Close. */
    OFFLINE,

    /** It couldn't load, or never showed itself: Try again and Close. */
    ERROR,

    /** The page says the campaign ended: Close. */
    ENDED,

    /** No page at this address: Close. */
    UNAVAILABLE,
}

/** Where page actions go: the campaign route while it is resumed. */
internal fun interface CampaignHost {
    fun perform(effect: CampaignEffect)
}

/** What a session reports outside itself: the page-side signal and failures (logged once per open). */
internal interface CampaignSessionEvents {
    fun pageSignal(campaign: ActiveCampaign, signal: CampaignPageSignal)

    fun pageFailed(campaign: ActiveCampaign, failure: CampaignFailure)
}

/**
 * One campaign page for one visit: the page view, its bridge and what the route shows. It outlives
 * the route's composition (the route's ViewModel owns it, or [CampaignPreloader] until a route takes
 * it), so leaving for a show and coming back, resizing, folding or recreating the Activity keeps the
 * same page and its scroll position. Everything runs on the main thread.
 *
 * - The page is created on the first [attach] (the route calls it once its entry is resumed, after
 *   the enter transition) or by a preload, and loaded once ([start]); [retry] loads it again.
 * - A page under `/c/<id>/` is bridged: it shows once it says `hello` and `ready`. Any other boxlore.in
 *   page is plain: it never gets the bridge and shows once its main frame has loaded on the page's
 *   address and its `og:url` (or canonical link) names that page; otherwise it is unavailable.
 * - Online loads give up after [LOAD_TIMEOUT_MS]; a page that finished loading but didn't show itself
 *   (no matching `hello` and `ready`) within [HANDSHAKE_TIMEOUT_MS] shows the error state. It is never revealed anyway.
 * - Page actions reach the [CampaignHost] bound while the route is resumed; without one they are dropped.
 */
@Suppress("TooManyFunctions") // One visit's whole page life: loads, handshake, failures and the frame colour.
internal class CampaignPageSession(
    val campaign: ActiveCampaign,
    private val factory: CampaignPageFactory,
    private val scope: CoroutineScope,
    private val events: CampaignSessionEvents,
    // Monotonic, so a wall-clock change never stretches or skips the activation window and action limit.
    clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private val status = MutableStateFlow(CampaignPageStatus.LOADING)
    private val color = MutableStateFlow<Int?>(null)
    private val generation = MutableStateFlow(0)
    private var environment = JsonObject(emptyMap())
    private val bridge = CampaignBridge(campaign.key.id, clock) { environment }

    /** Under `/c/<id>/`: the page gets the bridge and must say hello and ready. */
    private val bridged = isUnderCampaignPath(campaign.pageUrl, campaign.key.id)

    /** A page outside `/c/<id>/`: no bridge, so the app frames it in its own colour and closes it with a swipe down. */
    val isPlainPage: Boolean get() = !bridged
    private var page: CampaignPage? = null
    private var host: CampaignHost? = null
    private var sendEvent: ((String) -> Unit)? = null
    private var timeout: Job? = null
    private var colorWatch: Job? = null
    private var failureLogged = false

    /** Opened in a route (a preload isn't); failures are logged only from then, once per open. */
    private var opened = false
    private var pendingFailure: CampaignFailure? = null
    private var released = false

    /** How many times the page was loaded in this visit. */
    private var loads = 0

    val state: StateFlow<CampaignPageStatus> = status.asStateFlow()

    /**
     * A plain page's own colour (opaque ARGB), read as it shows and every [PAGE_COLOR_INTERVAL_MS]
     * while it is shown in a resumed route (a page may change it as it plays); null while loading or
     * when it names none.
     */
    val pageColor: StateFlow<Int?> = color.asStateFlow()

    /** Whether the page view exists (preloaded, or opened earlier in this visit). */
    val hasPage: Boolean get() = page != null

    /** Goes up when a crashed page is replaced by a new view, so the host attaches the new one. */
    val pageGeneration: StateFlow<Int> = generation.asStateFlow()

    /** How the host shows the page while it rests; what a picture of it is kept with. */
    var showing: CampaignPageShowing? = null

    /**
     * The page as it was when it last opened a screen on top of itself. Its view leaves the window under
     * that screen and comes back empty, so the host shows this until the page has drawn again. Null
     * before that, and once the page is back.
     */
    var left: CampaignPageLeft? = null
        private set

    /** The page view, created on first use and moved to [context]; null when the web view can't be built. */
    fun attach(context: Context, visible: Boolean = true): View? {
        if (released) return null
        if (visible) opened = true
        val current = page ?: create(context) ?: return null
        current.rebind(context)
        if (visible) {
            current.allowImages()
            pendingFailure?.let(::logFailure)
        }
        (current.view.parent as? ViewGroup)?.removeView(current.view)
        return current.view
    }

    /** Loads the page once per visit; later calls do nothing. */
    fun start(online: Boolean) {
        if (loads == 0) load(online)
    }

    /** Try again from the offline or error state; a page whose renderer crashed is built again in [context]. */
    fun retry(context: Context, online: Boolean) {
        if (released) return
        if (page == null) {
            create(context) ?: return
            generation.value++
        }
        load(online)
    }

    /** The current environment; pushed to a page that has said hello. */
    fun updateEnvironment(next: JsonObject) {
        if (next == environment) return
        environment = next
        sendEvent?.invoke(CampaignBridgeProtocol.event("environment", next))
    }

    /** Whether the page's document can still scroll up; a downward drag at its top closes a plain page. */
    val canScrollUp: Boolean get() = page?.canScrollUp() == true

    fun bindHost(next: CampaignHost?) {
        host = next
        if (next != null) left = null
        watchPageColor()
    }

    /** Returns once the page, back on screen, is ready to draw itself; at once when there is no page. */
    suspend fun awaitReadyToDraw() {
        val current = page ?: return
        suspendCancellableCoroutine { waiting -> current.whenReadyToDraw { if (waiting.isActive) waiting.resume(Unit) } }
    }

    /** Destroys the page; the session is done. */
    fun release() {
        released = true
        timeout?.cancel()
        colorWatch?.cancel()
        host = null
        sendEvent = null
        left = null
        page?.destroy()
        page = null
    }

    private fun create(context: Context): CampaignPage? {
        val created = runCatching { factory.create(context, listener, bridged) }.getOrNull()
        if (created == null) fail(CampaignFailure.WEBVIEW_UNAVAILABLE)
        page = created
        return created
    }

    private fun load(online: Boolean) {
        val current = page ?: return
        loads++
        status.value = CampaignPageStatus.LOADING
        color.value = null
        bridge.onMainFrameNavigation()
        sendEvent = null
        current.load(campaign.pageUrl, environment.toString(), cacheOnly = !online)
        // A cache-only load usually answers at once, but a stuck cached page still ends in a state.
        schedule(LOAD_TIMEOUT_MS, if (online) CampaignFailure.TIMEOUT else CampaignFailure.OFFLINE)
    }

    private fun schedule(afterMs: Long?, failure: CampaignFailure) {
        timeout?.cancel()
        timeout = afterMs?.let { delayMs ->
            scope.launch {
                delay(delayMs)
                if (status.value == CampaignPageStatus.LOADING) fail(failure)
            }
        }
    }

    private fun fail(failure: CampaignFailure) {
        timeout?.cancel()
        status.value =
            when (failure) {
                CampaignFailure.OFFLINE -> CampaignPageStatus.OFFLINE
                CampaignFailure.ENDED -> CampaignPageStatus.ENDED
                CampaignFailure.MISSING -> CampaignPageStatus.UNAVAILABLE
                else -> CampaignPageStatus.ERROR
            }
        if (opened) logFailure(failure) else pendingFailure = failure
    }

    private fun logFailure(failure: CampaignFailure) {
        pendingFailure = null
        if (failureLogged) return
        failureLogged = true
        events.pageFailed(campaign, failure)
    }

    private fun handle(effect: CampaignEffect) {
        when (effect) {
            is CampaignEffect.Hello -> hello(effect.kind)
            CampaignEffect.Ready -> reveal()
            else -> host?.let { perform(effect, it) }
        }
    }

    private fun perform(effect: CampaignEffect, target: CampaignHost) {
        if (effect is CampaignEffect.Navigate) keepPicture()
        target.perform(effect)
    }

    /** Asked for before the other screen opens, while the page is still whole and at rest. */
    private fun keepPicture() {
        val current = page ?: return
        val shown = showing ?: return
        val load = loads
        current.takePicture { picture -> if (page === current && load == loads) left = picture?.let { CampaignPageLeft(it, shown) } }
    }

    private fun reveal() {
        timeout?.cancel()
        if (status.value == CampaignPageStatus.LOADING) status.value = CampaignPageStatus.READY
        watchPageColor()
    }

    /**
     * While a plain page is shown and its route resumed, reads its colour again every
     * [PAGE_COLOR_INTERVAL_MS]; stops once it is hidden, covered or loading again, and starts again
     * on the next reveal or resume.
     */
    private fun watchPageColor() {
        if (bridged || colorWatch?.isActive == true || !watchingColor) return
        colorWatch =
            scope.launch {
                while (true) {
                    delay(PAGE_COLOR_INTERVAL_MS)
                    val current = page
                    if (current == null || !watchingColor) break
                    val load = loads
                    current.readPageColor { next ->
                        // A page that names no colour for a moment keeps the last one.
                        val sameLoad = load == loads && page === current
                        if (next != null && sameLoad && watchingColor) color.value = next
                    }
                }
            }
    }

    private val watchingColor: Boolean get() = !released && host != null && status.value == CampaignPageStatus.READY

    private fun hello(kind: CampaignPageKind) {
        when (kind) {
            CampaignPageKind.PAGE -> Unit
            CampaignPageKind.ENDED -> {
                events.pageSignal(campaign, CampaignPageSignal.ENDED)
                fail(CampaignFailure.ENDED)
            }
            CampaignPageKind.MISSING -> {
                events.pageSignal(campaign, CampaignPageSignal.MISSING)
                fail(CampaignFailure.MISSING)
            }
        }
    }

    private val listener =
        object : CampaignPageListener {
            override fun onMessage(data: String?, sourceOrigin: String, isMainFrame: Boolean, reply: (String) -> Unit) {
                // A plain page is never offered the bridge; anything that still arrives is dropped unanswered.
                if (!bridged) return
                val inbound = CampaignInbound(data, sourceOrigin, isMainFrame, page?.currentUrl(), hostResumed = host != null)
                val result = bridge.receive(inbound)
                if (result.effect is CampaignEffect.Hello) sendEvent = reply
                result.reply?.let(reply)
                result.effect?.let(::handle)
            }

            override fun shouldCancelNavigation(url: String, isMainFrame: Boolean): Boolean =
                when (val decision = CampaignNavigationPolicy.decide(url, campaign.key.id, campaign.pageUrl, isMainFrame)) {
                    CampaignNavigation.Allow -> false
                    CampaignNavigation.Block -> true
                    is CampaignNavigation.Gated -> {
                        val target = host
                        if (target != null && bridge.allowGatedNavigation()) perform(decision.effect, target)
                        true
                    }
                }

            override fun onMainFrameStarted() {
                bridge.onMainFrameNavigation()
                sendEvent = null
            }

            override fun onMainFrameFinished() {
                if (status.value != CampaignPageStatus.LOADING) return
                // A bridged page (or a plain one that went elsewhere) gets a short while longer to show itself,
                // then the error state.
                schedule(HANDSHAKE_TIMEOUT_MS, CampaignFailure.NO_HANDSHAKE)
                val current = page ?: return
                if (!bridged && current.currentUrl()?.let { isSamePage(it, campaign.pageUrl) } == true) confirmPlainPage(current)
            }

            /**
             * boxlore.in answers any unknown address with its web player, so a plain page that loaded on its own
             * address shows only once the document names that page as its own; otherwise it is missing. It
             * shows with its own colour, read just before.
             */
            private fun confirmPlainPage(current: CampaignPage) {
                val load = loads
                current.readDeclaredUrl { declared ->
                    if (!stillLoading(load, current)) return@readDeclaredUrl
                    if (declared != null && isSamePage(declared, campaign.pageUrl)) {
                        current.readPageColor { pageColor ->
                            if (stillLoading(load, current)) {
                                color.value = pageColor
                                reveal()
                            }
                        }
                    } else {
                        hello(CampaignPageKind.MISSING)
                    }
                }
            }

            /** The same load of the same page, still waiting to show. */
            private fun stillLoading(load: Int, current: CampaignPage): Boolean =
                load == loads && page === current && status.value == CampaignPageStatus.LOADING

            override fun onMainFrameFailed(failure: CampaignFailure) {
                // A web view whose renderer is gone can't be used again; Try again builds a new one.
                if (failure == CampaignFailure.RENDERER_GONE) {
                    sendEvent = null
                    page?.destroy()
                    page = null
                }
                fail(failure)
            }

            override fun onActivation() = bridge.onActivation()
        }

    companion object {
        const val LOAD_TIMEOUT_MS = 15_000L
        const val HANDSHAKE_TIMEOUT_MS = 10_000L

        /** Short enough that the frame follows a page's own colour change (a scene turning dark) within its CSS transition. */
        const val PAGE_COLOR_INTERVAL_MS = 500L
    }
}
