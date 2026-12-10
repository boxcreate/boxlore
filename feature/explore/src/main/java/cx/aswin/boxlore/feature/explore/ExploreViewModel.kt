package cx.aswin.boxlore.feature.explore

import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.catalog.SubscriptionRepository
import cx.aswin.boxlore.core.catalog.cachedHomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.catalog.homesection.HomeSectionKey
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.network.NetworkModule
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.getHistoryForRecommendations
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import cx.aswin.boxlore.core.prefs.ExploreDefaultTab
import cx.aswin.boxlore.core.ranking.AdaptiveCandidateScorer
import cx.aswin.boxlore.core.ranking.CandidateSource
import cx.aswin.boxlore.core.ranking.EpisodeRankingInput
import cx.aswin.boxlore.core.ranking.PodcastRankingInput
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.feature.explore.logic.ExploreBrowseLogic
import cx.aswin.boxlore.feature.explore.logic.ExploreCheckedRead
import cx.aswin.boxlore.feature.explore.logic.ExploreForYouRefreshKey
import cx.aswin.boxlore.feature.explore.logic.ExploreForYouRefresher
import cx.aswin.boxlore.feature.explore.logic.ExploreHiddenShowsLogic
import cx.aswin.boxlore.feature.explore.logic.ExploreLoadFailures
import cx.aswin.boxlore.feature.explore.logic.ExploreMoodChip
import cx.aswin.boxlore.feature.explore.logic.ExploreQuickCheck
import cx.aswin.boxlore.feature.explore.logic.ExploreSharedRecommendationsLogic
import cx.aswin.boxlore.feature.explore.logic.ExploreTopChartPaging
import cx.aswin.boxlore.feature.explore.logic.debouncedShowSearchText
import java.util.Calendar
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchTab { SHOWS, EPISODES }

/**
 * What a Try again button on Explore asks for again. [QUICK_CHECK] runs the quick check, then reads
 * again what it held back ([ExploreQuickCheck]).
 */
enum class ExploreRetry { SHOW_SEARCH, TOP_CHART, NEXT_TOP_CHART_PAGE, TOPIC, QUICK_CHECK }

sealed interface ExploreUiState {
    data object Loading : ExploreUiState
    data class Success(
        val trending: List<Podcast> = emptyList(),
        val searchResults: List<Podcast> = emptyList(),
        val recommendations: List<Episode> = emptyList(),
        val subscribedIds: Set<String> = emptySet(), // For badging
        val currentCategory: String = "All",
        val searchQuery: String = "",
        val isSearching: Boolean = false,
        val isLoading: Boolean = false, // For showing skeleton in grid area only
        /** The open mood collection's English title (what analytics records); also whether one is open. */
        val currentVibe: String? = null,
        /** The open collection's ID, which its heading looks the mood up by. */
        val currentVibeId: String? = null,
        /** The open collection's icon name, for a server row that isn't a curated mood. */
        val currentVibeIcon: String? = null,
        /** The open collection's title in the app's language, resolved on screen; null shows [currentVibe]. */
        @StringRes val currentVibeTitleRes: Int? = null,
        /** For you's mood chips; their titles resolve on screen, so they follow the app language. */
        val suggestedVibes: List<ExploreMoodChip> = emptyList(),
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = true,
        val selectedTab: Int = 1, // 0 for Trending, 1 for For You (default)
        /** False while Picked for you is off: Explore then has only the Top tab. */
        val hasForYou: Boolean = true,
        val isRecommendationsLoading: Boolean = false,
        val isRecommendationsFallback: Boolean = true,
        val searchTab: SearchTab = SearchTab.SHOWS,
        val semanticSearchResults: List<Episode> = emptyList(),
        /** Podcast-vector hits from the same semantic request (additive `feeds`). */
        val semanticPodcastResults: List<Podcast> = emptyList(),
        val isSemanticLoading: Boolean = false,
        val hasPerformedSemanticSearch: Boolean = false,
        /** Hybrid `/v2/search` hits not already in Meili typeahead. */
        val alsoFoundResults: List<Podcast> = emptyList(),
        /** The show search couldn't be read: no results means Try again, not no matches. */
        val showSearchFailed: Boolean = false,
        /** The Top chart's first page couldn't be read: no shows means Try again. */
        val topChartFailed: Boolean = false,
        /** The next Top chart page couldn't be read; the chart hasn't ended. */
        val nextTopChartPageFailed: Boolean = false,
        /** The open mood collection couldn't be read: Try again, not "nothing here". */
        val topicFailed: Boolean = false,
        /** Reads refused until this phone passes the quick check: a notice that starts it, not "nothing found". */
        val quickCheck: ExploreQuickCheck = ExploreQuickCheck(),
    ) : ExploreUiState
    data class Error(val message: String) : ExploreUiState
}

private data class ExplorePrimarySlice(
    val subscribedIds: Set<String>,
    val category: String,
    val trending: List<Podcast>,
    val searchResults: List<Podcast>,
    val query: String,
)

private data class ExploreLoadingSlice(
    val isLoading: Boolean,
    val isLoadingMore: Boolean,
    val hasMore: Boolean,
    val failures: ExploreLoadFailures,
)

