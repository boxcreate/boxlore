package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignRepository
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.navigation.NavGraphWiring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Home showed [entry] of the active campaign with Home resumed; see [reportCampaignShown]. */
internal fun NavGraphWiring.markCampaignShown(entry: CampaignEntry) {
    val campaigns = container.campaigns
    scope.launch(Dispatchers.IO) { reportCampaignShown(campaigns, entry) }
}

/**
 * Sends `campaign_action` `shown` for [entry] of the active campaign once per campaign id, rev and
 * entry on this install ([CampaignRepository.markShown]); [track] is the event, with the pill's
 * [campaignSurface] and its [campaignPlacement] as the repository's presence says now. The hero's
 * `shown` carries no placement: it goes out once, while the hero is first.
 */
internal suspend fun reportCampaignShown(
    campaigns: CampaignRepository,
    entry: CampaignEntry,
    track: (id: String, rev: Int, entry: String, surface: String?, placement: String?) -> Unit = CampaignAnalyticsTracks::trackShown,
) {
    val key = campaigns.markShown(entry) ?: return
    val placement = if (entry == CampaignEntry.PILL) campaignPlacement(entry, key) { campaigns.presence.value } else null
    track(key.id, key.rev, entry.wire, campaignSurface(entry.wire), placement)
}

/** The `surface` analytics adds for an [entry] wire name: `pill` for the pill, none for the others. */
internal fun campaignSurface(entry: String): String? = CampaignEntry.PILL.wire.takeIf { it == entry }

/** The `placement` analytics gives the pill when it is listed in the spec's entries. */
internal const val PLACEMENT_LISTED = "listed"

/** The `placement` analytics gives the pill when the hero's rules turned the hero into it. */
internal const val PLACEMENT_FROM_HERO = "from_hero"

/**
 * Where [entry] of campaign [key] is in [presence] (read only for the hero and the pill): the hero
 * `first` or at the `end`, the pill [PLACEMENT_FROM_HERO] when the hero's rules moved the hero into
 * it, else [PLACEMENT_LISTED]. Null for the logo, and when the presence is another campaign's or the
 * hero isn't showing.
 */
internal fun campaignPlacement(entry: CampaignEntry, key: CampaignSpecKey, presence: () -> CampaignPresence?): String? {
    if (entry == CampaignEntry.LOGO) return null
    val now = presence()?.takeIf { it.key.id == key.id && it.key.rev == key.rev } ?: return null
    return when (entry) {
        CampaignEntry.HERO -> now.hero.takeIf { it.inHero }?.wire
        CampaignEntry.PILL -> if (now.hero == CampaignHeroOutcome.PILL) PLACEMENT_FROM_HERO else PLACEMENT_LISTED
        CampaignEntry.LOGO -> null
    }
}
