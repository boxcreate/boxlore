package cx.aswin.boxlore.campaign

import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpots
import cx.aswin.boxlore.core.catalog.campaign.ShownCampaign
import cx.aswin.boxlore.navigation.NavGraphWiring
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Home showed [entry] of [shown] with Home resumed; see [reportCampaignShown]. */
internal fun NavGraphWiring.markCampaignShown(shown: ShownCampaign, entry: CampaignEntry) = markCampaignShown(container.campaigns, shown, entry, scope)

/** Reports [entry] of [shown] ([reportCampaignShown]) in [scope], on [io]. */
internal fun markCampaignShown(
    campaigns: CampaignSpots,
    shown: ShownCampaign,
    entry: CampaignEntry,
    scope: CoroutineScope,
    io: CoroutineContext = Dispatchers.IO,
    track: (id: String, rev: Int, entry: String, surface: String?, placement: String?) -> Unit = CampaignAnalyticsTracks::trackShown,
) {
    // Its presence is from when Home showed it: a × right after can't change that before the work runs.
    scope.launch(io) { reportCampaignShown(campaigns, shown, entry, track) }
}

/**
 * Sends `campaign_action` `shown` for [entry] of [shown] once per campaign id, rev and entry on this
 * install ([CampaignSpots.markShown]); [track] is the event, with the pill's
 * [campaignSurface] and the hero's or pill's [campaignPlacement] from the presence Home
 * showed it in. A later rev keeps where the listener's hero went, so its first `shown` can come from the end.
 */
internal suspend fun reportCampaignShown(
    campaigns: CampaignSpots,
    shown: ShownCampaign,
    entry: CampaignEntry,
    track: (id: String, rev: Int, entry: String, surface: String?, placement: String?) -> Unit = CampaignAnalyticsTracks::trackShown,
) {
    val key = shown.campaign.key
    if (campaigns.markShown(entry, key)) track(key.id, key.rev, entry.wire, campaignSurface(entry.wire), campaignPlacement(entry, key) { shown.presence })
}

/** The `surface` analytics adds for an [entry] wire name: `pill` for the pill, none for the others. */
internal fun campaignSurface(entry: String): String? = CampaignEntry.PILL.wire.takeIf { it == entry }

/** The `placement` analytics gives the pill when it is listed in the spec's entries, whatever the hero's rules did. */
internal const val PLACEMENT_LISTED = "listed"

/** The `placement` analytics gives an unlisted pill, shown because the hero's rules turned the hero into it. */
internal const val PLACEMENT_FROM_HERO = "from_hero"

/**
 * Where [entry] of campaign [key] is in [presence] (read only for the hero and the pill): the hero
 * `first` (at its payload position, which may be after Resume) or at the `end`; the pill
 * [PLACEMENT_LISTED] when the spec lists it, even once the hero's rules moved the hero into it, else
 * [PLACEMENT_FROM_HERO]. Null for the logo, and when the presence is another campaign's or the hero
 * isn't showing.
 */
internal fun campaignPlacement(entry: CampaignEntry, key: CampaignSpecKey, presence: () -> CampaignPresence?): String? {
    if (entry == CampaignEntry.LOGO) return null
    val now = presence()?.takeIf { it.key.id == key.id && it.key.rev == key.rev } ?: return null
    return when (entry) {
        CampaignEntry.HERO -> now.hero.takeIf { it.inHero }?.wire
        CampaignEntry.PILL -> if (now.hero == CampaignHeroOutcome.PILL && !now.pillListed) PLACEMENT_FROM_HERO else PLACEMENT_LISTED
        CampaignEntry.LOGO -> null
    }
}
