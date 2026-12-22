package cx.aswin.boxlore.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import cx.aswin.boxlore.campaign.markCampaignShown
import cx.aswin.boxlore.campaign.openCampaignPage
import cx.aswin.boxlore.core.playback.hasNonLoreQueue
import cx.aswin.boxlore.feature.briefing.BriefingRoute
import cx.aswin.boxlore.feature.home.HomeRoute
import cx.aswin.boxlore.ui.libraryimport.OpmlImportState
import kotlinx.coroutines.launch as launchCoroutine

internal fun androidx.navigation.NavGraphBuilder.addOnboardingDestination(w: NavGraphWiring) {
    val navController = w.navController
    val onboardingViewModel = w.session.onboardingViewModel
    val opmlCallbacks = w.opmlCallbacks

    // -----------------------------------------------------------------------
    // Onboarding
    // -----------------------------------------------------------------------
    composable("onboarding") {
        cx.aswin.boxlore.feature.onboarding.OnboardingScreen(
            viewModel = onboardingViewModel,
            onComplete = {
                w.session.onOnboardingCompleted()
                w.navigate("home") {
                    popUpTo("onboarding") { inclusive = true }
                }
            },
            onBack = { navController.popBackStack() },
            // Android 13+ recreates the activity itself; Android 12 needs it done here. Onboarding's view model outlives both.
            onAppLanguageChosen = { language ->
                w.container.appLanguage.set(language, recreate = { (w.context as? android.app.Activity)?.recreate() })
            },
            onImportClick = {
                opmlCallbacks.onSourceChange("welcome_screen")
                cx.aswin.boxlore.core.analytics.AnalyticsHelper
                    .trackOnboardingFlowSelected("import_library", "welcome_screen")
                cx.aswin.boxlore.core.analytics.AnalyticsHelper
                    .trackImportSheetOpened()
                opmlCallbacks.onImportStateChange(OpmlImportState.ShowSelector)
            },
        )
    }
}

