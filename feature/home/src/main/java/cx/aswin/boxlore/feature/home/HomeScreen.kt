package cx.aswin.boxlore.feature.home

import android.content.pm.PackageManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreSnackbarHost
import cx.aswin.boxlore.core.designsystem.components.LocalMessageSheetUp
import cx.aswin.boxlore.core.designsystem.components.PromptSheetShowing
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreMiniPlayerVisible
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.downloads.CompletedDownloadItem
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.DiscoverySections
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoSlot
import cx.aswin.boxlore.feature.home.campaign.HomeCampaignCallbacks
import cx.aswin.boxlore.feature.home.campaign.HomeCampaignLogo
import cx.aswin.boxlore.feature.home.campaign.HomeCampaigns
import cx.aswin.boxlore.feature.home.campaign.LocalHomePill
import cx.aswin.boxlore.feature.home.campaign.rememberHomePill
import cx.aswin.boxlore.feature.home.components.ChangeRecommendationPodcastSheet
import cx.aswin.boxlore.feature.home.components.LocalHeroCardStyle
import cx.aswin.boxlore.feature.home.components.LocalHeroCoverShade
import cx.aswin.boxlore.feature.home.components.LocalHeroTideProgress
import cx.aswin.boxlore.feature.home.components.LocalLastSeenEpisodes
import cx.aswin.boxlore.feature.home.components.LocalUnfinishedCard
import cx.aswin.boxlore.feature.home.components.MarqueeTopTone
import cx.aswin.boxlore.feature.home.components.TopControlBar
import cx.aswin.boxlore.feature.home.components.homeHeroStyle
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@androidx.compose.runtime.Stable
data class StableHeroList(
    val list: List<SmartHeroItem>,
)

@androidx.compose.runtime.Stable
data class StablePodcastList(
    val list: List<Podcast>,
)

@androidx.compose.runtime.Stable
data class StableEpisodeList(
    val list: List<Episode>,
)

@androidx.compose.runtime.Stable
data class StableCompletedDownloadList(
    val list: List<CompletedDownloadItem>,
)

@androidx.compose.runtime.Stable
data class StableEditorialRowList(
    val list: List<HomeEditorialRow>,
)

@androidx.compose.runtime.Stable
data class StablePlaybackStateMap(
    val map: Map<String, Pair<EpisodeStatus, Float>>,
)

@androidx.compose.runtime.Stable
data class HomePlaybackUi(
    val currentPlayingPodcastId: String?,
    val currentPlayingEpisodeId: String?,
    val isPlaying: Boolean,
    val isPlayerLoading: Boolean = false,
    val downloadedEpisodeIds: Set<String> = emptySet(),
    val completedDownloads: StableCompletedDownloadList = StableCompletedDownloadList(emptyList()),
    val homeMixMode: HomeMixMode = HomeMixMode.DAILY,
)

@androidx.compose.runtime.Stable
data class HomeSheetUi(
    val showReviewPrompt: Boolean = false,
    val showPostReview: Boolean = false,
    val showFeedback: Boolean = false,
    val candidatePodcasts: List<Podcast> = emptyList(),
    /** The show the listener picked for Because you like; null while boxlore picks for them. */
    val pickedPodcastId: String? = null,
)

