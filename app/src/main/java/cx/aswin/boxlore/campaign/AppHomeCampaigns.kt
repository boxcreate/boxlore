package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import kotlinx.coroutines.flow.StateFlow

/**
 * Home's view of [CampaignRepository]: its presentation boundaries and presence, shown marks, hint
 * counts, the hero's sessions and the ×s, sending `campaign_action` `hidden`, `unhidden` and `capped`
 * as they happen.
 */
internal class AppHomeCampaigns(
    repository: () -> CampaignRepository,
    private val onHidden: (id: String, rev: Int, surface: String, outcome: String) -> Unit = CampaignAnalyticsTracks::trackHidden,
    private val onCapped: (id: String, rev: Int) -> Unit = CampaignAnalyticsTracks::trackCapped,
    private val onUnhidden: (id: String, rev: Int, surface: String) -> Unit = CampaignAnalyticsTracks::trackUnhidden,
) : HomeCampaigns {
    private val campaigns by lazy(repository)

    override val boundaries: StateFlow<CampaignBoundary> get() = campaigns.boundaries

    override val presence: StateFlow<CampaignPresence?> get() = campaigns.presence

    override suspend fun markShown(entry: CampaignEntry): Boolean = campaigns.markShown(entry) != null

    override suspend fun noteHint(event: CampaignHint): Boolean = campaigns.noteHint(event)

    // The repository acts only on the campaign and boundary Home showed, and returns the one it acted on.
    override suspend fun noteHeroSeen(key: CampaignSpecKey, boundary: Int) {
        campaigns.noteHeroSeen(key, boundary)?.let { counted -> onCapped(counted.id, counted.rev) }
    }

    override suspend fun close(surface: CampaignSurface, key: CampaignSpecKey, boundary: Int): CampaignHeroOutcome? {
        val closed = campaigns.close(surface, key, boundary) ?: return null
        onHidden(closed.key.id, closed.key.rev, surface.wire, closed.outcome.wire)
        return closed.outcome
    }

    // Names the campaign the repository restored, never whichever one is active by the time it answers.
    override suspend fun undoClose(surface: CampaignSurface): Boolean {
        val restored = campaigns.undoClose(surface) ?: return false
        onUnhidden(restored.id, restored.rev, surface.wire)
        return true
    }
}
