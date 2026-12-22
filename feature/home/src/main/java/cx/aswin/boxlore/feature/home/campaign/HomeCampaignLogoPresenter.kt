package cx.aswin.boxlore.feature.home.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignLineup
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Decides which campaign logo Home draws. The logo changes only at the repository's presentation
 * boundaries (a new Activity, or a return after a long absence), never at Home's own starts, pops,
 * back previews, resizes or recreations.
 *
 * Each boundary's campaign is decoded off the main thread as soon as it arrives. Before Home's first
 * snapshot, the latest boundary shows with that snapshot only if its art is ready, so the splash never
 * waits. A later boundary shows once its art is ready, within [boundaryGraceMs]; art that is later
 * still keeps the wordmark for that boundary, and keeps decoding so the same campaign shows at the
 * next one. A withdrawn or ended campaign leaves at its boundary.
 *
 * Called on the main thread (the ViewModel's scope). [firstSnapshot] returns once Home's first
 * snapshot is ready.
 */
@Suppress("LongParameterList") // Each seam is one its tests replace.
class HomeCampaignLogoPresenter(
    private val scope: CoroutineScope,
    private val decoder: CampaignLogoDecoder = CampaignArtFiles,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onFirstShown: (ActiveCampaign) -> Unit = { campaign ->
        CampaignAnalyticsTracks.trackShown(campaign.key.id, campaign.key.rev, CampaignEntry.LOGO.wire)
    },
    private val boundaryGraceMs: Long = BOUNDARY_GRACE_MS,
    private val firstSnapshot: suspend () -> Unit,
) {
    /** The decode of one campaign's art, kept so a later boundary with the same campaign reuses it. */
    private class Decode(val campaign: ActiveCampaign, val art: Deferred<CampaignLogoArt?>)

    private val shown = MutableStateFlow<HomeCampaignLogo?>(null)
    private var decode: Decode? = null
    private var campaigns: HomeCampaigns? = null

    /** The logo Home draws in place of the wordmark, or null for the wordmark. */
    val logo: StateFlow<HomeCampaignLogo?> = shown.asStateFlow()

    /** Starts following [source]'s boundaries; null keeps the wordmark. Call once, as Home's caches start restoring. */
    fun start(source: HomeCampaigns?) {
        campaigns = source ?: return
        scope.launch {
            // The app may build its repository on first use, which touches storage: not on the main thread.
            val lineup = withContext(decodeDispatcher) { source.lineup }
            // A × changes the lineup within a boundary, never its logo.
            val boundaries = lineup.map { it.logoBoundary() }.distinctUntilChanged()
            var latest: CampaignBoundary? = null
            val early = launch {
                boundaries.collect { boundary ->
                    latest = boundary
                    artFor(boundary.campaign)
                }
            }
            firstSnapshot()
            early.cancel()
            val first = latest ?: lineup.value.logoBoundary()
            // The decode this boundary already started, finished or not; a failed one waits for the next boundary.
            val started = decode?.takeIf { it.campaign == first.campaign }?.art ?: artFor(first.campaign)
            show(first.campaign, started?.readyArt())
            boundaries.filter { it.number > first.number }.collectLatest { boundary ->
                val art = artFor(boundary.campaign)?.let { pending -> withTimeoutOrNull(boundaryGraceMs) { pending.await() } }
                show(boundary.campaign, art)
            }
        }
    }

    /** Reports `shown` once per boundary, and only the first time per campaign id, rev and entry. */
    fun onLogoShown(logo: HomeCampaignLogo) {
        if (logo.shownReported || !isActive(logo)) return
        logo.shownReported = true
        scope.launch { if (campaigns?.markShown(CampaignEntry.LOGO, logo.campaign.key) == true) onFirstShown(logo.campaign) }
    }

    /**
     * The logo is on screen with nothing over Home: the hint shows if this digest has a showing left.
     * A campaign without a hint never asks, so no showing is counted.
     */
    fun onHintReady(logo: HomeCampaignLogo) {
        if (logo.hint != CampaignHintStep.UNASKED) return
        val source = campaigns
        if (source == null || !isActive(logo) || logo.logo.tapHint == null) {
            logo.hint = CampaignHintStep.DONE
            return
        }
        logo.hint = CampaignHintStep.ASKING
        scope.launch {
            val allowed = source.noteHint(CampaignHint.SHOWING, logo.campaign.key)
            if (logo.hint == CampaignHintStep.ASKING) logo.hint = if (allowed) CampaignHintStep.SHOW else CampaignHintStep.DONE
        }
    }

    /**
     * The listener tapped the logo: the hint never shows for this campaign again. Returns the campaign
     * to open, or null when the repository has already moved past it (it leaves at this boundary).
     */
    fun onLogoClick(logo: HomeCampaignLogo): ActiveCampaign? {
        logo.hint = CampaignHintStep.DONE
        if (!isActive(logo)) return null
        scope.launch { campaigns?.noteHint(CampaignHint.TAPPED, logo.campaign.key) }
        return logo.campaign
    }

    /**
     * The decode of [campaign]'s logo art: the one already running or done for it, or a new one. Art
     * whose animated WebP has played and been let go ([CampaignLogoArt.spent]) is decoded again, so a
     * later boundary plays it as it plays a Lottie.
     */
    private fun artFor(campaign: ActiveCampaign?): Deferred<CampaignLogoArt?>? {
        val current = decode
        if (campaign?.logo == null) {
            current?.art?.cancel()
            decode = null
            return null
        }
        if (current != null && current.campaign == campaign && current.art.reusable()) return current.art
        current?.art?.cancel()
        val art = scope.async(decodeDispatcher) { runCatching { decoder.decode(campaign) }.getOrNull() }
        decode = Decode(campaign, art)
        return art
    }

    private fun show(campaign: ActiveCampaign?, art: CampaignLogoArt?) {
        val logo = campaign?.logo
        shown.value = if (campaign != null && logo != null && art != null) HomeCampaignLogo(campaign, logo, art) else null
    }

    /** Counts, hints and taps are for the logo of the current boundary, so only while it is still this one. */
    private fun isActive(logo: HomeCampaignLogo): Boolean = campaigns?.lineup?.value?.logo?.campaign?.key == logo.campaign.key

    private fun CampaignLineup.logoBoundary() = CampaignBoundary(number, logo?.campaign)

    companion object {
        /** How long a boundary after Home's first snapshot waits for its art before keeping the wordmark. */
        const val BOUNDARY_GRACE_MS: Long = 1_000L
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun Deferred<CampaignLogoArt?>.readyArt(): CampaignLogoArt? = if (isCompleted && !isCancelled) getCompleted() else null

/** A decode that ended without art (a failure or a cancel) is tried again at the next boundary. */
private fun Deferred<CampaignLogoArt?>.failed(): Boolean = isCompleted && readyArt() == null

/** Whether a later boundary may draw this decode: not failed, and its animated WebP not yet played and let go. */
private fun Deferred<CampaignLogoArt?>.reusable(): Boolean = !failed() && readyArt()?.spent != true