@androidx.compose.runtime.Stable
data class HomeFeedCallbacks(
    val onPodcastClick: (Podcast, String, String?, Int?) -> Unit,
    val onHeroArrowClick: (SmartHeroItem, Int) -> Unit,
    val onEpisodeClick: ((Episode, Podcast, String?) -> Unit)?,
    val onPlayClick: ((Podcast, android.os.Bundle?) -> Unit)?,
    val onNavigateToLibrary: (() -> Unit)?,
    val onNavigateToDownloads: (() -> Unit)?,
    val onNavigateToExplore: ((String?, String, String?) -> Unit)?,
    val onToggleSubscription: (String) -> Unit,
    val onTogglePlayback: (android.os.Bundle?) -> Unit,
    val onSelectCategory: (String?) -> Unit,
    val onPodcastSelected: (String?) -> Unit,
    val onPlayMix: (HomeMixMode) -> Unit,
    val onMixModeChanged: (HomeMixMode) -> Unit,
    val onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
    val onImportClick: () -> Unit,
    val onAiOnboardingClick: () -> Unit,
    val onDismissImportBanner: () -> Unit,
    val onBriefingClick: (String) -> Unit,
    val onDismissBriefing: () -> Unit,
    val onDismissBriefingForever: () -> Unit,
    val onFeedbackClick: () -> Unit,
    val onToggleHomePin: (String) -> Unit = {},
    val onDismissFeaturedVideoShowcaseForever: () -> Unit = {},
    val onRetrySelectedShow: () -> Unit = {},
    /** Plays the Brief, from a place in it (milliseconds) or, with null, from where the listener left it. */
    val onPlayBriefing: (Episode, Podcast, Long?) -> Unit = { _, _, _ -> },
    val onPauseBriefing: () -> Unit = {},
)

@androidx.compose.runtime.Stable
data class HomeScreenCallbacks(
    val feed: HomeFeedCallbacks,
    val onNavigateToSettings: (() -> Unit)? = null,
    val onForceReviewPrompt: () -> Unit = {},
    val onForceSurveyNps: () -> Unit = {},
    val onDismissReviewPrompt: () -> Unit = {},
    val onReviewPromptDisplayed: () -> Unit = {},
    val onDismissPostReview: () -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onNavigateToPlayStoreReview: () -> Unit = {},
    val onSubmitFeedback: suspend (String, String, String, String) -> Boolean = { _, _, _, _ -> false },
    val onNavigateToDebug: () -> Unit = {},
    val onOverrideRecommendationPodcast: (String?) -> Unit = {},
    val onNavigateToLatestEpisodes: (() -> Unit)? = null,
    val campaign: HomeCampaignCallbacks = HomeCampaignCallbacks(),
)