internal fun androidx.navigation.NavGraphBuilder.addHomeDestination(w: NavGraphWiring) {
    val navController = w.navController
    val application = w.application
    val container = w.container
    val podcastRepository = w.podcastRepository
    val playbackRepository = w.playbackRepository
    val downloadRepository = w.downloadRepository
    val subscriptionRepository = w.subscriptionRepository
    val userPrefs = w.userPrefs
    val queueManager = w.queueManager
    val context = w.context
    val opmlCallbacks = w.opmlCallbacks
    val onboardingViewModel = w.session.onboardingViewModel
    val onSubmitFeedback = w.actions.onSubmitFeedback

    // -----------------------------------------------------------------------
    // Home
    // -----------------------------------------------------------------------
    composable("home") {
        // Changes only at a presentation boundary, never while Home is on screen.
        val campaign by container.campaigns.activeCampaign.collectAsStateWithLifecycle()
        // Notifications are asked for only where the listener shows intent: a show's bell and the import card.
        HomeRoute(
            podcastRepository = podcastRepository,
            playbackRepository = playbackRepository,
            engagementPromptCoordinator = application.engagementPromptCoordinator,
            subscriptionRepository = subscriptionRepository,
            downloadRepository = downloadRepository,
            rssPodcastRepository = container.rssPodcastRepository,
            adaptiveCandidateScorer = container.adaptiveCandidateScorer,
            localCatalog = container.localCatalogPort,
            userPreferencesRepository = userPrefs,
            navController = navController,
            onPodcastClick = { podcast, entryPointStr, genreStr, depthVal ->
                navigateHomePodcast(navController, podcast, entryPointStr, genreStr, depthVal, navigate = { w.navigate(it) })
            },
            onPlayClick = { podcast, bundle ->
                val episode = podcast.latestEpisode ?: return@HomeRoute
                queueManager.playEpisode(episode, podcast, entryPointContext = bundle)
            },
            onHeroArrowClick = { heroItem, carouselPos ->
                navigateHomeHeroArrow(navController, heroItem, carouselPos, navigate = { w.navigate(it) })
            },
            onEpisodeClick = { episode, podcast, entryPointStr ->
                navigateHomeEpisode(navController, episode, podcast, entryPointStr, navigate = { w.navigate(it) })
            },
            onNavigateToLibrary = {
                w.navigate(NavRoutes.LIBRARY_SUBSCRIPTIONS) {
                    popUpTo("home") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onNavigateToDownloads = {
                w.navigate(NavRoutes.LIBRARY_DOWNLOADS)
            },
            onNavigateToLatestEpisodes = {
                w.navigate("library/subscriptions?tab=1")
            },
            onNavigateToExplore = { category, entryPoint, tab ->
                navigateHomeExplore(navController, category, entryPoint, tab)
            },
            onNavigateToSettings = { w.navigate("settings?page=hub") },
            onNavigateToPlayStoreReview = { launchInAppReview(context) },
            onSubmitFeedback = onSubmitFeedback,
            onFeedbackClick = { w.actions.onShowFeedbackSheet() },
            onNavigateToDebug = { w.navigate("debug") },
            onImportClick = {
                opmlCallbacks.onSourceChange("home_import_banner")
                opmlCallbacks.onImportStateChange(OpmlImportState.ShowSelector)
            },
            onAiOnboardingClick = {
                onboardingViewModel.startOnboarding("home_import_banner")
                w.navigate("onboarding")
            },
            onInitialContentReady = w.session.onInitialHomeContentReady,
            onBriefingClick = { region ->
                w.navigate("briefing?region=$region")
            },
            campaign = campaign,
            campaigns = container.homeCampaigns,
            onOpenCampaign = { active, entry -> w.openCampaignPage(active, entry) },
            onCampaignShown = { entry -> w.markCampaignShown(entry) },
        )
    }
}

internal fun androidx.navigation.NavGraphBuilder.addLearnDestinations(w: NavGraphWiring) {
    val navController = w.navController
    val application = w.application
    val container = w.container
    val podcastRepository = w.podcastRepository
    val playbackRepository = w.playbackRepository
    val scope = w.scope
    val miniPlayerPadding = w.session.miniPlayerPadding

    // -----------------------------------------------------------------------
    // Learn
    // -----------------------------------------------------------------------
    composable("learn") {
        val learnHistoryStore =
            remember {
                cx.aswin.boxlore.feature.explore
                    .LearnCuriosityHistoryStore(application)
            }
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.explore.LearnViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.explore.LearnViewModel(
                        podcastRepository = podcastRepository,
                        application = application,
                        rankingFeedback = container.rankingFeedbackRepository,
                        historyStore = learnHistoryStore,
                        hiddenShowIds = container.userPreferencesRepository.hiddenShows.matchIdsStream,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.explore.LearnScreen(
            viewModel = viewModel,
            playbackRepository = playbackRepository,
            bottomContentPadding = miniPlayerPadding,
            onNavigateToHistory = { w.navigate("learn/history") },
            onEpisodeClick = { episode ->
                fun encode(s: String?) = encodeNavArg(s)
                val route =
                    "episode/${episode.id}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(episode.podcastId ?: "learn")}/" +
                        "${encode(episode.podcastTitle ?: w.podcastTitleFallback)}?entryPoint=learn"
                w.navigate(route)
            },
            onQueueEpisode = { episode ->
                scope.launchCoroutine {
                    try {
                        if (playbackRepository.hasNonLoreQueue()) {
                            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLoreQueueConflictShown(
                                episodeId = episode.id,
                                normalQueueSize = playbackRepository.playerState.value.queue.size,
                            )
                            w.actions.onLoreQueueConflictEpisode(episode)
                        } else {
                            w.actions.queueLoreEpisode(episode)
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("BoxLoreNavHost", "Failed to queue Lore episode", e)
                    }
                }
            },
            onPodcastClick = { feedId, _, _, _ ->
                val pId = feedId?.toString() ?: ""
                w.navigate("podcast/${android.net.Uri.encode(pId)}?entryPoint=learn")
            },
        )
    }

    composable("learn/history") {
        val learnHistoryStore =
            remember {
                cx.aswin.boxlore.feature.explore
                    .LearnCuriosityHistoryStore(application)
            }
        val historyViewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.explore.LearnHistoryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.explore.LearnHistoryViewModel(
                        application = application,
                        historyStore = learnHistoryStore,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.explore.LearnHistoryScreen(
            viewModel = historyViewModel,
            bottomContentPadding = miniPlayerPadding,
            onBack = { navController.popBackStack() },
            onEpisodeClick = { episode ->
                fun encode(s: String?) = encodeNavArg(s)
                val route =
                    "episode/${episode.id}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(episode.podcastId ?: "learn")}/" +
                        "${encode(episode.podcastTitle ?: w.podcastTitleFallback)}?entryPoint=learn"
                w.navigate(route)
            },
        )
    }
}

internal fun androidx.navigation.NavGraphBuilder.addBriefingDestination(w: NavGraphWiring) {
    val navController = w.navController
    val podcastRepository = w.podcastRepository
    val playbackRepository = w.playbackRepository
    val queueManager = w.queueManager
    val miniPlayerPadding = w.session.miniPlayerPadding

    // -----------------------------------------------------------------------
    // Briefing
    // -----------------------------------------------------------------------
    composable(
        route = "briefing?region={region}",
        arguments =
        listOf(
            navArgument("region") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { backStackEntry ->
        val region = backStackEntry.arguments?.getString("region")
        cx.aswin.boxlore.core.designsystem.theme.ArtworkNavigationEntry(backStackEntry.id) {
            BriefingRoute(
                userPreferences = w.userPrefs,
                podcastRepository = podcastRepository,
                playbackRepository = playbackRepository,
                queueManager = queueManager,
                initialRegion = region,
                onBackClick = { navController.popBackStack() },
                onFeedbackClick = { w.actions.onShowFeedbackSheet() },
                bottomContentPadding = miniPlayerPadding,
                onEpisodeClick = { episode ->
                    fun encode(s: String?) = encodeNavArg(s)
                    val route =
                        "episode/${episode.id}/${encode(episode.title)}/" +
                            "${encode(episode.description.take(500))}/" +
                            "${encode(episode.imageUrl)}/" +
                            "${encode(episode.audioUrl)}/" +
                            "${episode.duration}/${encode(episode.podcastId ?: "briefing")}/" +
                            "${encode(episode.podcastTitle ?: w.podcastTitleFallback)}?entryPoint=briefing"
                    w.navigate(route)
                },
            )
        }
    }
}

internal fun androidx.navigation.NavGraphBuilder.addExploreDestination(w: NavGraphWiring) {
    val navController = w.navController
    val application = w.application
    val container = w.container
    val podcastRepository = w.podcastRepository
    val playbackRepository = w.playbackRepository
    val subscriptionRepository = w.subscriptionRepository
    val userPrefs = w.userPrefs

    // -----------------------------------------------------------------------
    // Explore
    // -----------------------------------------------------------------------
    composable(
        route = ExploreTabRoutePattern,
        arguments =
        listOf(
            navArgument("query") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("category") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("entryPoint") {
                type = NavType.StringType
                nullable = true
                defaultValue = "bottom_nav"
            },
            navArgument("tab") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { backStackEntry ->
        val category = backStackEntry.arguments?.getString("category")
        val entryPoint = backStackEntry.arguments?.getString("entryPoint") ?: "bottom_nav"
        val tab = backStackEntry.arguments?.getString("tab")

        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.explore.ExploreViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.explore.ExploreViewModel(
                        application = application,
                        podcastRepository = podcastRepository,
                        subscriptionRepository = subscriptionRepository,
                        userPrefs = userPrefs,
                        playbackRepository = playbackRepository,
                        adaptiveScorer = container.adaptiveCandidateScorer,
                        initialCategory = category,
                        initialTab = tab,
                        quickCheck = { application.apiSessions?.manager?.checkNow() == true },
                    ) as T
                },
            )

        // A link's search is typed in once for this page, never again after rotation or process death.
        LaunchedEffect(backStackEntry) {
            applyExploreLinkQuery(backStackEntry.savedStateHandle, backStackEntry.arguments?.getString("query"), viewModel::onSearchQueryChanged)
        }

        val searchRequested by remember(backStackEntry) {
            backStackEntry.savedStateHandle.getStateFlow(ExploreSearchRequestKey, false)
        }.collectAsStateWithLifecycle()

        cx.aswin.boxlore.feature.explore.ExploreScreen(
            viewModel = viewModel,
            entryPoint = entryPoint,
            searchRequested = searchRequested,
            onSearchRequestHandled = { backStackEntry.savedStateHandle[ExploreSearchRequestKey] = false },
            onPodcastClick = { podcastId, entryPointStr, genreStr, depthVal ->
                var route = "podcast/$podcastId"
                val params = mutableListOf<String>()
                params.add("entryPoint=$entryPointStr")
                if (genreStr != null) params.add("genre=$genreStr")
                if (depthVal != null) params.add("depth=$depthVal")
                if (params.isNotEmpty()) route += "?" + params.joinToString("&")
                w.navigate(route)
            },
            onEpisodeClick = { episode, podcast ->
                fun encode(s: String?) = encodeNavArg(s)
                w.navigate(
                    "episode/${encode(episode.id)}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(podcast.id)}/" +
                        "${encode(podcast.title)}" +
                        "?entryPoint=explore_for_you",
                )
            },
            onNavigateToRegionSettings = { w.navigate("settings?page=library") },
        )
    }
}
