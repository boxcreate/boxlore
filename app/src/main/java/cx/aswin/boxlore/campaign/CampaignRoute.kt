package cx.aswin.boxlore.campaign

import android.content.Context
import android.net.Uri
import android.os.Bundle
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
import cx.aswin.boxlore.core.catalog.campaign.CampaignOpensIn
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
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
    const val PATTERN = "${CAMPAIGN_ROUTE_PREFIX}{campaignId}?entry={entry}&placement={placement}"

    /** Also the screen name in the analytics trail (`previous_screen` on a show opened from the page). */
    const val SCREEN = "campaign"

    /** [open] keeps the tapped entry and where it was in the route, so a recreated page reports the tap's ([CampaignOpen.from]). */
    fun of(campaignId: String, open: CampaignOpen): String =
        "$CAMPAIGN_ROUTE_PREFIX${Uri.encode(campaignId)}?entry=${Uri.encode(open.entry)}" + open.placement?.let { "&placement=${Uri.encode(it)}" }.orEmpty()
}

/**
 * Opens [campaign]'s page from [entry] (the Home logo, hero or pill): in the browser when the payload
 * says so, else in the campaign route. The web view's features were probed when the campaign armed;
 * when no web view is installed now, the page opens in the browser instead. The one way into the
 * campaign route. Where the hero or pill was is read at the tap.
 */
internal fun NavGraphWiring.openCampaignPage(campaign: ActiveCampaign, entry: CampaignEntry) {
    openCampaign(
        campaign,
        entry,
        // Only the hero and pill read presence: Home already built the repository to show them.
        presence = { container.campaigns.presence.value },
        // Reads the package only; loading the web view here would stall the tap.
        hasWebView = { AndroidCampaignWebViewProbe(context).currentVersion() != null },
        openBrowser = { open -> openInBrowser(context, campaign, open) },
        navigate = { open -> navigate(CampaignRoute.of(campaign.key.id, open)) { launchSingleTop = true } },
        // Built and written off the main thread: the repository opens its files.
        markOpened = { key -> scope.launch(Dispatchers.IO) { container.campaigns.markOpened(key) } },
    )
}

/**
 * Opens [campaign]'s page from [entry]: the campaign route ([navigate]) when the page opens in the
 * app and a web view is installed ([hasWebView]), else the browser ([openBrowser], true once it
 * opened). Both carry where the hero or pill was at the tap ([campaignPlacement] of [presence]).
 * Only a page that opened is noted for the hero's `afterOpen` rule ([markOpened]), with that
 * campaign's key, so a boundary that brings another campaign before the note is written never marks
 * that one.
 */
@Suppress("LongParameterList") // The tap, plus each way the page can open.
internal fun openCampaign(
    campaign: ActiveCampaign,
    entry: CampaignEntry,
    presence: () -> CampaignPresence?,
    hasWebView: () -> Boolean,
    openBrowser: (CampaignOpen) -> Boolean,
    navigate: (CampaignOpen) -> Unit,
    markOpened: (CampaignSpecKey) -> Unit,
) {
    val open = CampaignOpen(entry.wire, campaignPlacement(entry, campaign.key, presence))
    val opened = if (campaign.opensIn == CampaignOpensIn.APP && hasWebView()) {
        navigate(open)
        true
    } else {
        openBrowser(open)
    }
    if (opened) markOpened(campaign.key)
}

/** Opens [campaign]'s page in the browser; false when no app could open it. */
private fun openInBrowser(context: Context, campaign: ActiveCampaign, open: CampaignOpen): Boolean {
    val opened = runCatching { context.startActivity(externalPushActionIntent(campaign.pageUrl.toUri())) }.isSuccess
    if (opened) trackCampaignPageOpened(campaign, open, "browser")
    return opened
}

/** The tapped entry's wire name ([entry]) and where it was ([placement]), for `page_opened`. */
internal data class CampaignOpen(val entry: String, val placement: String? = null) {
    companion object {
        /** What the campaign route's [arguments] say was tapped. */
        fun from(arguments: Bundle?) = CampaignOpen(arguments?.getString("entry") ?: CampaignEntry.LOGO.wire, arguments?.getString("placement"))
    }
}

/** `campaign_action` `page_opened` for [campaign]'s page opened as [open] in [openedIn] (`app` or `browser`). */
internal fun trackCampaignPageOpened(campaign: ActiveCampaign, open: CampaignOpen, openedIn: String) =
    CampaignAnalyticsTracks.trackPageOpened(
        campaign.key.id,
        campaign.key.rev,
        open.entry,
        campaign.presentation.wire,
        openedIn,
        campaignSurface(open.entry),
        open.placement,
    )

/** Sends [trackCampaignPageOpened] in the app once per visit, as the campaign route's screen view. */
@Composable
internal fun TrackCampaignPageOpened(campaign: ActiveCampaign, open: CampaignOpen) {
    TrackScreenView(CampaignRoute.SCREEN, campaign.key.id) { trackCampaignPageOpened(campaign, open, "app") }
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
 * reading the empty value before it. A campaign that is no longer active, or whose page now opens in
 * the browser, shows the ended state: the page frame never loads a browser address.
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
            val active = presentedCampaign()?.takeIf { it.key.id == campaignId && it.opensIn == CampaignOpensIn.APP }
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

/** The arguments of [CampaignRoute.PATTERN]; [CampaignOpen.from] reads the tap's back. */
internal val campaignRouteArguments =
    listOf(
        navArgument("campaignId") { type = NavType.StringType },
        navArgument("entry") {
            type = NavType.StringType
            defaultValue = CampaignEntry.LOGO.wire
        },
        navArgument("placement") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
        },
    )

internal fun NavGraphBuilder.addCampaignDestination(w: NavGraphWiring) {
    composable(route = CampaignRoute.PATTERN, arguments = campaignRouteArguments) { backStackEntry -> CampaignRouteContent(w, backStackEntry) }
}

@Composable
private fun CampaignRouteContent(w: NavGraphWiring, backStackEntry: NavBackStackEntry) {
    val campaignId = backStackEntry.arguments?.getString("campaignId").orEmpty()
    val open = CampaignOpen.from(backStackEntry.arguments)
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
    CampaignRouteBody(state, onClose = { close() }) { session -> CampaignRouteSessionContent(w, session, open, close, isCovered) }
}

@Composable
private fun CampaignRouteSessionContent(w: NavGraphWiring, session: CampaignPageSession, open: CampaignOpen, close: () -> Unit, isCovered: () -> Boolean) {
    val navController = w.navController
    val campaign = session.campaign
    TrackCampaignPageOpened(campaign, open)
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