@Composable
@Suppress("LongParameterList", "LongMethod")
fun HomeRoute(
    podcastRepository: cx.aswin.boxlore.core.catalog.PodcastRepository,
    playbackRepository: cx.aswin.boxlore.core.playback.PlaybackRepository,
    engagementPromptCoordinator: cx.aswin.boxlore.core.catalog.EngagementPromptCoordinator,
    subscriptionRepository: cx.aswin.boxlore.core.catalog.SubscriptionRepository,
    downloadRepository: cx.aswin.boxlore.core.downloads.DownloadRepository,
    rssPodcastRepository: cx.aswin.boxlore.core.rss.RssPodcastRepository,
    adaptiveCandidateScorer: cx.aswin.boxlore.core.ranking.AdaptiveCandidateScorer,
    localCatalog: cx.aswin.boxlore.core.domain.ports.LocalCatalogPort,
    userPreferencesRepository: cx.aswin.boxlore.core.prefs.UserPreferencesRepository,
    onPodcastClick: (Podcast, String, String?, Int?) -> Unit,
    onHeroArrowClick: (SmartHeroItem, Int) -> Unit,
    onEpisodeClick: ((Episode, Podcast, String?) -> Unit)? = null, // Navigate to EpisodeInfo
    onPlayClick: ((Podcast, android.os.Bundle?) -> Unit)? = null, // Navigate directly to Player (Resume)
    onNavigateToLibrary: (() -> Unit)? = null,
    onNavigateToDownloads: (() -> Unit)? = null,
    onNavigateToLatestEpisodes: (() -> Unit)? = null,
    onNavigateToExplore: ((String?, String, String?) -> Unit)? = null,
    onNavigateToSettings: (() -> Unit)? = null,
    onNavigateToPlayStoreReview: () -> Unit = {},
    onSubmitFeedback: suspend (String, String, String, String) -> Boolean = { _, _, _, _ -> false },
    onFeedbackClick: (() -> Unit)? = null,
    onNavigateToDebug: () -> Unit = {},
    onImportClick: () -> Unit = {},
    onAiOnboardingClick: () -> Unit = {},
    onInitialContentReady: () -> Unit = {},
    onBriefingClick: (String) -> Unit = {},
    /** The campaign shown since the last boundary (the hero slide and the pill); null shows none. */
    campaign: ActiveCampaign? = null,
    /** The app's campaigns (the logo, and where the hero and pill are); null shows the wordmark and no slide or pill. */
    campaigns: HomeCampaigns? = null,
    /** Opens [ActiveCampaign]'s page from an entry on Home. */
    onOpenCampaign: (ActiveCampaign, CampaignEntry) -> Unit = { _, _ -> },
    onCampaignShown: (CampaignEntry) -> Unit = {},
    navController: NavController? = null,
    modifier: Modifier = Modifier,
) {
    val application = LocalContext.current.applicationContext as android.app.Application
    val viewModel: HomeViewModel =
        viewModel(
            factory =
            HomeViewModelAssembler.factory(
                application = application,
                deps =
                HomeViewModelDeps(
                    podcastRepository = podcastRepository,
                    playbackRepository = playbackRepository,
                    engagementCoordinator = engagementPromptCoordinator,
                    subscriptionRepository = subscriptionRepository,
                    downloadRepository = downloadRepository,
                    rssRepository = rssPodcastRepository,
                    adaptiveScorer = adaptiveCandidateScorer,
                    localCatalog = localCatalog,
                    userPreferencesRepository = userPreferencesRepository,
                    campaigns = campaigns,
                ),
            ),
        )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START) {
                    viewModel.onHomeStarted()
                } else if (event == Lifecycle.Event.ON_STOP) {
                    viewModel.onHomeStopped()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.onHomeStarted()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHomeStopped()
        }
    }

    if (navController != null) {
        DisposableEffect(navController) {
            val listener =
                NavController.OnDestinationChangedListener { _, destination, _ ->
                    val route = destination.route
                    if (route != null && route != "home" && !route.startsWith("episode") && !route.startsWith("podcast")) {
                        viewModel.selectPodcast(null)
                    }
                }
            navController.addOnDestinationChangedListener(listener)
            onDispose {
                navController.removeOnDestinationChangedListener(listener)
            }
        }
    }

    val uiState by viewModel.uiState.collectAsState()
    val homeShortcutsInLibrary by userPreferencesRepository.homeShortcutsInLibraryStream.collectAsState(initial = false)
    // Null until read, so a switched-off greeting never flashes in.
    val discoverySections by userPreferencesRepository.discoverySectionsStream.collectAsState(initial = null)
    val heroCardStyle by userPreferencesRepository.heroCardStyleStream.collectAsState(initial = remember { userPreferencesRepository.cachedHeroCardStyle })
    val heroCoverShade by userPreferencesRepository.heroCoverShadeStream.collectAsState(initial = remember { userPreferencesRepository.cachedHeroCoverShade })
    val heroTideProgress by userPreferencesRepository.heroTideProgressStream.collectAsState(initial = remember { userPreferencesRepository.cachedHeroTideProgress })
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.pinFeedback.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    var hasReportedInitialContentReady by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isLoading) {
        if (!uiState.isLoading && !hasReportedInitialContentReady) {
            withFrameNanos {}
            withFrameNanos {}
            hasReportedInitialContentReady = true
            onInitialContentReady()
        }
    }
    val isPlaying by remember(viewModel) {
        viewModel.playerState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val currentPlayingPodcastId by remember(viewModel) {
        viewModel.playerState.map { it.currentPodcast?.id }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val currentPlayingEpisodeId by remember(viewModel) {
        viewModel.playerState.map { it.currentEpisode?.id }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val isPlayerLoading by remember(viewModel) {
        viewModel.playerState.map { it.isLoading }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val showReviewPrompt by viewModel.showReviewPrompt.collectAsState()
    val showPostReview by viewModel.showPostReview.collectAsState()
    val showFeedback by viewModel.showFeedback.collectAsState()

    val candidatePodcasts by viewModel.candidatePodcasts.collectAsState(initial = emptyList())
    val pickedPodcastId by viewModel.overriddenRecPodcastId.collectAsState(initial = null)

    val downloadedEpisodeIds by viewModel.downloadedEpisodeIds.collectAsState(initial = emptySet())
    val completedDownloadItems by viewModel.completedDownloadItems.collectAsState(initial = emptyList())
    val homeMixMode by viewModel.homeMixMode.collectAsState()
    val lastSeenEpisodes by viewModel.lastSeenEpisodes.collectAsState()
    val campaignLogo by viewModel.campaignLogo.logo.collectAsState()

    val callbacks =
        remember(
            viewModel,
            onPodcastClick,
            onHeroArrowClick,
            onEpisodeClick,
            onPlayClick,
            onNavigateToLibrary,
            onNavigateToDownloads,
            onNavigateToExplore,
            onNavigateToSettings,
            onNavigateToPlayStoreReview,
            onSubmitFeedback,
            onNavigateToDebug,
            onImportClick,
            onAiOnboardingClick,
            onBriefingClick,
            onFeedbackClick,
            onNavigateToLatestEpisodes,
            onOpenCampaign,
        ) {
            HomeScreenCallbacks(
                feed =
                HomeFeedCallbacks(
                    onPodcastClick = { podcast, entryPoint, category, index ->
                        podcast.latestEpisode?.id?.let { episodeId ->
                            viewModel.markPodcastEpisodeAsSeen(podcast.id, episodeId)
                        }
                        onPodcastClick(podcast, entryPoint, category, index)
                    },
                    onHeroArrowClick = onHeroArrowClick,
                    onEpisodeClick = onEpisodeClick,
                    onPlayClick = onPlayClick,
                    onNavigateToLibrary = onNavigateToLibrary,
                    onNavigateToDownloads = onNavigateToDownloads,
                    onNavigateToExplore = onNavigateToExplore,
                    onToggleSubscription = viewModel::toggleSubscription,
                    onTogglePlayback = viewModel::togglePlayback,
                    onSelectCategory = viewModel::selectCategory,
                    onPodcastSelected = viewModel::selectPodcast,
                    onPlayMix = viewModel::playMix,
                    onMixModeChanged = viewModel::setHomeMixMode,
                    onPlayEpisode = viewModel::playEpisode,
                    onImportClick = onImportClick,
                    onAiOnboardingClick = onAiOnboardingClick,
                    onDismissImportBanner = viewModel::dismissHomeImportBanner,
                    onBriefingClick = onBriefingClick,
                    onDismissBriefing = viewModel::dismissBriefingForToday,
                    onDismissBriefingForever = viewModel::dismissBriefingForever,
                    onFeedbackClick = onFeedbackClick ?: viewModel::triggerFeedback,
                    onToggleHomePin = viewModel::toggleHomePin,
                    onDismissFeaturedVideoShowcaseForever = viewModel::dismissFeaturedVideoShowcaseForever,
                    onRetrySelectedShow = viewModel::retrySelectedShow,
                    onPlayBriefing = viewModel::playBriefing,
                    onPauseBriefing = viewModel::pauseBriefing,
                ),
                onNavigateToSettings = onNavigateToSettings,
                onForceReviewPrompt = viewModel::forceReviewPrompt,
                onForceSurveyNps = viewModel::forceSurveyNps,
                onDismissReviewPrompt = viewModel::dismissReviewPrompt,
                onReviewPromptDisplayed = viewModel::onReviewPromptDisplayed,
                onDismissPostReview = viewModel::dismissPostReview,
                onDismissFeedback = viewModel::dismissFeedback,
                onNavigateToPlayStoreReview = {
                    viewModel.markReviewed()
                    viewModel.triggerPostReview()
                    onNavigateToPlayStoreReview()
                },
                onSubmitFeedback = onSubmitFeedback,
                onNavigateToDebug = onNavigateToDebug,
                onOverrideRecommendationPodcast = viewModel::setOverriddenRecPodcast,
                onNavigateToLatestEpisodes = onNavigateToLatestEpisodes,
                campaign = HomeCampaignCallbacks(
                    onLogoShown = viewModel.campaignLogo::onLogoShown,
                    onHintReady = viewModel.campaignLogo::onHintReady,
                    onLogoClick = { logo ->
                        viewModel.campaignLogo.onLogoClick(logo)?.let { onOpenCampaign(it, CampaignEntry.LOGO) }
                    },
                ),
            )
        }

    val tidyUp by viewModel.unfinishedTidyUp.ui.collectAsState()
    // Where the hero is and whether the pill shows: at boundaries, and at once after a ×.
    val campaignState = collectHomeCampaignState(campaigns)
    val campaignActions = rememberHomeCampaignActions(campaign, campaigns, campaignState.boundary, onOpenCampaign, onCampaignShown, snackbarHostState)
    val heroPromo = rememberHeroPromo(campaign, campaignState.presence, campaignActions, campaignState.boundary)
    val homePill = rememberHomePill(campaign, campaignState.presence, campaignActions)
    androidx.compose.runtime.CompositionLocalProvider(
        LocalBriefPlace provides viewModel.briefPlace,
        LocalUnfinishedCard provides rememberUnfinishedCard(viewModel.unfinishedTidyUp, tidyUp),
        LocalLastSeenEpisodes provides lastSeenEpisodes,
        LocalHeroCardStyle provides homeHeroStyle(heroCardStyle, LocalBoxloreWindowLayout.current.usesTabletLayout),
        LocalHeroCoverShade provides heroCoverShade,
        LocalHeroTideProgress provides heroTideProgress,
        LocalHomeDiscoverySections provides discoverySections,
        LocalHeroPromo provides heroPromo,
        LocalHomePill provides homePill,
        LocalHeroPromoPending provides heroPromoPending(campaign),
    ) {
        HomeScreen(
            uiState = uiState,
            showTopBarShortcuts = !homeShortcutsInLibrary,
            playback =
            HomePlaybackUi(
                currentPlayingPodcastId = currentPlayingPodcastId,
                currentPlayingEpisodeId = currentPlayingEpisodeId,
                isPlaying = isPlaying,
                isPlayerLoading = isPlayerLoading,
                downloadedEpisodeIds = downloadedEpisodeIds,
                completedDownloads = StableCompletedDownloadList(completedDownloadItems),
                homeMixMode = homeMixMode,
            ),
            sheets =
            HomeSheetUi(
                showReviewPrompt = showReviewPrompt,
                showPostReview = showPostReview,
                showFeedback = showFeedback,
                candidatePodcasts = candidatePodcasts,
                pickedPodcastId = pickedPodcastId,
            ),
            callbacks = callbacks,
            snackbarHostState = snackbarHostState,
            modifier = modifier,
            campaignLogo = campaignLogo,
        )
        NpsSurveyHost(viewModel.npsSurvey, isPlaying = isPlaying)
        UnfinishedTidyUpHost(viewModel.unfinishedTidyUp, tidyUp, snackbarHostState)
    }
}

private fun homeScrollFraction(
    gridState: LazyStaggeredGridState,
    collapseThresholdPx: Float,
): Float {
    if (gridState.firstVisibleItemIndex > 0) {
        return 1f
    }
    return (gridState.firstVisibleItemScrollOffset / collapseThresholdPx).coerceIn(0f, 1f)
}

/** The listener's Home section switches; null while they load, which hides the greeting. */
internal val LocalHomeDiscoverySections = staticCompositionLocalOf<DiscoverySections?> { DiscoverySections() }

@Composable
private fun HomeScreenFeedContent(
    uiState: HomeUiState,
    gridState: LazyStaggeredGridState,
    playback: HomePlaybackUi,
    callbacks: HomeFeedCallbacks,
    onChangePodcastClick: () -> Unit,
    discoverySections: DiscoverySections?,
) {
    if (uiState.isError) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.home_error_loading), color = MaterialTheme.colorScheme.error)
        }
        return
    }

    PodcastFeed(
        content =
        PodcastFeedContent(
            heroItems = StableHeroList(uiState.heroItems),
            latestItems = StablePodcastList(uiState.latestEpisodes),
            subscribedItems = StablePodcastList(uiState.subscribedPodcasts),
            editorialRows = StableEditorialRowList(uiState.editorialRows),
            gridItems = StablePodcastList(uiState.discoverPodcasts),
            recommendations = StableEpisodeList(uiState.recommendations),
            selectedPodcastEpisodes = StableEpisodeList(uiState.selectedPodcastEpisodes),
            selectedShowStatus = uiState.selectedShowStatus,
        ),
        feedState =
        PodcastFeedUiState(
            discoveryGreeting = uiState.discoveryGreeting,
            selectedCategory = uiState.selectedCategory,
            selectedPodcastId = uiState.selectedPodcastId,
            briefing = uiState.briefing,
            briefingChapters = uiState.briefingChapters,
            seemsToLikePodcast = uiState.seemsToLikePodcast,
            showImportBanner = uiState.showImportBanner,
            pinnedPodcastIds = uiState.pinnedPodcastIds,
            showDiscoveryGreeting = discoverySections?.curatedRows == true,
            exploreHasForYou = discoverySections?.pickedForYou != false,
            sectionHeader = uiState.sectionHeader,
            sectionAnalytics = uiState.sectionAnalytics,
        ),
        recommendationState =
        PodcastFeedRecommendationState(
            becauseYouLikeRecommendations = StableEpisodeList(uiState.becauseYouLikeRecommendations),
            becauseYouLikePodcasts = StablePodcastList(uiState.becauseYouLikePodcasts),
            isRecommendationsLoading = uiState.isRecommendationsLoading,
            isRecommendationsFallback = uiState.isRecommendationsFallback,
            onChangePodcastClick = onChangePodcastClick,
        ),
        loadingState =
        PodcastFeedLoadingState(
            isEditorialRowsLoading = uiState.isEditorialRowsLoading,
            isFilterLoading = uiState.isFilterLoading,
            isSelectedPodcastLoading = uiState.isSelectedPodcastLoading,
            isSelectedRssRefreshing = uiState.isSelectedRssRefreshing,
            isLoading = uiState.isLoading,
        ),
        playback =
        PodcastFeedPlayback(
            player = playback,
            episodePlaybackState = StablePlaybackStateMap(uiState.episodePlaybackState),
            softExpireProgressEpisodeIds = uiState.softExpireProgressEpisodeIds,
        ),
        callbacks = callbacks,
        layout = PodcastFeedLayout(gridState = gridState),
    )
}

