package cx.aswin.boxlore.campaign

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignPageSignal
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's campaign pages: builds a [CampaignPageSession] for a route (the preloaded one when it
 * matches), sends `page_failed` once per open, and hands the page's `ended` and `missing` signals to
 * [CampaignRepository.onPageSignal], which applies them at the next presentation boundary, never
 * while the page or an entry is on screen. Built on first use, on the main thread.
 */
internal class CampaignPages(
    private val appContext: Context,
    private val campaigns: CampaignRepository,
    private val factory: CampaignPageFactory = CampaignWebViewPage,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val events =
        object : CampaignSessionEvents {
            override fun pageSignal(campaign: ActiveCampaign, signal: CampaignPageSignal) {
                scope.launch { withContext(Dispatchers.IO) { campaigns.onPageSignal(campaign.key.digest, signal) } }
            }

            override fun pageFailed(campaign: ActiveCampaign, failure: CampaignFailure) {
                CampaignAnalyticsTracks.trackPageFailed(campaign.key.id, campaign.key.rev, failure.wire)
            }
        }

    val preloader = CampaignPreloader(appContext, scope, ::newSession)

    init {
        appContext.registerComponentCallbacks(
            object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) = preloader.onTrimMemory(level)

                override fun onConfigurationChanged(newConfig: Configuration) = Unit

                @Deprecated("Deprecated in Java")
                override fun onLowMemory() = preloader.release()
            },
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = preloader.onAppForeground()

                override fun onStop(owner: LifecycleOwner) = preloader.onAppBackground()
            },
        )
        scope.launch { campaigns.activeCampaign.collect(preloader::onActiveCampaign) }
    }

    /** The session a campaign route opens with: the preloaded page for [campaign], or a new one. */
    fun sessionFor(campaign: ActiveCampaign): CampaignPageSession = preloader.take(campaign.key) ?: newSession(campaign)

    private fun newSession(campaign: ActiveCampaign) = CampaignPageSession(campaign, factory, scope, events)
}
