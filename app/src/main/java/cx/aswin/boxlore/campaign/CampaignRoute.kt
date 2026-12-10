package cx.aswin.boxlore.campaign

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.navigation.CAMPAIGN_ROUTE_PREFIX
import cx.aswin.boxlore.navigation.NavGraphWiring
import cx.aswin.boxlore.navigation.externalPushActionIntent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The full-screen campaign route. It is not a deep link and not a push target: only
 * [openCampaignPage] opens it, and the page address always comes from the active campaign, never
 * from the route.
 */
internal object CampaignRoute {
    const val PATTERN = "${CAMPAIGN_ROUTE_PREFIX}{campaignId}?entry={entry}"

    /** Also the screen name in the analytics trail (`previous_screen` on a show opened from the page). */
    const val SCREEN = "campaign"

    fun of(campaignId: String, entry: CampaignEntry): String = "$CAMPAIGN_ROUTE_PREFIX${Uri.encode(campaignId)}?entry=${entry.wire}"
}

/**
 * Opens [campaign]'s page from [entry] (the Home logo or hero). The web view's features were probed
 * when the campaign armed; when no web view is installed now, the page opens in the browser
 * instead. The one way into the campaign route.
 */
internal fun NavGraphWiring.openCampaignPage(campaign: ActiveCampaign, entry: CampaignEntry) {
    // Reads the package only; loading the web view here would stall the tap.
    if (AndroidCampaignWebViewProbe(context).currentVersion() == null) {
        openInBrowser(context, campaign, entry)
        return
    }
    navigate(CampaignRoute.of(campaign.key.id, entry)) { launchSingleTop = true }
}

private fun openInBrowser(context: Context, campaign: ActiveCampaign, entry: CampaignEntry) {
    val opened = runCatching { context.startActivity(externalPushActionIntent(campaign.pageUrl.toUri())) }.isSuccess
    if (opened) CampaignAnalyticsTracks.trackPageOpened(campaign.key.id, campaign.key.rev, entry.wire, campaign.presentation.wire, "browser")
}

/** Owns the visit's page; clearing it (the route left the back stack) destroys the page. */
internal class CampaignPageViewModel(val session: CampaignPageSession?) : ViewModel() {
    override fun onCleared() {
        session?.release()
    }
}

internal fun NavGraphBuilder.addCampaignDestination(w: NavGraphWiring) {
    composable(
        route = CampaignRoute.PATTERN,
        arguments = listOf(
            navArgument("campaignId") { type = NavType.StringType },
            navArgument("entry") {
                type = NavType.StringType
                defaultValue = CampaignEntry.LOGO.wire
            },
        ),
    ) { backStackEntry -> CampaignRouteContent(w, backStackEntry) }
}

@Composable
private fun CampaignRouteContent(w: NavGraphWiring, backStackEntry: NavBackStackEntry) {
    val campaignId = backStackEntry.arguments?.getString("campaignId").orEmpty()
    val entry = backStackEntry.arguments?.getString("entry") ?: CampaignEntry.LOGO.wire
    val container = w.container
    val viewModel =
        viewModel<CampaignPageViewModel>(
            factory = viewModelFactory {
                initializer {
                    // The campaign shown since the last boundary; after process death it may have ended.
                    val active = container.campaigns.activeCampaign.value?.takeIf { it.key.id == campaignId }
                    CampaignPageViewModel(active?.let(container.campaignPages::sessionFor))
                }
            },
        )
    val navController = w.navController
    val close = remember(backStackEntry) {
        { if (navController.currentBackStackEntry?.id == backStackEntry.id) navController.popBackStack() }
    }
    val session = viewModel.session
    if (session == null) {
        CampaignPageState(CampaignPageStatus.ENDED, onRetry = {}, onClose = { close() }, bottomPadding = 0f)
        return
    }
    val campaign = session.campaign
    TrackScreenView(CampaignRoute.SCREEN, campaignId) {
        CampaignAnalyticsTracks.trackPageOpened(campaign.key.id, campaign.key.rev, entry, campaign.presentation.wire, "app")
    }
    val context = LocalContext.current
    val playerVisible by remember(w.playbackRepository) {
        w.playbackRepository.playerState.map { it.currentEpisode != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val host = remember(session, backStackEntry) {
        CampaignRouteHost(
            campaign = campaign,
            navigate = { route -> w.navigate(route) },
            close = { close() },
            switchTab = { route ->
                close()
                navController.navigate(route) {
                    popUpTo("home") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            startActivity = context::startActivity,
        )
    }
    CampaignPageHost(
        session = session,
        host = host,
        miniPlayerVisible = playerVisible,
        isOnline = { CampaignDeviceState.read(context).online },
        onClose = { close() },
    )
}