@Composable
private fun HomeScreenBottomSheets(
    uiState: HomeUiState,
    sheets: HomeSheetUi,
    showChangePodcastSheet: Boolean,
    callbacks: HomeScreenCallbacks,
    onDismissChangePodcastSheet: () -> Unit,
) {
    ReviewPromptHost(
        show = sheets.showReviewPrompt,
        completedCount = uiState.completedEpisodeCount,
        onDisplayed = callbacks.onReviewPromptDisplayed,
        onDismissRequest = callbacks.onDismissReviewPrompt,
        onNavigateToReview = callbacks.onNavigateToPlayStoreReview,
        onNavigateToFeedback = {
            callbacks.onDismissReviewPrompt()
            callbacks.feed.onFeedbackClick()
        },
    )

    PostReviewHost(
        show = sheets.showPostReview,
        onDismissRequest = callbacks.onDismissPostReview,
        onNavigateToFeedback = {
            callbacks.onDismissPostReview()
            callbacks.feed.onFeedbackClick()
        },
    )

    if (sheets.showFeedback) {
        val context = LocalContext.current
        val versionStr =
            remember(context) {
                try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
                } catch (_: PackageManager.NameNotFoundException) {
                    "unknown"
                }
            }

        cx.aswin.boxlore.feature.home.components.FeedbackSheet(
            appVersion = versionStr,
            onSubmit = callbacks.onSubmitFeedback,
            onRateInstead = {
                callbacks.onDismissFeedback()
                cx.aswin.boxlore.core.analytics.AnalyticsHelper
                    .trackStoreReviewOpened(method = "store_page", source = "home_feedback")
                openPlayStorePage(context)
            },
            onDismissRequest = callbacks.onDismissFeedback,
        )
    }

    if (showChangePodcastSheet) {
        ChangeRecommendationPodcastSheet(
            candidatePodcasts = sheets.candidatePodcasts,
            // The listener's own pick, not the show boxlore rotated in for them.
            selectedPodcastId = sheets.pickedPodcastId,
            onDismissRequest = onDismissChangePodcastSheet,
            onPodcastSelect = { podcast ->
                onDismissChangePodcastSheet()
                callbacks.onOverrideRecommendationPodcast(podcast?.id)
            },
        )
    }
}

