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
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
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

/** Where the active campaign's hero is and whether its pill shows ([presence]), and the boundary number it belongs to. */
internal data class HomeCampaignState(val presence: CampaignPresence?, val boundary: Int)

/** [campaigns]' presence and boundary as Compose state; no presence without campaigns. */
@Composable
internal fun collectHomeCampaignState(campaigns: HomeCampaigns?): HomeCampaignState {
    val presence by remember(campaigns) { campaigns?.presence ?: MutableStateFlow(null) }.collectAsState()
    val boundary by remember(campaigns) { campaigns?.boundaries ?: MutableStateFlow(CampaignBoundary(0, null)) }.collectAsState()
    return HomeCampaignState(presence, boundary.number)
}

/**
 * Home's campaign actions for [campaign], the one shown since the last boundary (number [boundary]):
 * opening its page, reporting showings, counting the hero's sessions in [campaigns], and a × that
 * applies at once and offers Undo on [snackbar] ("Hidden from Home", "Moved to the end" or "Moved
 * further down Home"). A count or × carries the campaign and boundary Home showed, so one that
 * reaches the repository after the next boundary changes nothing.
 */
@Composable
internal fun rememberHomeCampaignActions(
    campaign: ActiveCampaign?,
    campaigns: HomeCampaigns?,
    boundary: Int,
    onOpenCampaign: (ActiveCampaign, CampaignEntry) -> Unit,
    onCampaignShown: (CampaignEntry) -> Unit,
    snackbar: SnackbarHostState,
): HomeCampaignActions {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val open by rememberUpdatedState(onOpenCampaign)
    val shown by rememberUpdatedState(onCampaignShown)
    return remember(campaign, campaigns, boundary, scope, resources, snackbar) {
        val key = campaign?.key
        HomeCampaignActions(
            onOpen = { entry -> campaign?.let { open(it, entry) } },
            onShown = { entry -> shown(entry) },
            onHeroSeen = {
                if (campaigns != null && key != null) scope.launch(Dispatchers.IO) { campaigns.noteHeroSeen(key, boundary) }
            },
            onClose = { surface ->
                if (campaigns != null && key != null) {
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) { campaigns.close(surface, key, boundary) } ?: return@launch
                        val result = snackbar.showSnackbar(
                            resources.getString(closedMessageRes(outcome)),
                            actionLabel = resources.getString(R.string.home_campaign_undo),
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { campaigns.undoClose(surface) }
                    }
                }
            },
        )
    }
}
