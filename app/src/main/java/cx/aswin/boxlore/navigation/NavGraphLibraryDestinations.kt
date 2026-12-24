package cx.aswin.boxlore.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.playback.playEpisode
import cx.aswin.boxlore.feature.home.CampaignDebugAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal fun androidx.navigation.NavGraphBuilder.addDebugDestination(w: NavGraphWiring) {
    val navController = w.navController
    val container = w.container
    val playbackRepository = w.playbackRepository
    val subscriptionRepository = w.subscriptionRepository
    val userPrefs = w.userPrefs

    // -----------------------------------------------------------------------
    // Debug
    // -----------------------------------------------------------------------
    page("debug") {
        cx.aswin.boxlore.feature.home.DebugScreen(
            playbackRepository = playbackRepository,
            subscriptionRepository = subscriptionRepository,
            userPreferencesRepository = userPrefs,
            adaptiveRankingRepository = container.adaptiveRankingRepository,
            engagementPromptCoordinator = w.application.engagementPromptCoordinator,
            bottomContentPadding = w.session.miniPlayerPadding,
            onBack = { navController.popBackStack() },
            campaigns =
            CampaignDebugAccess(
                campaigns = { container.campaigns },
                canApplyNow = BuildConfig.DEBUG || BuildConfig.BOXLORE_ISOLATED_TESTS,
            ),
        )
    }
}