/**
 * Home's review prompt once it is decided ([show]). It waits while boxlore's message sheet is up
 * ([LocalMessageSheetUp]), counts as shown ([onDisplayed]) once Home is resumed with it on screen, and
 * holds the next message while it shows ([PromptSheetShowing]). Once shown it stays up through a
 * recreated screen, as Home's survey does, so a message coming back never takes its place.
 */
@Composable
@Suppress("LongParameterList") // Whether it shows, its count, and one callback per thing the listener can do.
internal fun ReviewPromptHost(
    show: Boolean,
    completedCount: Int,
    onDisplayed: () -> Unit,
    onDismissRequest: () -> Unit,
    onNavigateToReview: () -> Unit,
    onNavigateToFeedback: () -> Unit,
) {
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(show) { if (!show) shown = false }
    if (!show || (LocalMessageSheetUp.current && !shown)) return
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!shown) {
                shown = true
                onDisplayed()
            }
        }
    }
    PromptSheetShowing()
    cx.aswin.boxlore.feature.home.components.ReviewPromptSheet(
        completedCount = completedCount,
        onDismissRequest = onDismissRequest,
        onNavigateToReview = onNavigateToReview,
        onNavigateToFeedback = onNavigateToFeedback,
    )
}

/** The review prompt's follow-up sheet; like the prompt, it holds the next message while it shows. */
@Composable
internal fun PostReviewHost(show: Boolean, onDismissRequest: () -> Unit, onNavigateToFeedback: () -> Unit) {
    if (!show) return
    PromptSheetShowing()
    cx.aswin.boxlore.feature.home.components.PostReviewSheet(onDismissRequest = onDismissRequest, onNavigateToFeedback = onNavigateToFeedback)
}

