package cx.aswin.boxlore.feature.home

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignLineup
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import cx.aswin.boxlore.core.catalog.campaign.ShownCampaign
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import cx.aswin.boxlore.feature.home.campaign.closedMessageRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What Home's campaign slide and pill do: open the page, report showings and the hero's sessions, and take a ×. */
@Stable
class HomeCampaignActions(
    val onOpen: (CampaignEntry) -> Unit = {},
    val onShown: (CampaignEntry) -> Unit = {},
    val onHeroSeen: () -> Unit = {},
    val onClose: (CampaignSurface) -> Unit = {},
)

/** [campaigns]' lineup as Compose state; an empty one without campaigns. */
@Composable
internal fun collectCampaignLineup(campaigns: HomeCampaigns?): CampaignLineup {
    val lineup by remember(campaigns) { campaigns?.lineup ?: MutableStateFlow(CampaignLineup()) }.collectAsState()
    return lineup
}

/**
 * Makes Home's actions for a campaign in one of its places: opening its page, reporting showings,
 * counting the hero's sessions in [campaigns], and a × that applies at once and offers Undo on
 * [snackbar] ("Hidden from Home", "Moved to the end" or "Moved further down Home"). They run in Home's
 * own scope, so an Undo outlives the pill its × took away. A count or × carries the campaign and
 * boundary Home showed, so one that arrives after the next boundary changes nothing.
 */
@Composable
internal fun rememberHomeCampaignActions(
    campaigns: HomeCampaigns?,
    onOpenCampaign: (ActiveCampaign, CampaignEntry) -> Unit,
    onCampaignShown: (ShownCampaign, CampaignEntry) -> Unit,
    snackbar: SnackbarHostState,
): (ShownCampaign) -> HomeCampaignActions {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val open by rememberUpdatedState(onOpenCampaign)
    val report by rememberUpdatedState(onCampaignShown)
    return remember(campaigns, scope, resources, snackbar) {
        { shown ->
            val key = shown.campaign.key
            HomeCampaignActions(
                onOpen = { entry -> open(shown.campaign, entry) },
                onShown = { entry -> report(shown, entry) },
                onHeroSeen = {
                    if (campaigns != null) scope.launch(Dispatchers.IO) { campaigns.noteHeroSeen(key, shown.boundary) }
                },
                onClose = { surface ->
                    if (campaigns != null) {
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) { campaigns.close(surface, key, shown.boundary) } ?: return@launch
                            val result = snackbar.showSnackbar(
                                resources.getString(closedMessageRes(outcome)),
                                actionLabel = resources.getString(R.string.home_campaign_undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { campaigns.undoClose(surface, key) }
                        }
                    }
                },
            )
        }
    }
}
