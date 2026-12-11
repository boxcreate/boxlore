package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import kotlinx.coroutines.flow.StateFlow

/** Home's view of [CampaignRepository]: its presentation boundaries, shown marks and hint counts. */
internal class AppHomeCampaigns(repository: () -> CampaignRepository) : HomeCampaigns {
    private val campaigns by lazy(repository)

    override val boundaries: StateFlow<CampaignBoundary> get() = campaigns.boundaries

    override suspend fun markShown(entry: CampaignEntry): Boolean = campaigns.markShown(entry) != null

    override suspend fun noteHint(event: CampaignHint): Boolean = campaigns.noteHint(event)
}