/** Home's top bar, with its analytics; over Marquee's cover it starts clear ([overArtwork]). */
@Composable
@Suppress("LongParameterList")
private fun HomeTopBar(
    scrollFractionProvider: () -> Float,
    showTopBarShortcuts: Boolean,
    callbacks: HomeScreenCallbacks,
    overArtwork: (() -> Float)? = null,
    artworkTone: MarqueeTopTone? = null,
    campaignLogo: HomeCampaignLogo? = null,
    modifier: Modifier = Modifier,
) {
    TopControlBar(
        scrollFractionProvider = scrollFractionProvider,
        modifier = modifier,
        showUtilityIcons = showTopBarShortcuts,
        overArtwork = overArtwork,
        artworkContent = artworkTone?.content ?: androidx.compose.ui.graphics.Color.Unspecified,
        logo = { color, overCover -> CampaignLogoSlot(campaignLogo, color, overCover, callbacks.campaign) },
        onFeedbackClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("feedback_clicked", "home")
            callbacks.feed.onFeedbackClick()
        },
        onFeedbackLongClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("feedback_long_clicked", "home")
            callbacks.onForceSurveyNps()
        },
        onAvatarClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("settings_clicked", "home")
            callbacks.onNavigateToSettings?.invoke()
        },
        onAvatarLongClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("avatar_long_clicked", "home")
            callbacks.onNavigateToDebug()
        },
    )
}