@Suppress("CyclomaticComplexMethod", "LongMethod")
internal fun androidx.navigation.NavGraphBuilder.addLibraryDestinations(w: NavGraphWiring) {
    val navController = w.navController
    val container = w.container
    val playbackRepository = w.playbackRepository
    val downloadRepository = w.downloadRepository
    val subscriptionRepository = w.subscriptionRepository
    val folderRepository = w.folderRepository
    val userPrefs = w.userPrefs
    val smartDownloadManager = w.smartDownloadManager
    val queueManager = w.queueManager
    val scope = w.scope
    val currentEpisode = w.session.currentEpisode
    val isOnline = w.isOnline
    var isSyncingSmartDownloads by w.isSyncingSmartDownloads

    // -----------------------------------------------------------------------
    // Library
    // -----------------------------------------------------------------------
    page("library") {
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.library.LibraryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.library.LibraryViewModel(
                        subscriptionRepository,
                        playbackRepository,
                        downloadRepository,
                        userPrefs,
                        container.adaptiveCandidateScorer,
                        folderRepository,
                    ) as T
                },
            )
        val playlists by w.playlistRepository.playlists.collectAsStateWithLifecycle(initialValue = emptyList())
        cx.aswin.boxlore.feature.library.LibraryScreen(
            viewModel = viewModel,
            playlists =
            cx.aswin.boxlore.feature.library.LibraryPlaylistsCard(
                coverUrls = playlists.mapNotNull { it.coverUrls.firstOrNull() },
                onClick = { w.navigate(NavRoutes.LIBRARY_PLAYLISTS) },
            ),
            onNavigateToLiked = { w.navigate("library/liked") },
            onNavigateToSubscriptions = { w.navigate(NavRoutes.LIBRARY_SUBSCRIPTIONS) },
            onNavigateToDownloads = { w.navigate(NavRoutes.LIBRARY_DOWNLOADS) },
            onNavigateToHistory = { w.navigate("library/history") },
            onNavigateToSettings = { w.navigate("settings?page=hub") },
            onNavigateToDebug = { w.navigate("debug") },
            onFeedbackClick = { w.actions.onShowFeedbackSheet() },
            onPodcastClick = { podcastId ->
                w.navigate("podcast/${android.net.Uri.encode(podcastId)}?entryPoint=library_hub")
            },
            onFindPodcasts = {
                w.navigate("explore?entryPoint=library_subscriptions_empty_state") {
                    popUpTo("home")
                }
            },
        )
    }

    page("library/history") {
        val historyScope = androidx.compose.runtime.rememberCoroutineScope()
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.history.HistoryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.history.HistoryViewModel(
                        playbackRepository,
                        storySeen = userPrefs.seenListeningStoryStream,
                        markStorySeen = userPrefs::setSeenListeningStory,
                    ) as T
                },
            )
        val openEpisode: (cx.aswin.boxlore.core.model.ListeningHistoryItem) -> Unit = { item ->
            fun encode(s: String?) = android.net.Uri.encode(s?.ifEmpty { "_" } ?: "_")
            val desc = w.context.getString(cx.aswin.boxlore.R.string.app_history_resume_description)
            w.navigate(
                "episode/${item.episodeId}/${encode(item.episodeTitle)}/" +
                    "${encode(desc)}/" +
                    "${encode(item.episodeImageUrl ?: item.podcastImageUrl)}/" +
                    "${encode(item.episodeAudioUrl)}/" +
                    "${item.durationMs}/${encode(item.podcastId)}/" +
                    "${encode(item.podcastName)}" +
                    "?entryPoint=library_history",
            )
        }
        cx.aswin.boxlore.feature.history.HistoryScreen(
            viewModel = viewModel,
            onBack = { navController.popBackStack() },
            onEpisodeClick = openEpisode,
            onPlayEpisode = { item ->
                val audio = item.episodeAudioUrl
                // A restored or synced row without its audio address: its episode page finds the episode to play.
                if (audio.isNullOrBlank()) {
                    openEpisode(item)
                    return@HistoryScreen
                }
                val episode =
                    cx.aswin.boxlore.core.model.Episode(
                        id = item.episodeId,
                        title = item.episodeTitle,
                        description = "",
                        audioUrl = audio,
                        imageUrl = item.episodeImageUrl,
                        podcastImageUrl = item.podcastImageUrl,
                        podcastTitle = item.podcastName,
                        podcastId = item.podcastId,
                        duration = (item.durationMs / 1000L).toInt(),
                        enclosureType = item.enclosureType,
                        contextSourceId = "library_history",
                    )
                val podcast =
                    cx.aswin.boxlore.core.model.Podcast(
                        id = item.podcastId,
                        title = item.podcastName,
                        artist = "",
                        imageUrl = item.podcastImageUrl ?: item.episodeImageUrl.orEmpty(),
                    )
                historyScope.launch { playbackRepository.playEpisode(episode, podcast) }
            },
            isMiniPlayerVisible = currentEpisode != null,
            onOpenShow = { podcastId ->
                w.navigate("podcast/${android.net.Uri.encode(podcastId)}?entryPoint=library_history")
            },
            onExploreClick = {
                w.navigate("explore?entryPoint=library_history_empty_state") {
                    popUpTo("home")
                }
            },
        )
    }

    page("library/liked") {
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.library.LibraryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.library.LibraryViewModel(
                        subscriptionRepository,
                        playbackRepository,
                        downloadRepository,
                        userPrefs,
                        container.adaptiveCandidateScorer,
                        folderRepository,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.library.LikedEpisodesScreen(
            viewModel = viewModel,
            onBack = { navController.popBackStack() },
            // A plain queue: New Episodes' context tag would report these plays as New Episodes.
            onPlayEpisodes = { episodes, fallbackPodcast -> queueManager.playEpisodes(episodes, fallbackPodcast) },
            onEpisodeClick = { episode, podcast ->
                fun encode(s: String?) = android.net.Uri.encode(s?.ifEmpty { "_" } ?: "_")
                w.navigate(
                    "episode/${episode.id}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(podcast.id)}/" +
                        "${encode(podcast.title)}" +
                        "?entryPoint=library_liked_episodes",
                )
            },
            onExploreClick = {
                w.navigate("explore?entryPoint=library_history_empty_state") {
                    popUpTo("home")
                }
            },
        )
    }

    page(
        "library/subscriptions?tab={tab}",
        arguments =
        listOf(
            navArgument("tab") {
                type = NavType.IntType
                defaultValue = cx.aswin.boxlore.core.prefs.SubscriptionsDefaultTab.NAV_USE_PREF
            },
        ),
        deepLinks =
        listOf(
            navDeepLink { uriPattern = "boxlore://library/subscriptions?tab={tab}" },
            navDeepLink { uriPattern = "boxlore://library/subscriptions" },
            navDeepLink { uriPattern = "boxcast://library/subscriptions?tab={tab}" },
            navDeepLink { uriPattern = "boxcast://library/subscriptions" },
        ),
    ) { backStackEntry ->
        val navTab =
            backStackEntry.arguments?.getInt("tab")
                ?: cx.aswin.boxlore.core.prefs.SubscriptionsDefaultTab.NAV_USE_PREF
        val initialTab =
            cx.aswin.boxlore.core.prefs.SubscriptionsDefaultTab.resolveIndex(
                navTab = navTab,
                preferred = userPrefs.cachedSubscriptionsDefaultTab,
            )
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.library.LibraryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.library.LibraryViewModel(
                        subscriptionRepository,
                        playbackRepository,
                        downloadRepository,
                        userPrefs,
                        container.adaptiveCandidateScorer,
                        folderRepository,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.library.SubscriptionsScreen(
            viewModel = viewModel,
            onBack = {
                when (resolveLaunchSubscriptionsBack(w.session.openedToLandingOnLaunch.value)) {
                    LaunchSubscriptionsBackAction.NavigateHome -> {
                        w.session.openedToLandingOnLaunch.value = false
                        navController.navigateHomeFromLaunchSubscriptions()
                    }
                    LaunchSubscriptionsBackAction.PopBackStack -> navController.popBackStack()
                }
            },
            onPodcastClick = { podcastId ->
                w.navigate(
                    "podcast/${android.net.Uri.encode(podcastId)}?entryPoint=library_subscriptions",
                )
            },
            onExploreClick = {
                w.navigate("explore?entryPoint=library_subscriptions_empty_state") {
                    popUpTo("home")
                }
            },
            onPlayEpisodes = { episodes, fallbackPodcast -> queueManager.playContextEpisodes(episodes, fallbackPodcast) },
            onEpisodeClick = { episode, podcast, entryPointStr ->
                fun encode(s: String?) = android.net.Uri.encode(s?.ifEmpty { "_" } ?: "_")
                val entryPointQuery = if (entryPointStr != null) "?entryPoint=$entryPointStr" else ""
                w.navigate(
                    "episode/${encode(episode.id)}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(podcast.id)}/" +
                        "${encode(podcast.title)}" +
                        entryPointQuery,
                )
            },
            isPlayerActive = currentEpisode != null,
            initialTab = initialTab,
        )
    }

    page(NavRoutes.LIBRARY_DOWNLOADS) {
        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.library.LibraryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.library.LibraryViewModel(
                        subscriptionRepository,
                        playbackRepository,
                        downloadRepository,
                        userPrefs,
                        container.adaptiveCandidateScorer,
                        folderRepository,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.library.DownloadedEpisodesScreen(
            viewModel = viewModel,
            userPrefs = userPrefs,
            isOffline = !isOnline,
            onBack = {
                when (resolveLaunchSubscriptionsBack(w.session.openedToLandingOnLaunch.value)) {
                    LaunchSubscriptionsBackAction.NavigateHome -> {
                        w.session.openedToLandingOnLaunch.value = false
                        navController.navigateHomeFromLaunchSubscriptions()
                    }
                    LaunchSubscriptionsBackAction.PopBackStack -> navController.popBackStack()
                }
            },
            isPlayerActive = currentEpisode != null,
            onPodcastShowClick = { podcastId, podcastTitle ->
                android.util.Log.d("NavHost", "onPodcastShowClick: id=$podcastId title=$podcastTitle")
                val encodedTitle = android.net.Uri.encode(podcastTitle.ifEmpty { "_" })
                val encodedId = android.net.Uri.encode(podcastId.ifEmpty { "_" })
                w.navigate("library/downloads/show?podcastId=$encodedId&podcastTitle=$encodedTitle")
            },
            onExploreClick = {
                w.navigate("explore?entryPoint=library_downloads_empty_state") {
                    popUpTo("home")
                }
            },
            onSettingsClick = { w.navigate(NavRoutes.LIBRARY_DOWNLOADS_SETTINGS) },
            isSyncing = isSyncingSmartDownloads,
            onSyncNow = {
                scope.launch(Dispatchers.IO) {
                    isSyncingSmartDownloads = true
                    try {
                        // Check followed feeds first, so a new episode not yet seen can be picked.
                        cx.aswin.boxlore.core.downloads.SmartDownloadSyncNow.run(
                            checkFeeds = { container.subscriptionForegroundSync.refreshNow() },
                            sync = { smartDownloadManager.performSync(isManual = true) },
                        )
                    } finally {
                        isSyncingSmartDownloads = false
                    }
                }
            },
        )
    }

    page(
        route = "library/downloads/show?podcastId={podcastId}&podcastTitle={podcastTitle}",
        arguments =
        listOf(
            navArgument("podcastId") {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument("podcastTitle") {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) { backStackEntry ->
        val podcastId = backStackEntry.arguments?.getString("podcastId") ?: ""
        val podcastTitle = backStackEntry.arguments?.getString("podcastTitle") ?: ""

        val viewModel =
            androidx.lifecycle.viewmodel.compose.viewModel<cx.aswin.boxlore.feature.library.LibraryViewModel>(
                factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = cx.aswin.boxlore.feature.library.LibraryViewModel(
                        subscriptionRepository,
                        playbackRepository,
                        downloadRepository,
                        userPrefs,
                        container.adaptiveCandidateScorer,
                        folderRepository,
                    ) as T
                },
            )
        cx.aswin.boxlore.feature.library.DownloadedShowEpisodesScreen(
            viewModel = viewModel,
            podcastId = podcastId,
            podcastTitle = podcastTitle,
            onBack = { navController.popBackStack() },
            isPlayerActive = currentEpisode != null,
            onEpisodeClick = { episode, podcast ->
                fun encode(s: String?) = android.net.Uri.encode(s?.ifEmpty { "_" } ?: "_")
                w.navigate(
                    "episode/${episode.id}/${encode(episode.title)}/" +
                        "${encode(episode.description.take(500))}/" +
                        "${encode(episode.imageUrl)}/" +
                        "${encode(episode.audioUrl)}/" +
                        "${episode.duration}/${encode(podcast.id)}/" +
                        "${encode(podcast.title)}" +
                        "?entryPoint=library_downloaded_episodes",
                )
            },
        )
    }
}
