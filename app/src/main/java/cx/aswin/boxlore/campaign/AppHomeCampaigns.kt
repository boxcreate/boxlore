package cx.aswin.boxlore.campaign

import android.content.Context
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import kotlinx.coroutines.flow.StateFlow

/** Home's view of [CampaignRepository], with the phone's network state for the offline-at-start rule. */
internal class AppHomeCampaigns(
    private val context: Context,
    repository: () -> CampaignRepository,
) : HomeCampaigns {
    private val campaigns by lazy(repository)

    override val active: StateFlow<ActiveCampaign?> get() = campaigns.activeCampaign

    override fun isOnline(): Boolean = CampaignDeviceState.read(context).online

    override suspend fun markShown(entry: CampaignEntry): Boolean = campaigns.markShown(entry)

    override suspend fun noteHint(event: CampaignHint): Boolean = campaigns.noteHint(event)
}
