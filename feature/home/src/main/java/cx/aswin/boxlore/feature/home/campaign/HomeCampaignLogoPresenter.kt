package cx.aswin.boxlore.feature.home.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Decides which campaign logo Home draws. Each campaign the repository presents is decoded off the
 * main thread as soon as it arrives (for the first one, while Home's caches restore), then gets one
 * chance to show: Home's first snapshot, or Home's next start after it arrived. If its art isn't
 * decoded by then, or the phone is offline, Home keeps the wordmark until the next campaign, so the
 * logo never pops in or changes while Home is on screen. A withdrawn campaign leaves at the same
 * moments.
 *
 * Called on the main thread (the ViewModel's scope). [firstSnapshot] returns once Home's first
 * snapshot is ready.
 */
class HomeCampaignLogoPresenter(
    private val scope: CoroutineScope,
    private val decoder: CampaignLogoDecoder = CampaignArtFiles,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onFirstShown: (ActiveCampaign) -> Unit = { campaign ->
        CampaignAnalyticsTracks.trackShown(campaign.key.id, campaign.key.rev, CampaignEntry.LOGO.wire)
    },
    private val firstSnapshot: suspend () -> Unit,
) {
    private class Pending(val campaign: ActiveCampaign?, val art: Deferred<CampaignLogoArt?>?)

    private val shown = MutableStateFlow<HomeCampaignLogo?>(null)
    private var pending: Pending? = null
    private var firstSnapshotDone = false
    private var campaigns: HomeCampaigns? = null

    /** The logo Home draws in place of the wordmark, or null for the wordmark. */
    val logo: StateFlow<HomeCampaignLogo?> = shown.asStateFlow()

    /** Starts following [source]'s campaigns; null keeps the wordmark. Call once, as Home's caches start restoring. */
    fun start(source: HomeCampaigns?) {
        campaigns = source ?: return
        scope.launch {
            // The app may build its repository on first use, which touches storage: not on the main thread.
            val active = withContext(decodeDispatcher) { source.active }
            active.collect { campaign ->
                pending?.art?.cancel()
                val art = campaign?.takeIf { it.logo != null }?.let { scope.async(decodeDispatcher) { runCatching { decoder.decode(it) }.getOrNull() } }
                pending = Pending(campaign, art)
            }
        }
        scope.launch {
            firstSnapshot()
            firstSnapshotDone = true
            present()
        }
    }

    /** Home started (came on screen): a campaign that arrived since the last chance shows now, or not at all. */
    fun onHomeStarted() {
        if (firstSnapshotDone) present()
    }

    /** Reports `shown` once per boundary, and only the first time per campaign id, rev and entry. */
    fun onLogoShown(logo: HomeCampaignLogo) {
        if (logo.shownReported || !isActive(logo)) return
        logo.shownReported = true
        scope.launch { if (campaigns?.markShown(CampaignEntry.LOGO) == true) onFirstShown(logo.campaign) }
    }

    /** The logo is on screen with nothing over Home: the hint shows if this digest has a showing left. */
    fun onHintReady(logo: HomeCampaignLogo) {
        if (logo.hint != CampaignHintStep.UNASKED) return
        val source = campaigns
        if (source == null || !isActive(logo)) {
            logo.hint = CampaignHintStep.DONE
            return
        }
        logo.hint = CampaignHintStep.ASKING
        scope.launch {
            val allowed = source.noteHint(CampaignHint.SHOWING)
            if (logo.hint == CampaignHintStep.ASKING) logo.hint = if (allowed) CampaignHintStep.SHOW else CampaignHintStep.DONE
        }
    }

    /** The listener tapped the logo: the hint never shows for this campaign again. Returns the campaign to open. */
    fun onLogoClick(logo: HomeCampaignLogo): ActiveCampaign {
        logo.hint = CampaignHintStep.DONE
        if (isActive(logo)) scope.launch { campaigns?.noteHint(CampaignHint.TAPPED) }
        return logo.campaign
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun present() {
        val next = pending ?: return
        pending = null
        val art = next.art?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()
        next.art?.cancel()
        val campaign = next.campaign
        val logo = campaign?.logo
        val drawn = if (campaign != null && logo != null && art != null) HomeCampaignLogo(campaign, logo, art) else null
        // Offline at the boundary: the page couldn't open, so the wordmark stays.
        shown.value = drawn?.takeIf { campaigns?.isOnline() == true }
    }

    /** Counts and hints go to the repository's active campaign, so only while it is still this one. */
    private fun isActive(logo: HomeCampaignLogo): Boolean = campaigns?.active?.value?.key == logo.campaign.key
}
