package cx.aswin.boxlore.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.campaign.addCampaignDestination
import cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationColors
import cx.aswin.boxlore.core.designsystem.theme.LocalArtworkNavigationColors

@Composable
private fun rememberIsOnline(application: BoxLoreApplication): Boolean {
    val observer = application.container.connectivityObserver
    val isOnline by observer.isOnlineFlow.collectAsState(initial = observer.isOnline())
    return isOnline
}

/**
 * Application nav graph.
 *
 * Owns all composable route definitions. State that must survive navigation
 * (OPML import progress, lore-queue conflict, etc.) is owned by the calling
 * Activity and passed in via callbacks so dialogs drawn above the NavHost
 * can also react to it.
 *
 * Routes:
 *  - onboarding
 *  - home
 *  - learn / learn/history
 *  - briefing
 *  - settings
 *  - debug
 *  - explore
 *  - library / library/history / library/liked / library/subscriptions
 *  - library/downloads / library/downloads/settings / library/downloads/show
 *  - library/auto_downloads/settings
 *  - podcast/{podcastId}  (+ deep links: boxlore://, boxcast://, https share links in WebAppLinks)
 *  - episode/{episodeId}/...  (full path + deep links)
 *  - episode/{episodeId}      (simplified deep-link route)
 *  - campaign/{campaignId}    (no deep link; opened only by openCampaignPage)
 */
@Composable
fun BoxLoreNavHost(
    navController: NavHostController,
    application: BoxLoreApplication,
    session: NavHostSession,
    opmlCallbacks: NavOpmlCallbacks,
    actions: NavHostActions,
    settingsState: NavSettingsState,
    detailsOnly: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isOnline = rememberIsOnline(application)
    val isSyncingSmartDownloads = remember { mutableStateOf(false) }

    val isOfflineOnLaunch = remember { !isOnline }
    val computedStartDestination = if (detailsOnly) {
        TabletContextRoot
    } else {
        remember {
            val openAppTo = application.container.userPreferencesRepository.cachedOpenAppTo
            val destination =
                resolveStartDestination(
                    onboardingCompleted = session.onboardingCompleted,
                    isOfflineOnLaunch = isOfflineOnLaunch,
                    hasDeepLink = session.hasDeepLink,
                    openAppTo = openAppTo,
                )
            if (shouldMarkOpenedToLandingOnLaunch(destination, openAppTo)) {
                session.openedToLandingOnLaunch.value = true
            }
            destination
        }
    }

    val wiring =
        NavGraphWiring(
            navController = navController,
            application = application,
            session = session,
            actions = actions,
            opmlCallbacks = opmlCallbacks,
            settingsState = settingsState,
            scope = scope,
            context = context,
            isOnline = isOnline,
            isSyncingSmartDownloads = isSyncingSmartDownloads,
            tabletNavigation = LocalTabletDetailNavigation.current,
        )

    if (detailsOnly) {
        val palettes = remember { ArtworkNavigationColors() }
        CompositionLocalProvider(LocalArtworkNavigationColors provides palettes) {
            ArtworkNavigationHostTheme(navController) { background ->
                NavHost(
                    navController,
                    startDestination = TabletContextRoot,
                    modifier = background,
                    enterTransition = { navEnterTransition(initialState.destination.route, targetState.destination.route) },
                    exitTransition = { navExitTransition(initialState.destination.route, targetState.destination.route) },
                    popEnterTransition = { navPopEnterTransition(initialState.destination.route, targetState.destination.route) },
                    popExitTransition = { navPopExitTransition(initialState.destination.route, targetState.destination.route) },
                ) {
                    composable(TabletContextRoot) {}
                    addPodcastDestination(wiring)
                    addEpisodeFullPathDestination(wiring)
                    addEpisodeDeepLinkDestination(wiring)
                }
            }
        }
        return
    }

    ArtworkNavigationHostTheme(navController) { navigationBackground ->
    NavHost(
        navController = navController,
        startDestination = computedStartDestination,
        modifier = navigationBackground,
        enterTransition = {
            navEnterTransition(initialState.destination.route, targetState.destination.route)
        },
        exitTransition = {
            navExitTransition(initialState.destination.route, targetState.destination.route)
        },
        popEnterTransition = {
            navPopEnterTransition(initialState.destination.route, targetState.destination.route)
        },
        popExitTransition = {
            navPopExitTransition(initialState.destination.route, targetState.destination.route)
        },
    ) {
        addOnboardingDestination(wiring)
        addHomeDestination(wiring)
        addLearnDestinations(wiring)
        addBriefingDestination(wiring)
        addSettingsDestination(wiring)
        addDebugDestination(wiring)
        addExploreDestination(wiring)
        addLibraryDestinations(wiring)
        addPlaylistDestinations(wiring)
        addCampaignDestination(wiring)
        addPodcastDestination(wiring)
        addEpisodeFullPathDestination(wiring)
        addEpisodeDeepLinkDestination(wiring)
    }
    }
}
