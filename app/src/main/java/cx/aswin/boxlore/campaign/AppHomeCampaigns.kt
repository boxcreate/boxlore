package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import kotlinx.coroutines.flow.StateFlow

/**
 * Home's view of [CampaignRepository]: its presentation boundaries and presence, shown marks, hint
 * counts, the hero's sessions and the ×s, sending `campaign_action` `hidden` and `capped` as they happen.
 */
internal class AppHomeCampaigns(
    repository: () -> CampaignRepository,
    private val onHidden: (id: String, rev: Int, surface: String, outcome: String) -> Unit = CampaignAnalyticsTracks::trackHidden,
    private val onCapped: (id: String, rev: Int) -> Unit = CampaignAnalyticsTracks::trackCapped,
) : HomeCampaigns {
    private val campaigns by lazy(repository)

    override val boundaries: StateFlow<CampaignBoundary> get() = campaigns.boundaries

    override val presence: StateFlow<CampaignPresence?> get() = campaigns.presence

    override suspend fun markShown(entry: CampaignEntry): Boolean = campaigns.markShown(entry) != null

    override suspend fun noteHint(event: CampaignHint): Boolean = campaigns.noteHint(event)

    // The repository returns the campaign it acted on, so a boundary meanwhile never names another one.
    override suspend fun noteHeroSeen() {
        campaigns.noteHeroSeen()?.let { key -> onCapped(key.id, key.rev) }
    }

    override suspend fun close(surface: CampaignSurface): CampaignHeroOutcome? {
        val closed = campaigns.close(surface) ?: return null
        onHidden(closed.key.id, closed.key.rev, surface.wire, closed.outcome.wire)
        return closed.outcome
    }

    override suspend fun undoClose(surface: CampaignSurface): Boolean = campaigns.undoClose(surface)
}
