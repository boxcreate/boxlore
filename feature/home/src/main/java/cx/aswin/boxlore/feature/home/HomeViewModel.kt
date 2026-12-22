package cx.aswin.boxlore.feature.home

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.catalog.SharedAppDependenciesHolder
import cx.aswin.boxlore.core.catalog.content.ContentContextEngine
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.lastSeenWithArchived
import cx.aswin.boxlore.core.playback.StartingEpisodePause
import cx.aswin.boxlore.core.playback.completedEpisodeIds
import cx.aswin.boxlore.core.playback.dismissedEpisodeIds
import cx.aswin.boxlore.core.playback.pause
import cx.aswin.boxlore.core.playback.playQueue
import cx.aswin.boxlore.core.playback.togglePlayPause
import cx.aswin.boxlore.core.playback.unfinishedEpisodes
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import cx.aswin.boxlore.core.prefs.HomePinnedShows
import cx.aswin.boxlore.core.ranking.AdaptiveCandidateScorer
import cx.aswin.boxlore.feature.home.logic.FilterSelectionAction
import cx.aswin.boxlore.feature.home.logic.HomeBecauseYouLikeLogic
import cx.aswin.boxlore.feature.home.logic.HomeChipSelection
import cx.aswin.boxlore.feature.home.logic.HomeChipTap
import cx.aswin.boxlore.feature.home.logic.HomeFilterSelectionLogic
import cx.aswin.boxlore.feature.home.logic.HomeForegroundSyncLogic
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import cx.aswin.boxlore.feature.home.logic.HomeMixModeLogic
import cx.aswin.boxlore.feature.home.logic.HomeSectionController
import cx.aswin.boxlore.feature.home.logic.HomeYourShowsRanker
import cx.aswin.boxlore.feature.home.logic.featuredVideoPodcasts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Suppress("kotlin:S6310", "LongParameterList")
class HomeViewModel(
    application: Application,
    val podcastRepository: PodcastRepository,
    internal val playbackRepository: cx.aswin.boxlore.core.playback.PlaybackRepository,
    internal val engagementCoordinator: cx.aswin.boxlore.core.catalog.EngagementPromptCoordinator,
    internal val subscriptionRepository: cx.aswin.boxlore.core.catalog.SubscriptionRepository,
    internal val downloadRepository: cx.aswin.boxlore.core.downloads.DownloadRepository,
    internal val rssRepository: cx.aswin.boxlore.core.rss.RssPodcastRepository,
    internal val adaptiveScorer: AdaptiveCandidateScorer,
    internal val localCatalog: cx.aswin.boxlore.core.domain.ports.LocalCatalogPort,
    internal val userPreferencesRepository: cx.aswin.boxlore.core.prefs.UserPreferencesRepository,
) : AndroidViewModel(application) {
    val downloadedEpisodeIds: StateFlow<Set<String>> =
        downloadRepository.completedDownloadIds
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptySet(),
            )
    val completedDownloadItems: StateFlow<List<cx.aswin.boxlore.core.downloads.CompletedDownloadItem>> =
        combine(
            downloadRepository.completedDownloadItems,
            playbackRepository.completedEpisodeIds,
            playbackRepository.dismissedEpisodeIds,
        ) { items, completedEpisodeIds, dismissedEpisodeIds ->
            // Archived downloads leave the offline mix like finished ones.
            HomeMixModeLogic.eligibleOfflineItems(
                items = items,
                completedEpisodeIds = completedEpisodeIds + dismissedEpisodeIds,
            )
        }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList(),
            )
    private val _homeMixMode = MutableStateFlow(HomeMixMode.DAILY)
    val homeMixMode: StateFlow<HomeMixMode> = _homeMixMode.asStateFlow()
    // Let's leave SubscriptionRepository as is for now, it's less critical for playback state.
    // But `playbackRepository` MUST be injected.

    internal val _uiState =
        MutableStateFlow(
            HomeUiState(
                heroItems = emptyList(),
                discoverPodcasts = emptyList(),
                isLoading = true,
            ),
        )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** The campaign logo in place of the wordmark; decoded while the caches restore, shown with the first snapshot. */
    val campaignLogo = cx.aswin.boxlore.feature.home.campaign.HomeCampaignLogoPresenter(viewModelScope) { uiState.first { !it.isLoading } }

    internal val _showReviewPrompt = MutableStateFlow(false)
    val showReviewPrompt = _showReviewPrompt.asStateFlow()
    internal val reviewPromptRecorder = ReviewPromptRecorder()

    /** A review, feedback or survey sheet is up (or decided), so no other prompt is. */
    internal val isPromptSheetOpen: Boolean
        get() = _showReviewPrompt.value || _showFeedback.value || _showPostReview.value || npsSurvey.isOpen

    /** The NPS survey on screen, if any; Home decides it at a finish moment ([loadData]). */
    internal val npsSurvey =
        NpsSurveyController(
            onScheduledDisplay = { engagementCoordinator.onSurveyDisplayed() },
            onScored = { engagementCoordinator.onNpsRatingSubmitted(it) },
        )

    internal val _showPostReview = MutableStateFlow(false)
    val showPostReview = _showPostReview.asStateFlow()

    internal val _showFeedback = MutableStateFlow(false)
    val showFeedback = _showFeedback.asStateFlow()

    internal val _selectedCategory = MutableStateFlow<String?>(null)
    internal val _recommendations = MutableStateFlow<List<Episode>>(emptyList())
    internal val _isTrendingLoaded = MutableStateFlow(false)
    internal val _isRecommendationsLoaded = MutableStateFlow(false)
    internal val homeCacheRestoreGate = HomeCacheRestoreGate()
    internal val _briefingState = MutableStateFlow<Briefing?>(null)
    internal val _briefingDismissedDate = MutableStateFlow("")
    internal val _briefingChaptersState = MutableStateFlow<List<cx.aswin.boxlore.core.model.Chapter>>(emptyList())
    internal val _briefingDismissedForever = MutableStateFlow(false)

    /** Where the listener is in the Brief; see [LocalBriefPlace] for why it isn't in [uiState]. */
    internal val briefPlace by lazy { observeBriefPlace() }

    internal val briefPause by lazy { StartingEpisodePause(viewModelScope, playbackRepository.playerState) { playbackRepository.pause() } }

    internal val _seemsToLikePodcast = MutableStateFlow<Podcast?>(null)
    internal val _becauseYouLikeRecommendations = MutableStateFlow<List<Episode>>(emptyList())
    internal val _becauseYouLikePodcasts = MutableStateFlow<List<Podcast>>(emptyList())
    internal val _isBecauseYouLikeLoading = MutableStateFlow(false)
    internal val _isRecommendationsFallback = MutableStateFlow(true)

    /** Home's time-of-day section: header, rows and analytics in one value, so they change together. */
    internal val _editorialSection = MutableStateFlow(HomeEditorialSection())

    /**
     * When Home asks boxlore's server for its time-of-day section (`home_server_rows`). Owned here,
     * so rotation, resizing and folding never ask again; it does nothing until the section and the
     * switch are on ([loadEditorialRows]).
     */
    internal val homeSection: HomeSectionController by lazy {
        HomeSectionController(viewModelScope, RepositoryHomeSectionPort(podcastRepository), System::currentTimeMillis)
    }

    internal val clockContextFlow: StateFlow<HomeClockContext> =
        callbackFlow {
            fun currentClockContext(): HomeClockContext = homeClockContextNow()
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context?,
                        intent: Intent?,
                    ) {
                        trySend(currentClockContext())
                    }
                }
            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
            val context = getApplication<Application>()
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            trySend(currentClockContext())
            awaitClose { context.unregisterReceiver(receiver) }
        }.distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = homeClockContextNow(),
            )
    internal val userPrefs = userPreferencesRepository
    internal val boxcastPrefs = BoxcastPrefs(application)

    /** When boxlore was installed on this device; a backup restore doesn't carry it over. 0 if unknown. */
    internal val installedAtMs: Long by lazy {
        runCatching { application.packageManager.getPackageInfo(application.packageName, 0).firstInstallTime }
            .getOrDefault(0L)
    }
    private val _featuredVideoPodcasts = MutableStateFlow(featuredVideoPodcasts())
    val featuredVideoPodcasts: StateFlow<List<Podcast>> = _featuredVideoPodcasts.asStateFlow()
    private val _featuredVideoShowcaseDismissed =
        MutableStateFlow(boxcastPrefs.isFeaturedVideoShowcaseDismissed())
    val featuredVideoShowcaseDismissed: StateFlow<Boolean> = _featuredVideoShowcaseDismissed.asStateFlow()

    /** Recent history (bounded): what Because you like and the show picker rank from. Status reads [homeStatusHistory]. */
    internal val allHomeHistory: Flow<List<HomeListeningHistoryItem>> =
        playbackRepository
            .getRecentHistory()
            .map { history -> history.map { it.toHomeListeningHistoryItem() } }

    // Cached base data (For You)
    internal var cachedRegion: String? = null
    internal var cachedForYouTrending: List<Podcast> = emptyList()
    internal var cachedHeroItems: List<SmartHeroItem> = emptyList()
    internal var cachedLatestEpisodes: List<Podcast> = emptyList()

    /** Decides when Your shows, Daily Mix and discovery rank; never on playback progress. */
    internal val yourShowsRanker = HomeYourShowsRanker()

    internal val showsOrderRefreshGeneration = MutableStateFlow(0L)

    fun onHomeStarted(nowMs: Long = System.currentTimeMillis()) {
        if (yourShowsRanker.shouldRequestRefresh(showsOrderRefreshGeneration.value, nowMs)) {
            showsOrderRefreshGeneration.update { it + 1L }
        }
        unfinishedTidyUp.onHomeStarted()
        homeSection.onStart()
    }

    /** Home left the screen (ON_STOP): its section stops timing its next request until Home is back. */
    fun onHomeStopped() {
        homeSection.onStop()
    }

    /** Home's tidy-up of started episodes left idle: the card, the list and the automatic clean-up. */
    internal val unfinishedTidyUp: UnfinishedTidyUpController by lazy {
        UnfinishedTidyUpController(
            scope = viewModelScope,
            store = playbackRepository.unfinishedEpisodes,
            settings = userPrefs.unfinishedTidyUp,
            playingEpisodeId = { playbackRepository.playerState.value.currentEpisode?.id },
            // A tidy-up changes Daily Mix's resumes: one ranking pass, as a return to Home after listening.
            onListeningChanged = { showsOrderRefreshGeneration.update { it + 1L } },
        )
    }

    // Subscription IDs we've already eagerly warmed episodes for (once per session).
    private val eagerlyLoadedSubIds =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** The latest episode seen per show; an archived latest episode counts as seen ([lastSeenWithArchived]). */
    val lastSeenEpisodes: StateFlow<Map<String, String>> =
        combine(userPrefs.lastSeenEpisodesStream, subscriptionRepository.subscribedPodcasts, playbackRepository.dismissedEpisodeIds, ::lastSeenWithArchived)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyMap(),
            )

    fun markPodcastEpisodeAsSeen(
        podcastId: String,
        episodeId: String,
    ) {
        viewModelScope.launch {
            if (subscriptionRepository.isSubscribed(podcastId)) {
                userPrefs.setLastSeenEpisodeId(podcastId, episodeId)
                // Clears the RSS "new episodes" badge now that the user has opened/dismissed
                // this podcast; no-op for non-RSS podcasts.
                subscriptionRepository.clearRssNewEpisodesFlag(podcastId)
            }
        }
    }

    val candidatePodcasts: Flow<List<Podcast>> =
        combine(
            subscriptionRepository.subscribedPodcasts,
            allHomeHistory,
        ) { subs, history ->
            HomeBecauseYouLikeLogic.candidatePodcastsFromHistory(subs, history)
        }

    /** The show the listener picked for Because you like, or null while it rotates on its own. */
    val overriddenRecPodcastId: Flow<String?> = userPrefs.overriddenRecPodcastIdStream

    fun setOverriddenRecPodcast(podcastId: String?) {
        viewModelScope.launch {
            userPrefs.setOverriddenRecPodcastId(podcastId)
        }
    }

    // Expose region to UI
    val currentRegion = userPrefs.regionStream

    init {
        loadDailyBriefing()
        viewModelScope.launch {
            userPrefs.homeMixModeStream.collect { persistedMode ->
                _homeMixMode.value = HomeMixMode.fromPersistedValue(persistedMode)
            }
        }
        // Collect briefing dismiss state from DataStore
        viewModelScope.launch {
            userPrefs.briefingDismissedDate.collect { dismissedDate ->
                _briefingDismissedDate.value = dismissedDate
            }
        }
        viewModelScope.launch {
            userPrefs.briefingDismissedForever.collect { dismissedForever ->
                _briefingDismissedForever.value = dismissedForever
            }
        }

        // Restore local caches together before publishing Home or starting API refreshes.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            homeCacheRestoreGate.restore {
                // Sections the listener switched off stay empty instead of showing old picks.
                val sections = userPrefs.discoverySectionsStream.first()
                // Load cached recommendations
                try {
                    val cached = boxcastPrefs.getCachedRecommendationsJson()
                    if (sections.pickedForYou && cached != null) {
                        val json = Json { ignoreUnknownKeys = true }
                        val list = json.decodeFromString<List<Episode>>(cached)
                        _recommendations.value = list
                    }
                    // Load cached fallback flag
                    _isRecommendationsFallback.value = boxcastPrefs.isRecommendationsFallback()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("HomeViewModel", "Failed to load cached recommendations", e)
                }

                // Load cached "Because You Like" recommendations
                try {
                    val cached = boxcastPrefs.getCachedBylRecommendationsJson()
                    val cachedPods = boxcastPrefs.getCachedBylPodcastsJson()
                    val cachedPodId = boxcastPrefs.getCachedBylPodcastId()
                    if (sections.becauseYouLike && cachedPodId != null) {
                        val json = Json { ignoreUnknownKeys = true }
                        if (cached != null) {
                            val list = json.decodeFromString<List<Episode>>(cached)
                            _becauseYouLikeRecommendations.value = list
                        }
                        if (cachedPods != null) {
                            val podsList = json.decodeFromString<List<Podcast>>(cachedPods)
                            _becauseYouLikePodcasts.value = podsList
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("HomeViewModel", "Failed to load cached because-you-like recommendations", e)
                }
            }
        }

        // Lightweight RSS freshness checks never download or parse feed bodies.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                rssRepository.checkSubscribedFeedFreshness()
            } catch (e: Exception) {
                android.util.Log.e("HomeViewModel", "Failed to check subscribed feed freshness", e)
            }
        }

        // Start oldest-sort serial episode resolution after a delay
        startOldestSortResolution()

        observeBecauseYouLike()
    }

    // Playback state to UI
    val playerState = playbackRepository.playerState

    // Store current region for use in other scopes
    internal var activeRegion = "us"

    internal val _selectedPodcastId = MutableStateFlow<String?>(null)
    internal val _selectedShowPool = MutableStateFlow<cx.aswin.boxlore.feature.home.logic.ShowEpisodesPool?>(null)
    internal val _isSelectedPodcastLoading = MutableStateFlow(false)
    internal val _selectedShowLoadFailed = MutableStateFlow(false)
    internal val _selectedShowRetryVersion = MutableStateFlow(0L)
    internal val _isSelectedRssRefreshing = MutableStateFlow(false)
    internal val _rssRefreshVersion = MutableStateFlow(0L)
    internal val rssFeedsRefreshedThisSession =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    internal var currentUnplayedEpisodes: List<Episode> = emptyList()
    internal val _resolvedSerialEpisodes = MutableStateFlow<Map<String, Episode>>(emptyMap())
    internal val inFlightResolutions = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Shows listened to in order that have nothing left to suggest, by the place and newest episode they were checked at. */
    internal val serialCaughtUpKeys = java.util.concurrent.ConcurrentHashMap<String, String>()

    // True when the current filter selection was applied automatically (single-show state)
    // rather than by an explicit user tap. Used to decide whether to fall back to the mix
    // when the subscription set grows past one show.
    private var filterSelectionIsAuto = false

    fun selectPodcast(podcastId: String?) {
        val shows = uiState.value.subscribedPodcasts
        when (HomeChipSelection.tapKind(podcastId, _selectedPodcastId.value, onlyShowId = shows.singleOrNull()?.id)) {
            // The selection (and whether it is automatic) stays; the tap only checks the show again.
            HomeChipTap.RECHECK ->
                shows.firstOrNull { it.id == podcastId }?.let { refreshSelectedShow(it, explicitTap = true, recheck = true) }
            // Leaving Home cleared the only show's automatic selection, though its chip still looks
            // selected: the tap restores it as automatic and checks it like any re-tap.
            HomeChipTap.RESTORE_ONLY_SHOW -> applySelection(podcastId, isAuto = true, explicitTap = true, recheck = true)
            HomeChipTap.SELECT -> applySelection(podcastId, isAuto = false)
        }
    }

    /** Try again after the selected show's episodes failed to load. */
    fun retrySelectedShow() {
        _selectedShowRetryVersion.value += 1L
    }

    private fun applySelection(
        podcastId: String?,
        isAuto: Boolean,
        autoResolvedPodcast: Podcast? = null,
        explicitTap: Boolean = !isAuto,
        recheck: Boolean = false,
    ) {
        filterSelectionIsAuto = isAuto && podcastId != null
        _selectedPodcastId.value = podcastId
        SharedAppDependenciesHolder.instance
            ?.subscriptionForegroundSync
            ?.preferFeedPodcast(HomeForegroundSyncLogic.preferredFeedPodcastId(podcastId))
        if (podcastId == null) return

        // Auto-selections resolve from the fresher subscriptionRepository list (passed in by the
        // caller) so a just-subscribed RSS podcast can trigger its refresh immediately, rather than
        // waiting for uiState to catch up. Manual selections keep resolving from uiState as before.
        when {
            autoResolvedPodcast != null ->
                applySelectedPodcast(podcastId, autoResolvedPodcast, isAuto, explicitTap, recheck)
            else ->
                uiState.value.subscribedPodcasts
                    .firstOrNull { it.id == podcastId }
                    ?.let { applySelectedPodcast(podcastId, it, isAuto, explicitTap, recheck) }
        }
    }

    private fun applySelectedPodcast(
        podcastId: String,
        podcast: Podcast,
        isAuto: Boolean,
        explicitTap: Boolean,
        recheck: Boolean,
    ) {
        // Auto-selection (single show) shouldn't be reported as a user-driven filter.
        if (!isAuto) {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackHomePodcastFiltered(podcastId, podcast.title)
        }

        // Mark as seen when filtered in "Your Shows"
        val latestEpisodeId = podcast.latestEpisode?.id
        if (latestEpisodeId != null) {
            markPodcastEpisodeAsSeen(podcastId, latestEpisodeId)
        }
        refreshSelectedShow(podcast, explicitTap = explicitTap, recheck = recheck)
    }

    /**
     * Keeps the Home filter selection consistent as the subscription set changes:
     * - 0 shows → clear to the mix (nothing to show anyway).
     * - exactly 1 show → auto-select it; there is no mix to choose from.
     * - more than 1 show → default to the mix. Only clear an existing selection when it became
     *   invalid (the show was unsubscribed) or when it was auto-selected back when it was the
     *   sole show. Explicit user filters on a multi-show library are preserved.
     */
    private fun manageFilterSelectionOnSubscriptionChange() {
        viewModelScope.launch {
            subscriptionRepository.subscribedPodcasts
                .distinctUntilChanged { old, new -> old.map { it.id }.toSet() == new.map { it.id }.toSet() }
                .collect { subs -> handleSubscriptionSetChange(subs) }
        }
    }

    private fun handleSubscriptionSetChange(subs: List<Podcast>) {
        when (
            val action =
                HomeFilterSelectionLogic.decide(
                    currentSelectedId = _selectedPodcastId.value,
                    subs = subs,
                    filterSelectionIsAuto = filterSelectionIsAuto,
                )
        ) {
            FilterSelectionAction.Clear -> applySelection(null, isAuto = false)
            is FilterSelectionAction.AutoSelect ->
                applySelection(action.podcast.id, isAuto = true, autoResolvedPodcast = action.podcast)
            FilterSelectionAction.Keep -> Unit
        }
    }

    fun playMix(mode: HomeMixMode) {
        val episodes =
            HomeMixModeLogic.queueEpisodes(
                mode = mode,
                dailyEpisodes = currentUnplayedEpisodes,
                completedDownloads = completedDownloadItems.value,
            )
        if (episodes.isEmpty()) return

        cx.aswin.boxlore.core.analytics.AnalyticsHelper
            .trackPlayMixClicked(episodes.size, mode.analyticsValue)

        val app = getApplication<Application>()
        val dummyPodcast =
            Podcast(
                id = if (mode == HomeMixMode.OFFLINE) "offline_mix" else "unplayed_mix",
                title = app.getString(if (mode == HomeMixMode.OFFLINE) R.string.home_mix_offline_queue_title else R.string.home_mix_shows_queue_title),
                artist = app.getString(R.string.home_mix_queue_artist),
                imageUrl = "",
                fallbackImageUrl = null,
                description =
                app.getString(
                    if (mode == HomeMixMode.OFFLINE) R.string.home_mix_offline_queue_description else R.string.home_mix_shows_queue_description,
                ),
                genre = "Mix",
            )
        viewModelScope.launch {
            playbackRepository.playQueue(
                episodes = episodes,
                podcast = dummyPodcast,
                startIndex = 0,
                entryPoint = PlaybackEntryPoint.HOME_MIXTAPE,
            )
        }
    }

    fun setHomeMixMode(mode: HomeMixMode) {
        if (_homeMixMode.value == mode) return
        _homeMixMode.value = mode
        cx.aswin.boxlore.core.analytics.AnalyticsHelper
            .trackHomeMixModeChanged(mode.analyticsValue)
        viewModelScope.launch {
            userPrefs.setHomeMixMode(mode.analyticsValue)
        }
    }

    fun playEpisode(
        episode: Episode,
        podcast: Podcast,
        entryPoint: cx.aswin.boxlore.core.model.PlaybackEntryPoint = cx.aswin.boxlore.core.model.PlaybackEntryPoint.GENERIC,
    ) {
        viewModelScope.launch {
            if (playbackRepository.playerState.value.currentEpisode
                    ?.id == episode.id
            ) {
                playbackRepository.togglePlayPause()
            } else {
                playbackRepository.playQueue(listOf(episode), podcast, 0, entryPoint)
            }
        }
    }

    init {
        observeSelectedPodcast()
        observeDirectFeedRefresh()
        observeYourShowsCatalog()
        manageFilterSelectionOnSubscriptionChange()
        observeDiscoveryGreeting()
        loadData()
        eagerlyLoadNewSubscriptions()
    }

    private fun observeDiscoveryGreeting() {
        viewModelScope.launch {
            clockContextFlow
                .map { clock -> clock.daypart to clock.date }
                .distinctUntilChanged()
                .collect { (daypart, date) ->
                    _uiState.update { state ->
                        state.copy(discoveryGreeting = discoveryGreetingFor(daypart, date))
                    }
                }
        }
    }

    fun setRegion(region: String) {
        viewModelScope.launch {
            userPrefs.setRegion(region)
        }
    }

    fun selectCategory(category: String?) {
        _selectedCategory.value = category
        cx.aswin.boxlore.core.analytics.AnalyticsHelper
            .trackDiscoverCategoryFiltered(category ?: "All")
    }

    fun toggleSubscription(podcastId: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val podcast =
                state.editorialRows
                    .asSequence()
                    .flatMap { it.podcasts.asSequence() }
                    .firstOrNull { it.id == podcastId }
                    ?: state.discoverPodcasts.find { it.id == podcastId }
                    ?: state.heroItems.find { it.podcast.id == podcastId }?.podcast

            if (podcast != null) {
                subscriptionRepository.toggleSubscription(podcast)
                val isSubscribed = subscriptionRepository.isSubscribed(podcast.id)

                if (!isSubscribed) {
                    userPrefs.removeLastSeenEpisodeId(podcastId)
                    userPrefs.removePodcastIdFromManualOrderAndPins(podcastId)
                }
            }
        }
    }

    fun togglePlayback(entryPointContext: android.os.Bundle? = null) {
        playbackRepository.togglePlayPause(entryPointContext)
    }

    /**
     * The review sheet is on screen with Home resumed: the prompt's milestone, cooldown and promoter
     * hand-off are used up now, and `engagement_prompt_shown` sent once.
     */
    fun onReviewPromptDisplayed() {
        val record = reviewPromptRecorder.displayed() ?: return
        viewModelScope.launch {
            engagementCoordinator.recordProactivePromptShown()
            userPrefs.markReviewPromptShown()
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackEngagementPromptShown(
                promptType = record.promptType,
                source = record.source,
                completedEpisodes = record.completedEpisodes,
                npsScore = record.npsScore,
            )
        }
    }

    fun dismissReviewPrompt() {
        _showReviewPrompt.value = false
    }

    fun dismissPostReview() {
        _showPostReview.value = false
    }

    fun dismissFeedback() {
        _showFeedback.value = false
    }

    fun triggerFeedback() {
        _showReviewPrompt.value = false
        _showPostReview.value = false
        _showFeedback.value = true
    }

    /** Debug: Force-show the review prompt (long-press feedback icon) */
    fun forceReviewPrompt() {
        _showFeedback.value = false
        _showPostReview.value = false
        _showReviewPrompt.value = true
    }

    /** Opens the NPS survey by hand (long-press Feedback), whatever its schedule; it doesn't use the schedule up. */
    fun forceSurveyNps() {
        _showReviewPrompt.value = false
        _showPostReview.value = false
        _showFeedback.value = false
        npsSurvey.open(manual = true, copy = npsSurveyCopy())
    }

    /**
     * The survey's wording, with any overrides from its PostHog flag. It is read in English: the
     * question titles sent with the answers must match PostHog's survey whatever the App language;
     * the sheet shows its own translated wording ([NpsSurveyCopy.withStrings]).
     */
    internal fun npsSurveyCopy() =
        NpsSurveyCopy(
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.surveyCopyOverrides(NpsSurveyDefinition.COPY_FLAG),
            npsEnglishStrings(getApplication()),
        )

    fun triggerPostReview() {
        _showReviewPrompt.value = false
        _showPostReview.value = true
    }

    fun markReviewed() {
        viewModelScope.launch {
            userPrefs.markReviewed()
            _showReviewPrompt.value = false
            _showPostReview.value = true
        }
    }

    /**
     * Warms episode data for shows subscribed *during* this session so a freshly added show has
     * content ready for the mixtape and the Home filter view immediately — without waiting for the
     * periodic background sync. Existing subs (present on first emission) are handled by
     * the app shell; this only reacts to genuinely new additions.
     */
    private fun eagerlyLoadNewSubscriptions() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var seenFirstEmission = false
            subscriptionRepository.subscribedPodcasts.collect { subs ->
                if (!seenFirstEmission) {
                    seenFirstEmission = true
                    subs.forEach { eagerlyLoadedSubIds.add(it.id) }
                    return@collect
                }
                val newlyAdded = subs.filter { eagerlyLoadedSubIds.add(it.id) }
                if (newlyAdded.isEmpty()) return@collect

                for (pod in newlyAdded) {
                    warmUpNewSubscription(pod)
                }
            }
        }
    }

    /**
     * Warms a single freshly-subscribed show: tops up its RSS catalog or syncs its latest
     * episode, so it's ready for the mixtape and Home filter view without waiting for the next
     * foreground subscription sync. Failures are logged and swallowed per-podcast so one bad
     * feed doesn't stop the rest of the batch in [eagerlyLoadNewSubscriptions].
     */
    private suspend fun warmUpNewSubscription(pod: Podcast) {
        try {
            if (pod.isRss) {
                // RSS catalogs are stored at subscribe time; this tops up latest
                // episodes cheaply (HEAD-gated) so the filter view is fresh.
                rssRepository.refreshCatalogIfNeeded(pod.id).getOrThrow()
            } else {
                warmUpNewPiSubscription(pod)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e(
                "HomeViewModel",
                "Eager load for new sub ${pod.id} failed",
                e,
            )
        }
    }

    private suspend fun warmUpNewPiSubscription(pod: Podcast) {
        val foregroundSync =
            SharedAppDependenciesHolder.instance?.subscriptionForegroundSync
        if (foregroundSync != null) {
            foregroundSync.requestCatalogIngest(pod.id)
            return
        }
        if (pod.latestEpisode != null) return
        podcastRepository
            .syncSubscriptions(listOf(pod.id))
            .forEach { (podId, episode) ->
                subscriptionRepository.updateLatestEpisode(podId, episode)
            }
    }

    fun dismissHomeImportBanner() {
        viewModelScope.launch {
            userPrefs.dismissHomeImportBanner()
        }
    }

    fun dismissBriefingForToday() {
        val currentBriefing = _briefingState.value
        if (currentBriefing != null) {
            viewModelScope.launch {
                userPrefs.dismissBriefing(currentBriefing.date)
            }
        }
    }

    /** The Brief card's Always hide: the same choice as turning the Brief off in LeaveMeAlone. */
    fun dismissBriefingForever() {
        viewModelScope.launch {
            val sections = userPrefs.discoverySectionsStream.first()
            userPrefs.dismissBriefingForever()
            if (sections.dailyBrief) {
                cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackRecommendationSectionToggled(
                    cx.aswin.boxlore.core.prefs.DiscoverySection.DAILY_BRIEF,
                    enabled = false,
                    source = "brief_card",
                    sectionsOff = sections.with(cx.aswin.boxlore.core.prefs.DiscoverySection.DAILY_BRIEF, false).offCount,
                )
            }
        }
    }

    fun dismissFeaturedVideoShowcaseForever() {
        boxcastPrefs.dismissFeaturedVideoShowcaseForever()
        _featuredVideoShowcaseDismissed.value = true
    }

    private val _pinFeedback = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val pinFeedback = _pinFeedback.asSharedFlow()

    fun toggleHomePin(podcastId: String) {
        viewModelScope.launch {
            val result = userPrefs.toggleHomePinnedPodcastId(podcastId)
            if (result == HomePinnedShows.ToggleResult.AtCapacity) {
                _pinFeedback.emit(HomePinnedShows.capacityUserMessage())
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
    }
}

/** The phone's time of day, date, zone and the zone's UTC offset right now, in the zone set now (after any travel). */
internal fun homeClockContextNow(): HomeClockContext {
    val clock = java.time.Clock.systemDefaultZone()
    val now = java.time.ZonedDateTime.now(clock)
    return HomeClockContext(
        daypart = ContentContextEngine(clock).currentDaypart(),
        date = now.toLocalDate(),
        zone = now.zone.id,
        offsetMinutes = now.offset.totalSeconds / 60,
    )
}
