package cx.aswin.boxlore.campaign

import android.content.ComponentCallbacks2
import android.content.Context
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignOpensIn
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** The phone and app state a preload depends on, read when Home asks for one. */
internal data class CampaignPreloadConditions(
    /** The startup gate has released. */
    val startupReady: Boolean,
    /** A campaign entry (the logo or the hero) was on screen this session. */
    val entryShown: Boolean,
    /** How long Home has been idle, with no scroll or fling in progress. */
    val homeIdleMs: Long,
    val unmetered: Boolean,
    val lowRamDevice: Boolean,
    val dataSaver: Boolean,
    val batterySaver: Boolean,
) {
    /** Whether preparing a page now is cheap enough: never on a metered network, a low-RAM phone or in a saver mode. */
    fun allowPreload(): Boolean =
        startupReady && entryShown && homeIdleMs >= HOME_IDLE_MS && unmetered && !lowRamDevice && !dataSaver && !batterySaver

    companion object {
        const val HOME_IDLE_MS = 2_000L
    }
}

/**
 * Prepares at most one campaign page ahead of a tap, so it opens with no wait: process-scoped,
 * created over the application context and moved to the Activity when a route takes it
 * ([take]). Images stay blocked until then, so publishers' artwork loads only when the page opens.
 * The prepared page is released on memory pressure ([onTrimMemory]), after [BACKGROUND_RELEASE_MS]
 * in the background, or when its campaign leaves ([onActiveCampaigns]).
 *
 * Home asks for a preload ([preload]) once a campaign entry ships; until then nothing calls it.
 */
internal class CampaignPreloader(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val newSession: (ActiveCampaign) -> CampaignPageSession,
) {
    private var prepared: CampaignPageSession? = null
    private var backgroundRelease: Job? = null

    /** The key of the prepared page, if any. */
    val preparedKey: CampaignSpecKey? get() = prepared?.campaign?.key

    /**
     * Prepares [campaign]'s page with [environment] when [conditions] allow and nothing is prepared
     * for it yet. A page that opens in the browser is never prepared. Call on the main thread.
     */
    fun preload(campaign: ActiveCampaign, environment: JsonObject, conditions: CampaignPreloadConditions, online: Boolean) {
        if (campaign.opensIn != CampaignOpensIn.APP || !conditions.allowPreload() || !online) return
        if (prepared?.campaign?.key == campaign.key) return
        release()
        val session = newSession(campaign)
        session.updateEnvironment(environment)
        if (session.attach(appContext, visible = false) == null) {
            session.release()
            return
        }
        session.start(online = true)
        prepared = session
    }

    /** Hands over the prepared page for [key]; the caller owns it from now on. Null when none matches. */
    fun take(key: CampaignSpecKey): CampaignPageSession? {
        val session = prepared?.takeIf { it.campaign.key == key } ?: return null
        prepared = null
        // A preload that failed (offline, a timeout) starts over in the route instead of opening on its error.
        if (session.state.value != CampaignPageStatus.LOADING && session.state.value != CampaignPageStatus.READY) {
            session.release()
            return null
        }
        return session
    }

    /** The campaigns on this phone changed (a presentation boundary); a page prepared for one that left goes. */
    fun onActiveCampaigns(active: List<ActiveCampaign>) {
        if (prepared != null && active.none { it.key == prepared?.campaign?.key }) release()
    }

    /** Memory is running low, or the UI went to the background: the prepared page goes. */
    @Suppress("DEPRECATION") // The running levels are still delivered on the phones boxlore supports.
    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) release()
    }

    fun onAppBackground() {
        backgroundRelease?.cancel()
        backgroundRelease =
            scope.launch {
                delay(BACKGROUND_RELEASE_MS)
                release()
            }
    }

    fun onAppForeground() {
        backgroundRelease?.cancel()
        backgroundRelease = null
    }

    fun release() {
        prepared?.release()
        prepared = null
    }

    companion object {
        const val BACKGROUND_RELEASE_MS = 120_000L
    }
}
