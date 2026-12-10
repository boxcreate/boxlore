package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.navigation.NavGraphWiring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Home's [entry] (the logo or the hero slide) opened the page of the campaign shown now. */
internal fun NavGraphWiring.openActiveCampaignPage(entry: CampaignEntry) {
    val campaign = container.campaigns.activeCampaign.value ?: return
    openCampaignPage(campaign, entry)
}

/** Home showed [entry] of the active campaign with Home resumed; see [reportCampaignShown]. */
internal fun NavGraphWiring.markCampaignShown(entry: CampaignEntry) {
    val campaigns = container.campaigns
    scope.launch(Dispatchers.IO) { reportCampaignShown(campaigns, entry) }
}

/**
 * Sends `campaign_action` `shown` for [entry] of the active campaign once per campaign id, rev and
 * entry on this install ([CampaignRepository.markShown]); [track] is the event.
 */
internal suspend fun reportCampaignShown(
    campaigns: CampaignRepository,
    entry: CampaignEntry,
    track: (id: String, rev: Int, entry: String) -> Unit = CampaignAnalyticsTracks::trackShown,
) {
    val campaign = campaigns.activeCampaign.value ?: return
    if (campaigns.markShown(entry)) track(campaign.key.id, campaign.key.rev, entry.wire)
}
