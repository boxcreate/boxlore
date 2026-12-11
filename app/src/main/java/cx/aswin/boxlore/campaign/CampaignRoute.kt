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
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.navigation.CAMPAIGN_ROUTE_PREFIX
import cx.aswin.boxlore.navigation.NavGraphWiring
import cx.aswin.boxlore.navigation.externalPushActionIntent
import cx.aswin.boxlore.navigation.snapshotNavBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * Opens [campaign]'s page from [entry] (the Home logo, hero or pill). The web view's features were
 * probed when the campaign armed; when no web view is installed now, the page opens in the browser
 * instead. The one way into the campaign route.
 */
internal fun NavGraphWiring.openCampaignPage(campaign: ActiveCampaign, entry: CampaignEntry) {
    openCampaign(
        campaign,
        // Reads the package only; loading the web view here would stall the tap.
        hasWebView = { AndroidCampaignWebViewProbe(context).currentVersion() != null },
        openBrowser = { openInBrowser(context, campaign, entry) },
        navigate = { navigate(CampaignRoute.of(campaign.key.id, entry)) { launchSingleTop = true } },
        // Built and written off the main thread: the repository opens its files.
        markOpened = { key -> scope.launch(Dispatchers.IO) { container.campaigns.markOpened(key) } },
    )
}

/**
 * Opens [campaign]'s page: the campaign route ([navigate]) when a web view is installed ([hasWebView]),
 * else the browser ([openBrowser], true once it opened). Only a page that opened is noted for the
 * hero's `afterOpen` rule ([markOpened]), with that campaign's key, so a boundary that brings another
 * campaign before the note is written never marks that one.
 */
internal fun openCampaign(
    campaign: ActiveCampaign,
    hasWebView: () -> Boolean,
    openBrowser: () -> Boolean,
    navigate: () -> Unit,
    markOpened: (CampaignSpecKey) -> Unit,
) {
    val opened = if (hasWebView()) {
        navigate()
        true
    } else {
        openBrowser()
    }
    if (opened) markOpened(campaign.key)
}

/** Opens [campaign]'s page in the browser; false when no app could open it. */
private fun openInBrowser(context: Context, campaign: ActiveCampaign, entry: CampaignEntry): Boolean {
    val opened = runCatching { context.startActivity(externalPushActionIntent(campaign.pageUrl.toUri())) }.isSuccess
    if (opened) CampaignAnalyticsTracks.trackPageOpened(campaign.key.id, campaign.key.rev, entry.wire, campaign.presentation.wire, "browser", campaignSurface(entry.wire))
    return opened
}

/** What the campaign route shows: the placeholder until its campaign is known, then the page or the ended state. */
internal sealed interface CampaignRouteState {
    data object Waiting : CampaignRouteState

    data object Ended : CampaignRouteState

    class Open(val session: CampaignPageSession) : CampaignRouteState
}

/**
 * Owns the visit's page; clearing it (the route left the back stack) destroys the page. The page is
 * picked once [presentedCampaign] answers with the campaign shown since this process's first
 * presentation boundary, so a route restored after process death waits for that boundary instead of
 * reading the empty value before it. Only a campaign that is no longer active shows the ended state.
 */
internal class CampaignPageViewModel(
    campaignId: String,
    presentedCampaign: suspend () -> ActiveCampaign?,
    sessionFor: (ActiveCampaign) -> CampaignPageSession,
) : ViewModel() {
    private val current = MutableStateFlow<CampaignRouteState>(CampaignRouteState.Waiting)
    val state: StateFlow<CampaignRouteState> = current.asStateFlow()

    init {
        viewModelScope.launch {
            val active = presentedCampaign()?.takeIf { it.key.id == campaignId }
            current.value = active?.let { CampaignRouteState.Open(sessionFor(it)) } ?: CampaignRouteState.Ended
        }
    }

    override fun onCleared() {
        (current.value as? CampaignRouteState.Open)?.session?.release()
    }
}

/** The route's body for [state]: the placeholder while waiting, the ended state, or [page]. */
@Composable
internal fun CampaignRouteBody(state: CampaignRouteState, onClose: () -> Unit, page: @Composable (CampaignPageSession) -> Unit) {
    when (state) {
        CampaignRouteState.Waiting -> CampaignPagePlaceholder(title = null, onClose = onClose)
        CampaignRouteState.Ended -> CampaignPageState(CampaignPageStatus.ENDED, onRetry = {}, onClose = onClose, bottomPadding = 0f)
        is CampaignRouteState.Open -> page(state.session)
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
                    CampaignPageViewModel(
                        campaignId = campaignId,
                        presentedCampaign = {
                            // Built off the main thread: the repository opens its files.
                            val campaigns = withContext(Dispatchers.IO) { container.campaigns }
                            // However long the first boundary takes (a download may hold the repository): only its answer can end the page.
                            campaigns.presentedCampaign.first()
                        },
                        sessionFor = { container.campaignPages.sessionFor(it) },
                    )
                }
            },
        )
    val navController = w.navController
    val close = remember(backStackEntry) { { navController.closeCampaignPage(backStackEntry) } }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isCovered = remember(backStackEntry) { { navController.isCampaignPageCovered(backStackEntry) } }
    CampaignRouteBody(state, onClose = { close() }) { session -> CampaignRoutePage(w, session, entry, close, isCovered) }
}

@Composable
private fun CampaignRoutePage(w: NavGraphWiring, session: CampaignPageSession, entry: String, close: () -> Unit, isCovered: () -> Boolean) {
    val navController = w.navController
    val campaign = session.campaign
    TrackScreenView(CampaignRoute.SCREEN, campaign.key.id) {
        CampaignAnalyticsTracks.trackPageOpened(campaign.key.id, campaign.key.rev, entry, campaign.presentation.wire, "app", campaignSurface(entry))
    }
    val context = LocalContext.current
    val host = remember(session) {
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
        isOnline = { CampaignDeviceState.read(context).online },
        onClose = { close() },
        isCovered = isCovered,
    )
}

/** Pops the campaign page [entry] only while it is on top, so a second close (a double tap, Back racing Close) does nothing. */
internal fun NavController.closeCampaignPage(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/** Whether another screen sits on top of the campaign page [entry]; false once it is closed (popped) or while it is on top. */
internal fun NavController.isCampaignPageCovered(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id != entry.id && snapshotNavBackStack(this).any { it.id == entry.id }