private data class ExploreRecsSlice(
    val currentVibe: String?,
    val suggestedVibes: List<ExploreMoodChip>,
    val selectedTab: Int,
    val recommendations: List<Episode>,
    val isRecommendationsLoading: Boolean,
    val isRecommendationsFallback: Boolean,
    val hasForYou: Boolean = true,
    val currentTopic: ExploreTopicMeta? = null,
)

/** The open collection's ID, its translated title and, for a server row, its icon name. */
private data class ExploreTopicMeta(val vibeId: String, val iconName: String?, @StringRes val titleRes: Int?)

/** For you picks from one refresh; not [fresh] when they are the last good picks kept from earlier. */
private class ForYouPicks(val episodes: List<Episode>, val isFallback: Boolean, val fresh: Boolean)

private data class ExploreSearchSlice(
    val searchTab: SearchTab,
    val semanticSearchResults: List<Episode>,
    val semanticPodcastResults: List<Podcast>,
    val isSemanticLoading: Boolean,
    val hasPerformedSemanticSearch: Boolean,
    val alsoFoundResults: List<Podcast>,
)

class ExploreViewModel(
    application: android.app.Application,
    private val podcastRepository: PodcastRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val userPrefs: cx.aswin.boxlore.core.prefs.UserPreferencesRepository,
    private val playbackRepository: PlaybackRepository,
    private val adaptiveScorer: AdaptiveCandidateScorer,
    initialCategory: String? = null,
    initialTab: String? = null,
    /**
     * Runs the quick check the listener asked for (past a Skip); true when it passed. Without one
     * (previews, tests) it never passes.
     */
    private val quickCheck: suspend () -> Boolean = { false },
) : androidx.lifecycle.AndroidViewModel(application) {

    private val _hasForYou = MutableStateFlow(userPrefs.cachedPickedForYou)

    private val initialSelectedTab =
        ExploreDefaultTab.resolveIndex(
            navTab = initialTab,
            hasCategory = initialCategory != null,
            preferred = userPrefs.cachedExploreDefaultTab,
            forYouAvailable = _hasForYou.value,
        )

    private val _uiState = MutableStateFlow<ExploreUiState>(
        ExploreUiState.Success(
            trending = emptyList(),
            searchResults = emptyList(),
            recommendations = emptyList(),
            subscribedIds = emptySet(),
            currentCategory = initialCategory ?: "All",
            searchQuery = "",
            isSearching = false,
            isLoading = true,
            currentVibe = null,
            suggestedVibes = emptyList(),
            isLoadingMore = false,
            selectedTab = initialSelectedTab,
            isRecommendationsLoading = false,
            isRecommendationsFallback = true,
            searchTab = SearchTab.SHOWS,
            semanticSearchResults = emptyList(),
            semanticPodcastResults = emptyList(),
            isSemanticLoading = false,
            hasPerformedSemanticSearch = false,
            alsoFoundResults = emptyList(),
        )
    )
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()
    val playerState = playbackRepository.playerState

    // Internal state to combine
    private val _searchQuery = MutableStateFlow("")
    private val _currentCategory = MutableStateFlow(initialCategory ?: "All") // Use it here
    private val _trendingPodcasts = MutableStateFlow<List<Podcast>>(emptyList())
    private val _searchResults = MutableStateFlow<List<Podcast>>(emptyList())
    private val _selectedTab = MutableStateFlow(initialSelectedTab)
    private val _recommendations = MutableStateFlow<List<Episode>>(emptyList())
    private val _isRecommendationsLoading = MutableStateFlow(false)
    private val _isRecommendationsFallback = MutableStateFlow(true)
    private val _searchTab = MutableStateFlow(SearchTab.SHOWS)
    private val _semanticSearchResults = MutableStateFlow<List<Episode>>(emptyList())
    private val _semanticPodcastResults = MutableStateFlow<List<Podcast>>(emptyList())
    private val _isSemanticLoading = MutableStateFlow(false)
    private val _hasPerformedSemanticSearch = MutableStateFlow(false)
    private val _alsoFoundResults = MutableStateFlow<List<Podcast>>(emptyList())

    // Seen/cached podcasts for eager zero-latency substring client-side matching
    private val _seenPodcasts = java.util.concurrent.ConcurrentHashMap<String, Podcast>()
    private val _localSubstringResults = MutableStateFlow<List<Podcast>>(emptyList())

    // Combine local substring matches and Meili/catalog remote results (also-found stays separate)
    private val _combinedSearchResults = combine(_localSubstringResults, _searchResults) { local, remote ->
        val seenIds = mutableSetOf<String>()
        val combined = mutableListOf<Podcast>()

        remote.forEach {
            if (seenIds.add(it.id)) {
                combined.add(it)
            }
        }
        local.forEach {
            if (seenIds.add(it.id)) {
                combined.add(it)
            }
        }
        combined
    }

    private val _isLoading = MutableStateFlow(true) // Explicit loading state

    // Vibe Prompt State
    private val _currentVibe = MutableStateFlow<String?>(null)
    private val _currentTopic = MutableStateFlow<ExploreTopicMeta?>(null)
    private val _suggestedVibes = MutableStateFlow<List<ExploreMoodChip>>(emptyList())

    // Search Job to cancel previous searches
    private var searchJob: Job? = null

    // Pagination State
    private var topChart = ExploreTopChartPaging()
    private val PAGE_SIZE = 20
    private val searchTieWindow = 4
    private val _isLoadingMore = MutableStateFlow(false)
    private val _hasMorePages = MutableStateFlow(true)
    private val _failures = MutableStateFlow(ExploreLoadFailures())
    private val _quickCheck = MutableStateFlow(ExploreQuickCheck())
    private val _topChartRetries = MutableStateFlow(0)

    // Telemetry State
    private var sessionStartTime = System.currentTimeMillis()
    private var categoriesClickedCount = 0
    internal var vibesClickedCount = 0
        private set
    private var searchesPerformedCount = 0
    private var podcastsClickedCount = 0
    private var maxScrollDepth = 0
    private var hasTrackedExit = false

    // Active charts region (shown as a chip on the Trending header)
    private val _activeRegionCode = MutableStateFlow("us")
    val activeRegionCode: StateFlow<String> = _activeRegionCode.asStateFlow()

    // Refreshes For you only while the screen is visible, at a bounded rate (ExploreForYouRefreshPolicy).
    private val forYouRefresher =
        ExploreForYouRefresher(
            scope = viewModelScope,
            clockMs = android.os.SystemClock::elapsedRealtime,
            fetch = ::fetchForYouPicks,
            publish = ::publishForYouPicks,
            onLoadingChanged = { _isRecommendationsLoading.value = it },
            isFresh = { it.fresh },
        )

    init {
        // Preload subscriptions into _seenPodcasts cache to enable instant zero-latency filtering
        viewModelScope.launch {
            subscriptionRepository.subscribedPodcasts.collect { subscribed ->
                subscribed.forEach { podcast ->
                    _seenPodcasts[podcast.id] = podcast
                }
            }
        }

        // Observe Subscriptions for Badging
        viewModelScope.launch {
            val primaryState = combine(
                combine(
                    subscriptionRepository.subscribedPodcastIds,
                    _currentCategory,
                    _trendingPodcasts,
                    _combinedSearchResults,
                    _searchQuery,
                ) { subIds, category, trending, searchRes, query ->
                    ExplorePrimarySlice(subIds, category, trending, searchRes, query)
                },
                combine(_isLoading, _isLoadingMore, _hasMorePages, _failures) { loading, loadingMore, hasMore, failures ->
                    ExploreLoadingSlice(loading, loadingMore, hasMore, failures)
                },
            ) { primary, loading -> primary to loading }

            val secondaryState = combine(
                combine(
                    _currentVibe,
                    _suggestedVibes,
                    _selectedTab,
                    _recommendations,
                    _isRecommendationsLoading,
                ) { vibe, vibes, selectedTab, recommendations, isRecommendationsLoading ->
                    ExploreRecsSlice(
                        vibe,
                        vibes,
                        selectedTab,
                        recommendations,
                        isRecommendationsLoading,
                        isRecommendationsFallback = true,
                    )
                }.combine(_isRecommendationsFallback) { slice, isFallback ->
                    slice.copy(isRecommendationsFallback = isFallback)
                }.combine(_hasForYou) { slice, hasForYou ->
                    slice.copy(
                        hasForYou = hasForYou,
                        selectedTab = if (hasForYou) slice.selectedTab else ExploreDefaultTab.INDEX_TOP,
                    )
                }.combine(_currentTopic) { slice, topic ->
                    slice.copy(currentTopic = topic)
                },
                combine(
                    combine(
                        _searchTab,
                        _semanticSearchResults,
                        _semanticPodcastResults,
                    ) { searchTab, semanticSearchResults, semanticPodcastResults ->
                        Triple(searchTab, semanticSearchResults, semanticPodcastResults)
                    },
                    combine(
                        _isSemanticLoading,
                        _hasPerformedSemanticSearch,
                        _alsoFoundResults,
                    ) { isSemanticLoading, hasPerformedSemanticSearch, alsoFound ->
                        Triple(isSemanticLoading, hasPerformedSemanticSearch, alsoFound)
                    },
                ) { semantic, meta ->
                    ExploreSearchSlice(
                        searchTab = semantic.first,
                        semanticSearchResults = semantic.second,
                        semanticPodcastResults = semantic.third,
                        isSemanticLoading = meta.first,
                        hasPerformedSemanticSearch = meta.second,
                        alsoFoundResults = meta.third,
                    )
                },
            ) { recs, search -> recs to search }

            primaryState.combine(secondaryState) { (primary, loading), (recs, search) ->
                val isSearching = primary.query.isNotEmpty() || recs.currentVibe != null
                ExploreUiState.Success(
                    trending = primary.trending,
                    searchResults = primary.searchResults,
                    recommendations = recs.recommendations,
                    subscribedIds = primary.subscribedIds,
                    currentCategory = primary.category,
                    searchQuery = primary.query,
                    isSearching = isSearching,
                    isLoading = loading.isLoading,
                    currentVibe = recs.currentVibe,
                    currentVibeId = recs.currentTopic?.vibeId,
                    currentVibeIcon = recs.currentTopic?.iconName,
                    currentVibeTitleRes = recs.currentTopic?.titleRes,
                    suggestedVibes = recs.suggestedVibes,
                    isLoadingMore = loading.isLoadingMore,
                    hasMore = loading.hasMore,
                    selectedTab = recs.selectedTab,
                    hasForYou = recs.hasForYou,
                    isRecommendationsLoading = recs.isRecommendationsLoading,
                    isRecommendationsFallback = recs.isRecommendationsFallback,
                    searchTab = search.searchTab,
                    semanticSearchResults = search.semanticSearchResults,
                    semanticPodcastResults = search.semanticPodcastResults,
                    isSemanticLoading = search.isSemanticLoading,
                    hasPerformedSemanticSearch = search.hasPerformedSemanticSearch,
                    alsoFoundResults = search.alsoFoundResults,
                    showSearchFailed = loading.failures.showSearch,
                    topChartFailed = loading.failures.topChart,
                    nextTopChartPageFailed = loading.failures.nextTopChartPage,
                    topicFailed = loading.failures.topic,
                )
            }.combine(_quickCheck) { state, check ->
                state.copy(quickCheck = check)
            }.combine(userPrefs.hiddenShows.matchIdsStream) { state, hiddenIds ->
                // On screen, so a show hidden elsewhere leaves at once and chart pages keep their size.
                ExploreHiddenShowsLogic.withoutHiddenShows(state, hiddenIds)
            }.collect { state ->
                _uiState.value = state
            }
        }

        // Search Debounce Implementation
        startSearchObserver()

        // Initial Load
        loadAllVibes()

        viewModelScope.launch {
            // Try again on a failed chart bumps the retry count, which loads the same chart again.
            combine(_currentCategory, userPrefs.regionStream, _topChartRetries) { category, region, _ ->
                category to region
            }.collectLatest { (category, region) ->
                loadTrending(category, region)
            }
        }

        // Picked for you off removes the For you tab and its request; Explore keeps Top.
        viewModelScope.launch {
            userPrefs.discoverySectionsStream.map { it.pickedForYou }.distinctUntilChanged().collect { on ->
                _hasForYou.value = on
                if (!on) {
                    _selectedTab.value = ExploreDefaultTab.INDEX_TOP
                    _recommendations.value = emptyList()
                    _isRecommendationsLoading.value = false
                }
            }
        }

        // Hydrate For You from the shared Home/Explore BoxcastPrefs cache (same payload Home writes).
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                if (!userPrefs.discoverySectionsStream.first().pickedForYou) return@launch
                val prefs = BoxcastPrefs(getApplication())
                val cached = ExploreSharedRecommendationsLogic.decodeCachedRecommendationsJson(
                    prefs.getCachedRecommendationsJson(),
                )
                if (cached.isNotEmpty()) {
                    _recommendations.value = cached
                }
                _isRecommendationsFallback.value = prefs.isRecommendationsFallback()
            } catch (e: Exception) {
                android.util.Log.e("ExploreViewModel", "Failed to load shared recommendations cache", e)
            }
        }

        viewModelScope.launch {
            forYouRefresher.follow(
                region = userPrefs.regionStream,
                followedIds = subscriptionRepository.subscribedPodcastIds,
                languages = userPrefs.contentLanguagesStream,
                pickedForYou = userPrefs.discoverySectionsStream.map { it.pickedForYou },
            )
        }

        // Keep active region label in sync for the charts header chip.
        viewModelScope.launch {
            userPrefs.regionStream.collect { region ->
                _activeRegionCode.value = region
            }
        }
    }

    private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    /**
     * For you's mood chips: the curated moods at once, then, while Home's time-of-day section and
     * `home_server_rows` are on, the rows of Home's stored section first ([ExploreBrowseLogic.moodChips]).
     * The stored section is read without the network; the switch is read only once the section is on.
     */
    private fun loadAllVibes() {
        publishChips(ExploreBrowseLogic.moodChips(currentHour()))
        viewModelScope.launch {
            combine(
                userPrefs.regionStream,
                userPrefs.contentLanguagesStream,
                userPrefs.discoverySectionsStream.map { it.curatedRows }.distinctUntilChanged(),
            ) { region, languages, curatedRows -> Triple(region, languages, curatedRows) }
                .distinctUntilChanged()
                .collectLatest { (region, languages, curatedRows) ->
                    val section = if (curatedRows && podcastRepository.rolloutSwitches.homeServerRows()) storedHomeSection(region, languages) else null
                    publishChips(ExploreBrowseLogic.moodChips(currentHour(), section))
                }
        }
    }

    private suspend fun storedHomeSection(region: String, languages: List<String>): HomeSection? = try {
        podcastRepository.cachedHomeSection(HomeSectionKey.current(region, languages, NetworkModule.appVersion.orEmpty()))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("ExploreViewModel", "Couldn't read Home's stored section", e)
        null
    }

    /**
     * Shows [chips]. Their titles stay string resources until the screen draws them, so they follow
     * an app-language change even when this ViewModel outlives the activity.
     */
    private fun publishChips(chips: List<ExploreMoodChip>) {
        _suggestedVibes.value = chips
    }

    @OptIn(FlowPreview::class)
    private fun startSearchObserver() {
        // Show typeahead: short debounce (Meili is cheap)
        _searchQuery
            .debouncedShowSearchText()
            .onEach { query ->
                if (query.isNotBlank() && _searchTab.value == SearchTab.SHOWS) {
                    performSearch(query)
                }
            }
            .launchIn(viewModelScope)

        // Episode semantic: long debounce before CF Workers AI embed — avoid partial queries
        _searchQuery
            .debounce(1000L)
            .distinctUntilChanged()
            .onEach { query ->
                if (query.isNotBlank() && _searchTab.value == SearchTab.EPISODES) {
                    performSemanticSearch(query)
                }
            }
            .launchIn(viewModelScope)
    }

    fun onSearchTriggered(query: String) {
        if (query.isNotBlank()) {
            if (_searchTab.value == SearchTab.EPISODES) {
                performSemanticSearch(query)
            } else {
                performSearch(query)
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        if (query.isNotEmpty() && _currentVibe.value != null) {
            _currentVibe.value = null // Stop showing vibe results if they start typing
            _currentTopic.value = null
            _searchResults.value = emptyList()
        }
        _searchQuery.value = query

        // Eager, zero-latency local filtering as the user types (0ms delay)
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _localSubstringResults.value = emptyList()
            _semanticSearchResults.value = emptyList()
            _semanticPodcastResults.value = emptyList()
            _alsoFoundResults.value = emptyList()
            _hasPerformedSemanticSearch.value = false
            _isSemanticLoading.value = false
        } else {
            _localSubstringResults.value =
                ExploreBrowseLogic.filterPodcastsBySubstring(trimmed, _seenPodcasts.values)

            // Concept tab: show loader immediately while we wait out the high embed debounce
            if (_searchTab.value == SearchTab.EPISODES) {
                _isSemanticLoading.value = true
                _hasPerformedSemanticSearch.value = false
            }
        }
    }

    fun onCategorySelected(category: String) {
        if (_currentCategory.value == category) return
        categoriesClickedCount++
        _currentCategory.value = category
        clearVibe()
        // Clear Search when switching category to browse
        _searchQuery.value = ""
        _localSubstringResults.value = emptyList()
        _trendingPodcasts.value = emptyList() // Clear to force Skeleton
    }

    fun onVibeSelected(vibeId: String, vibeName: String) {
        vibesClickedCount++
        loadVibe(vibeId, vibeName)
    }

    /** The open collection, so Try again reads the same one. */
    private var currentVibeId: String? = null

    private fun loadVibe(vibeId: String, vibeName: String) {
        currentVibeId = vibeId
        _failures.update { it.copy(topic = false) }
        _quickCheck.update { it.answered(ExploreCheckedRead.COLLECTION, needsCheck = false) }
        _searchQuery.value = ""
        _localSubstringResults.value = emptyList()
        // The chip's English title for analytics; the heading resolves its translated one on screen.
        val chip = _suggestedVibes.value.firstOrNull { it.vibeId == vibeId }
        _currentVibe.value = chip?.titleFallback ?: vibeName
        _currentTopic.value = ExploreTopicMeta(vibeId, chip?.iconName, chip?.titleRes)
        _isLoading.value = true
        _searchResults.value = emptyList()
        _alsoFoundResults.value = emptyList()

        searchJob?.cancel()

        var myJob: Job? = null
        myJob = viewModelScope.launch {
            try {
                // Uses same curated endpoint as HomeScreen!
                val region = userPrefs.regionStream.first()
                val languages = userPrefs.contentLanguagesStream.first()
                val read = podcastRepository.readCuratedPodcasts(
                    vibeId = vibeId,
                    country = region,
                    languages = languages,
                )
                val results = read.podcasts
                if (searchJob == myJob) {
                    _searchResults.value = results.orEmpty()
                    results?.forEach { _seenPodcasts[it.id] = it }
                    if (results == null) _failures.update { it.copy(topic = true) }
                    _quickCheck.update { it.answered(ExploreCheckedRead.COLLECTION, read.needsCheck) }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (searchJob == myJob) {
                    _searchResults.value = emptyList()
                    _failures.update { it.copy(topic = true) }
                }
            } finally {
                if (searchJob == myJob) {
                    _isLoading.value = false
                }
            }
        }
        searchJob = myJob
    }

    fun clearVibe() {
        _currentVibe.value = null
        _currentTopic.value = null
        currentVibeId = null
        _failures.update { it.copy(topic = false) }
        if (_searchQuery.value.isEmpty()) {
            _searchResults.value = emptyList()
            _alsoFoundResults.value = emptyList()
            _localSubstringResults.value = emptyList()
        }
    }

    private suspend fun loadTrending(category: String, region: String) {
        topChart = ExploreTopChartPaging()
        _hasMorePages.value = true
        _failures.update { it.copy(topChart = false, nextTopChartPage = false) }
        _isLoading.value = true
        try {
            // Map "All" to null for API, and lowercase others for consistency
            val apiCategory = if (category == "All") null else category.lowercase()

            // This hits the Turso DB (via Proxy); null when the chart couldn't be read.
            val podcasts = podcastRepository.getTrendingPodcastsOrNull(
                country = region,
                limit = PAGE_SIZE,
                category = apiCategory,
                offset = 0
            )
            _trendingPodcasts.value = podcasts.orEmpty()
            podcasts?.forEach { _seenPodcasts[it.id] = it }
            topChart = topChart.afterPage(podcasts?.size, PAGE_SIZE)
            _hasMorePages.value = topChart.hasMore
            _failures.update { it.copy(topChart = podcasts == null) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _trendingPodcasts.value = emptyList()
            _failures.update { it.copy(topChart = true) }
        } finally {
            _isLoading.value = false
        }
    }

    /** Scrolling near the end; a failed chart or page waits for Try again, so a lost connection can't loop requests. */
    fun loadMoreTrending() {
        if (!_failures.value.scrollMayLoadNextPage) return
        loadNextTopChartPage()
    }

    /** Try again after a failed show search, Top chart, chart page or collection. */
    fun retry(target: ExploreRetry) {
        when (target) {
            ExploreRetry.SHOW_SEARCH -> _searchQuery.value.takeIf { it.isNotBlank() }?.let(::performSearch)
            ExploreRetry.TOP_CHART -> _topChartRetries.update { it + 1 }
            ExploreRetry.TOPIC -> {
                val id = currentVibeId
                val name = _currentVibe.value
                if (id != null && name != null) loadVibe(id, name)
            }
            ExploreRetry.NEXT_TOP_CHART_PAGE -> loadNextTopChartPage()
            ExploreRetry.QUICK_CHECK -> runQuickCheck()
        }
    }

    /** The quick check the listener started; once it passes, every read it held back is read again. */
    private fun runQuickCheck() {
        if (_quickCheck.value.checking) return
        _quickCheck.update { it.started() }
        viewModelScope.launch {
            val passed =
                try {
                    quickCheck()
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: Exception) {
                    false
                }
            // Reads refused while the check ran are read again too.
            val heldBack = _quickCheck.value.needed
            _quickCheck.update { it.finished(passed) }
            if (!passed) return@launch
            if (ExploreCheckedRead.TOPIC_SEARCH in heldBack) _searchQuery.value.trim().takeIf { it.isNotEmpty() }?.let(::performSemanticSearch)
            if (ExploreCheckedRead.COLLECTION in heldBack) retry(ExploreRetry.TOPIC)
            if (ExploreCheckedRead.FOR_YOU in heldBack) forYouRefresher.askAgain()
        }
    }

    private fun loadNextTopChartPage() {
        if (_isLoadingMore.value || !_hasMorePages.value || _searchQuery.value.isNotEmpty() || _currentVibe.value != null) return
        _failures.update { it.copy(nextTopChartPage = false) }
        _isLoadingMore.value = true
        viewModelScope.launch {
            try {
                val apiCategory = if (_currentCategory.value == "All") null else _currentCategory.value.lowercase()
                val region = userPrefs.regionStream.first()
                val morePodcasts = podcastRepository.getTrendingPodcastsOrNull(
                    country = region,
                    limit = PAGE_SIZE,
                    category = apiCategory,
                    offset = topChart.offset
                )
                // A failed page keeps the offset and the chart open, so Try again asks for it again.
                topChart = topChart.afterPage(morePodcasts?.size, PAGE_SIZE)
                _hasMorePages.value = topChart.hasMore
                if (morePodcasts == null) {
                    _failures.update { it.copy(nextTopChartPage = true) }
                    return@launch
                }
                val previous = _trendingPodcasts.value
                val merged = ExploreBrowseLogic.mergeUniqueById(previous, morePodcasts) { it.id }
                val newPodcasts = merged.drop(previous.size)
                _trendingPodcasts.value = merged
                newPodcasts.forEach { _seenPodcasts[it.id] = it }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("ExploreViewModel", "Load more error", e)
                _failures.update { it.copy(nextTopChartPage = true) }
            } finally {
                _isLoadingMore.value = false
            }
        }
    }

    private fun performSearch(query: String) {
        if (_currentVibe.value != null) return // Safety check

        searchesPerformedCount++
        searchJob?.cancel()

        if (_searchTab.value == SearchTab.EPISODES) {
            performSemanticSearch(query)
        } else {
            _semanticSearchResults.value = emptyList()
        }

        var myJob: Job? = null
        myJob = viewModelScope.launch {
            _isLoading.value = true
            _searchResults.value = emptyList()
            _alsoFoundResults.value = emptyList()
            _failures.update { it.showSearchStarted() }
            try {
                val grouped = podcastRepository.searchPodcastsGrouped(query)
                if (searchJob == myJob) showSearchAnswer(query, grouped)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                if (searchJob == myJob) {
                    _searchResults.value = emptyList()
                    _alsoFoundResults.value = emptyList()
                    _failures.update { it.showSearchAnswered(failed = true) }
                }
            } finally {
                if (searchJob == myJob) {
                    _isLoading.value = false
                }
            }
        }
        searchJob = myJob
    }

    /** Shows a show search's answer, ranked; a failed search says so and isn't counted as one with no results. */
    private suspend fun showSearchAnswer(query: String, grouped: cx.aswin.boxlore.core.catalog.logic.GroupedShowSearchResult) {
        val history = playbackRepository.getRecentHistory().first()
        val rankedCatalog = rankPodcastsOrOriginal(grouped.catalog, history)
        val rankedAlso = rankPodcastsOrOriginal(grouped.alsoFound, history)
        _searchResults.value = rankedCatalog
        _alsoFoundResults.value = rankedAlso
        grouped.all.forEach { _seenPodcasts[it.id] = it }
        _failures.update { it.showSearchAnswered(grouped.failed) }
        if (!grouped.failed) {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackExploreSearchPerformed(query, rankedCatalog.size + rankedAlso.size)
        }
    }

    private var semanticSearchJob: Job? = null

    private fun performSemanticSearch(query: String) {
        semanticSearchJob?.cancel()
        var myJob: Job? = null
        myJob = viewModelScope.launch {
            _isSemanticLoading.value = true
            _semanticSearchResults.value = emptyList()
            _semanticPodcastResults.value = emptyList()
            _hasPerformedSemanticSearch.value = false
            try {
                val region = userPrefs.regionStream.first()
                val grouped = podcastRepository.searchSemanticGrouped(query, region)
                if (semanticSearchJob == myJob) {
                    val history = playbackRepository.getRecentHistory().first()
                    val rankedEps = rankEpisodesOrOriginal(grouped.episodes, history)
                    val rankedPods = rankPodcastsOrOriginal(grouped.podcasts, history)
                    _semanticSearchResults.value = rankedEps
                    _semanticPodcastResults.value = rankedPods
                    rankedPods.forEach { _seenPodcasts[it.id] = it }
                    _hasPerformedSemanticSearch.value = true
                    // Refused until the quick check passes: a notice, not "nothing matched", and not counted as a search.
                    _quickCheck.update { it.answered(ExploreCheckedRead.TOPIC_SEARCH, grouped.needsCheck) }
                    if (!grouped.needsCheck) {
                        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackExploreSearchPerformed(
                            query,
                            rankedEps.size + rankedPods.size,
                            searchMode = "concept_semantic",
                        )
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                if (semanticSearchJob == myJob) {
                    _semanticSearchResults.value = emptyList()
                    _semanticPodcastResults.value = emptyList()
                    _hasPerformedSemanticSearch.value = true
                    _quickCheck.update { it.answered(ExploreCheckedRead.TOPIC_SEARCH, needsCheck = false) }
                }
            } finally {
                if (semanticSearchJob == myJob) {
                    _isSemanticLoading.value = false
                }
            }
        }
        semanticSearchJob = myJob
    }

    private suspend fun rankPodcastsOrOriginal(
        results: List<Podcast>,
        history: List<cx.aswin.boxlore.core.database.ListeningHistoryEntity>? = null,
    ): List<Podcast> = try {
        rankPodcastSearchTies(results, history)
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (_: Exception) {
        results
    }

    private suspend fun rankEpisodesOrOriginal(
        results: List<Episode>,
        history: List<cx.aswin.boxlore.core.database.ListeningHistoryEntity>? = null,
    ): List<Episode> = try {
        rankEpisodeSearchTies(results, history)
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (_: Exception) {
        results
    }

    private suspend fun rankPodcastSearchTies(
        results: List<Podcast>,
        historyOverride: List<cx.aswin.boxlore.core.database.ListeningHistoryEntity>? = null,
    ): List<Podcast> {
        val history = historyOverride ?: playbackRepository.getRecentHistory().first()
        return results.chunked(searchTieWindow).flatMap { window ->
            adaptiveScorer.rankPodcasts(
                inputs = window.map { podcast ->
                    PodcastRankingInput(
                        podcast = podcast,
                        priorScore = 1.0,
                        source = CandidateSource.SERVER_RECOMMENDATION,
                        isNovel = podcast.subscribedAt <= 0L,
                    )
                },
                history = history,
                objective = RankingObjective.DISCOVERY,
                surface = RankingSurface.EXPLORE,
            )
        }
    }

    private suspend fun rankEpisodeSearchTies(
        results: List<Episode>,
        historyOverride: List<cx.aswin.boxlore.core.database.ListeningHistoryEntity>? = null,
    ): List<Episode> {
        val history = historyOverride ?: playbackRepository.getRecentHistory().first()
        return results.chunked(searchTieWindow).flatMap { window ->
            val scores = adaptiveScorer.scoreEpisodes(
                inputs = window.map { episode ->
                    EpisodeRankingInput(
                        episode = episode,
                        podcast = episode.toSearchPodcast(),
                        priorScore = 1.0,
                        source = CandidateSource.SERVER_RECOMMENDATION,
                        isNovel = true,
                    )
                },
                history = history,
                objective = RankingObjective.DISCOVERY,
                surface = RankingSurface.EXPLORE,
            )
            window.sortedByDescending { scores[it.id] ?: 0.0 }
        }
    }

    private fun Episode.toSearchPodcast(): Podcast = ExploreBrowseLogic.episodeToSearchPodcast(this)

    fun setSearchTab(tab: SearchTab) {
        if (_searchTab.value == tab) return
        _searchTab.value = tab
        val query = _searchQuery.value.trim()
        when {
            tab == SearchTab.EPISODES && query.isNotEmpty() -> {
                if (_semanticSearchResults.value.isEmpty() && _semanticPodcastResults.value.isEmpty()) {
                    performSemanticSearch(query)
                } else {
                    // Already have results for this query — don't leave the loader stuck on.
                    _isSemanticLoading.value = false
                }
            }
            tab == SearchTab.SHOWS && query.isNotEmpty() -> performSearch(query)
        }
    }

    fun trackPodcastClicked(index: Int) {
        podcastsClickedCount++
        if (index > maxScrollDepth) {
            maxScrollDepth = index
        }
    }

    fun onScreenResume() {
        if (hasTrackedExit) {
            // User came back from background or backstack. Restart the session timer.
            // Note: We don't reset the click counts, so it truly acts as one contiguous session.
            sessionStartTime = System.currentTimeMillis()
            hasTrackedExit = false
        }
    }

    fun trackScreenExit() {
        if (hasTrackedExit) return
        hasTrackedExit = true
        val timeSpent = (System.currentTimeMillis() - sessionStartTime) / 1000f
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackExploreScreenSession(
            timeSpentSeconds = timeSpent,
            categoriesClickedCount = categoriesClickedCount,
            vibesClickedCount = vibesClickedCount,
            searchesPerformedCount = searchesPerformedCount,
            podcastsClickedCount = podcastsClickedCount,
            maxScrollDepth = maxScrollDepth,
            finalCategoryState = _currentCategory.value,
            finalVibeState = _currentVibe.value,
            finalSearchQuery = _searchQuery.value.takeIf { it.isNotBlank() }
        )
    }

    fun onTabSelected(tabIndex: Int) {
        if (tabIndex == ExploreDefaultTab.INDEX_FOR_YOU && !_hasForYou.value) return
        _selectedTab.value = tabIndex
    }

    /** Whether the Explore screen is visible (started); For you refreshes only while it is. */
    fun onScreenVisibilityChanged(visible: Boolean) {
        forYouRefresher.onVisibilityChanged(visible)
        // A Top chart that failed loads again when the listener comes back to Explore, once per visit.
        if (visible && _failures.value.topChart && !_isLoading.value) _topChartRetries.update { it + 1 }
    }

    /** Asks for For you picks for [key]; null when the request failed with no last good picks. */
    private suspend fun fetchForYouPicks(key: ExploreForYouRefreshKey): ForYouPicks? {
        val prefs = BoxcastPrefs(getApplication())
        return try {
            // Prefer shared cache if we already have rows (Home often populated it).
            if (_recommendations.value.isEmpty()) {
                val cached = ExploreSharedRecommendationsLogic.decodeCachedRecommendationsJson(
                    prefs.getCachedRecommendationsJson(),
                )
                if (cached.isNotEmpty()) {
                    _recommendations.value = cached
                    _isRecommendationsFallback.value = prefs.isRecommendationsFallback()
                }
            }

            val interests = prefs.getUserGenres().toList()
            val history = playbackRepository.getHistoryForRecommendations(15)

            val subscribedIds = key.followedIds.toList()
            val subscribedGenres = subscriptionRepository.subscribedPodcasts.first()
                .mapNotNull { it.genre }
                .distinct()

            val region = key.region
            val languages = key.languages

            android.util.Log.d(
                "ExploreViewModel",
                "Refreshing shared bootstrap recommendations; history=${history.size}, interests=$interests, region=$region, langs=$languages, subscribed=${subscribedIds.size}",
            )
            // Same catalog path as Home For You — includes popular-in-region when taste seeds are empty.
            val bootstrapData = podcastRepository.getHomeRecommendations(
                country = region,
                history = history,
                interests = interests,
                subscribedPodcastIds = subscribedIds,
                subscribedGenres = subscribedGenres,
                languages = languages,
            )
            _quickCheck.update { it.answered(ExploreCheckedRead.FOR_YOU, bootstrapData.needsCheck) }
            // A failure with no last good picks keeps the picks For you shows.
            val distinctRecs = ExploreSharedRecommendationsLogic.freshRecommendations(bootstrapData) ?: return null
            android.util.Log.d(
                "ExploreViewModel",
                "Shared recommendations size=${distinctRecs.size}, fallback=${bootstrapData.isFallback}",
            )
            ForYouPicks(distinctRecs, bootstrapData.isFallback, fresh = !bootstrapData.fromLastGood)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("ExploreViewModel", "Failed to fetch shared recommendations", e)
            null
        }
    }

    /** Shows [picks] and writes them back to the shared cache; the refresher checks the refresh is still current first. */
    private fun publishForYouPicks(picks: ForYouPicks) {
        // Picked for you may have been switched off while this request ran.
        if (!_hasForYou.value) return
        _recommendations.value = picks.episodes
        _isRecommendationsFallback.value = picks.isFallback
        try {
            BoxcastPrefs(getApplication()).saveRecommendationsCache(
                ExploreSharedRecommendationsLogic.encodeRecommendationsJson(picks.episodes),
                picks.isFallback,
            )
        } catch (ce: Exception) {
            android.util.Log.e("ExploreViewModel", "Failed to write shared recommendations cache", ce)
        }
    }

    override fun onCleared() {
        super.onCleared()
        trackScreenExit()
    }
}