/**
 * Home. [campaignLogo] replaces the wordmark in the top bar while a campaign with a logo is shown;
 * it changes only at presentation boundaries.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList")
fun HomeScreen(
    uiState: HomeUiState,
    playback: HomePlaybackUi,
    sheets: HomeSheetUi,
    callbacks: HomeScreenCallbacks,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = SnackbarHostState(),
    showTopBarShortcuts: Boolean = true,
    campaignLogo: HomeCampaignLogo? = null,
) {
    TrackScreenView("home", send = {}) // visits are app opens and Home tab taps
    // Track scroll state for collapsing top bar
    val gridState = rememberLazyStaggeredGridState()
    // Your shows' and the Brief's places live above the grid, which swaps items at the tablet size.
    val sections = LocalHomeSectionsUiState.current ?: rememberHomeSectionsUiState()
    // Saved, so the show picker stays open when the activity is recreated (a density or size change).
    var showChangePodcastSheet by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }

    val collapseThresholdPx = with(LocalDensity.current) { 100.dp.toPx() }
    val scrollFraction by remember(gridState, collapseThresholdPx) {
        derivedStateOf { homeScrollFraction(gridState, collapseThresholdPx) }
    }
    val feed: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            HomeScreenFeedContent(
                uiState = uiState,
                gridState = gridState,
                playback = playback,
                callbacks = callbacks.feed,
                onChangePodcastClick = { showChangePodcastSheet = true },
                discoverySections = LocalHomeDiscoverySections.current,
            )
        }
    }
    // A server card hidden on Home offers Undo in Home's snackbar.
    CompositionLocalProvider(LocalHomeSectionsUiState provides sections, cx.aswin.boxlore.core.designsystem.servercards.LocalServerCardSnackbarHost provides snackbarHostState) {
    // One feed moves between the Marquee layout (phones) and the plain column (tablets), so folding or
    // unfolding keeps Your shows, the Brief and the rest as they were instead of building them again.
    val currentFeed by rememberUpdatedState(feed)
    val movableFeed = remember { movableContentOf { currentFeed() } }
    Box(modifier = modifier.fillMaxSize()) {
        if (HeroCardStyle.sanitize(LocalHeroCardStyle.current) == HeroCardStyle.MARQUEE) {
            MarqueeHomeLayout(
                gridState = gridState,
                // Keep the expanded height: the bar shrinks as Home scrolls, the hero must not.
                barExpanded = { scrollFraction == 0f },
                feed = movableFeed,
                topBar = { overArtwork, tone, barModifier ->
                    HomeTopBar(
                        scrollFractionProvider = { scrollFraction },
                        showTopBarShortcuts = showTopBarShortcuts,
                        callbacks = callbacks,
                        overArtwork = overArtwork,
                        artworkTone = tone,
                        campaignLogo = campaignLogo,
                        modifier = barModifier,
                    )
                },
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                HomeTopBar({ scrollFraction }, showTopBarShortcuts, callbacks, campaignLogo = campaignLogo)
                movableFeed()
            }
        }
        // Over the whole screen, so it sits above the bottom bar and mini player in either layout. The
        // phone shell doesn't report its mini player, so Home says it's there whenever an episode is loaded.
        CompositionLocalProvider(LocalBoxloreMiniPlayerVisible provides (LocalBoxloreMiniPlayerVisible.current || playback.currentPlayingEpisodeId != null)) {
            BoxloreSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
    }

    HomeScreenBottomSheets(
        uiState = uiState,
        sheets = sheets,
        showChangePodcastSheet = showChangePodcastSheet,
        callbacks = callbacks,
        onDismissChangePodcastSheet = { showChangePodcastSheet = false },
    )
}
