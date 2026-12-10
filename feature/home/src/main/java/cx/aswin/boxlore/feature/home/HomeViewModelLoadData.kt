package cx.aswin.boxlore.feature.home

import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.database.toScorable
import cx.aswin.boxlore.core.database.withInProgress
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.withoutHiddenShowEpisodes
import cx.aswin.boxlore.core.model.withoutHiddenShows
import cx.aswin.boxlore.core.playback.MixtapeEngine
import cx.aswin.boxlore.core.playback.completedEpisodeIds
import cx.aswin.boxlore.core.playback.dismissedEpisodeIds
import cx.aswin.boxlore.core.playback.episodeAliasGroups
import cx.aswin.boxlore.core.playback.inProgressHistory
import cx.aswin.boxlore.core.playback.resumeSessions
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.feature.home.logic.HomeHiddenShowsLogic
import cx.aswin.boxlore.feature.home.logic.HomeUiAssemblyLogic
import cx.aswin.boxlore.feature.home.logic.discoverPodcastsExcluding
import cx.aswin.boxlore.feature.home.logic.withCurrentCategoryDiscovery
import cx.aswin.boxlore.feature.home.logic.withSelectedShowFrom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Recent history plus every started episode, for status only: the place in a show listened to in
 * order and which episodes are in progress, however old. Never ranked.
 */
internal val HomeViewModel.homeStatusHistory: Flow<List<HomeListeningHistoryItem>>
    get() = combine(playbackRepository.getRecentHistory(), playbackRepository.inProgressHistory) { recent, inProgress ->
        recent.withInProgress(inProgress).map { it.toHomeListeningHistoryItem() }
    }

// from private fun loadData
@OptIn(FlowPreview::class)
internal fun HomeViewModel.loadData() {
    // Curated rows and Picked for you load on their own so their switches never refetch the rest.
    loadEditorialRows()
    loadRecommendations()
    viewModelScope.launch(Dispatchers.Default) {
        homeCacheRestoreGate.awaitRestore()
        // --- BASE DATA FLOW (Restarts when Region or dismissal changes) ---
        combine(
            userPrefs.regionStream,
            clockContextFlow.map { clock -> clock.daypart }.distinctUntilChanged(),
        ) { region, daypart ->
            region to daypart
        }.distinctUntilChanged()
            .collectLatest { (region, daypart) ->
                val regionChanged = cachedRegion != region
                if (regionChanged) {
                    cachedRegion = region
                    cachedForYouTrending = emptyList()
                    cachedHeroItems = emptyList()
                    cachedLatestEpisodes = emptyList()

                    _uiState.update {
                        it.copy(
                            discoverPodcasts = emptyList(),
                            isFilterLoading = true,
                        )
                    }
                }
                activeRegion = region

                val trendingState = MutableStateFlow(cachedForYouTrending)

                // 1. Fast Bootstrap Call (Briefing & Trending); Picked for you waits for it.
                launch {
                    _isTrendingLoaded.value = false
                    try {
                        val bootstrapData =
                            podcastRepository.getHomeBootstrapDataFast(
                                country = region,
                            )

                        // Brief editions load independently of the discovery country. A failed
                        // request with nothing to fall back on keeps the trending Home shows.
                        if (!bootstrapData.failed) trendingState.value = bootstrapData.trending
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("BoxCastTiming", "VM: Fast Bootstrap API load failed", e)
                    } finally {
                        _isTrendingLoaded.value = true
                    }
                }

                val rankingCache = HomeDiscoveryRankingCache()
                val coreSlice =
                    combine(
                        trendingState, // Hot StateFlow — never completes
                        playbackRepository.resumeSessions,
                        subscriptionRepository.subscribedPodcasts,
                        // History keeps an episode stored under several IDs under its owner's ID.
                        // Ranking reads recent history alone; status also sees every started episode.
                        combine(playbackRepository.getRecentHistory(), playbackRepository.inProgressHistory, playbackRepository.episodeAliasGroups, ::Triple),
                        _resolvedSerialEpisodes,
                    ) { trending, resume, subs, (history, inProgress, episodeAliases), resolvedSerial ->
                        HomeCoreSlice(
                            trending = trending,
                            resume = resume,
                            subs = subs,
                            history = history.withInProgress(inProgress).map { it.toHomeListeningHistoryItem() },
                            resolvedSerial = resolvedSerial,
                            scoringHistory = history,
                            inProgressHistory = inProgress,
                            episodeAliases = episodeAliases,
                        )
                    }
                val recsSlice =
                    combine(
                        combine(
                            _recommendations,
                            combine(playbackRepository.completedEpisodeIds, playbackRepository.dismissedEpisodeIds, ::Pair),
                            _isTrendingLoaded,
                            _isRecommendationsLoaded,
                            userPrefs.hasDismissedHomeImportBannerStream,
                        ) { recommendations, (completedEpisodeIds, dismissedEpisodeIds), isTrendingLoaded, isRecommendationsLoaded, hasDismissedImportBanner ->
                            HomeRecsSlice(
                                recommendations,
                                completedEpisodeIds,
                                isTrendingLoaded,
                                isRecommendationsLoaded,
                                hasDismissedImportBanner,
                                dismissedEpisodeIds = dismissedEpisodeIds,
                            )
                        },
                        userPrefs.restartForgottenEpisodesStream,
                    ) { slice, staleRestartEnabled ->
                        slice.copy(staleRestartEnabled = staleRestartEnabled)
                    }
                val briefingSlice =
                    combine(
                        _briefingState,
                        _briefingDismissedDate,
                        _briefingChaptersState,
                        _briefingDismissedForever,
                    ) { briefing, dismissedDate, briefingChapters, dismissedForever ->
                        HomeBriefingSlice(briefing, dismissedDate, briefingChapters, dismissedForever)
                    }
                val becauseYouLikeSlice =
                    combine(
                        _seemsToLikePodcast,
                        _becauseYouLikeRecommendations,
                        _becauseYouLikePodcasts,
                        _isBecauseYouLikeLoading,
                        _isRecommendationsFallback,
                    ) {
                            seemsToLikePodcast,
                            becauseYouLikeRecommendations,
                            becauseYouLikePodcasts,
                            isBecauseYouLikeLoading,
                            isRecommendationsFallback,
                        ->
                        HomeBecauseYouLikeSlice(
                            seemsToLikePodcast,
                            becauseYouLikeRecommendations,
                            becauseYouLikePodcasts,
                            isBecauseYouLikeLoading,
                            isRecommendationsFallback,
                        )
                    }
                combine(
                    combine(coreSlice, recsSlice, briefingSlice, becauseYouLikeSlice) { core, recs, briefing, becauseYouLike ->
                        HomeDataWrapper(
                            trending = core.trending,
                            resume = core.resume,
                            subs = core.subs,
                            history = core.history,
                            scoringHistory = core.scoringHistory,
                            inProgressHistory = core.inProgressHistory,
                            episodeAliases = core.episodeAliases,
                            resolvedSerial = core.resolvedSerial,
                            recommendations = recs.recommendations,
                            completedEpisodeIds = recs.completedEpisodeIds,
                            dismissedEpisodeIds = recs.dismissedEpisodeIds,
                            isTrendingLoaded = recs.isTrendingLoaded,
                            isRecommendationsLoaded = recs.isRecommendationsLoaded,
                            hasDismissedImportBanner = recs.hasDismissedImportBanner,
                            staleRestartEnabled = recs.staleRestartEnabled,
                            briefing = briefing.briefing,
                            briefingChapters = briefing.briefingChapters,
                            briefingDismissedDate = briefing.briefingDismissedDate,
                            briefingDismissedForever = briefing.briefingDismissedForever,
                            seemsToLikePodcast = becauseYouLike.seemsToLikePodcast,
                            becauseYouLikeRecommendations = becauseYouLike.becauseYouLikeRecommendations,
                            becauseYouLikePodcasts = becauseYouLike.becauseYouLikePodcasts,
                            isBecauseYouLikeLoading = becauseYouLike.isBecauseYouLikeLoading,
                            isRecommendationsFallback = becauseYouLike.isRecommendationsFallback,
                        )
                    },
                    _editorialSection,
                    combine(userPrefs.homePinnedPodcastIdsStream, userPrefs.hiddenShows.matchIdsStream, ::Pair),
                    showsOrderRefreshGeneration,
                ) { wrapper, section, (pinnedIds, hiddenIds), refreshGeneration ->
                    // One value, so the section's header, rows and analytics always change together.
                    wrapper.copy(
                        editorialRows = section.rows,
                        isEditorialRowsLoading = section.loading,
                        sectionHeader = section.header,
                        sectionAnalytics = section.analytics,
                        pinnedPodcastIds = pinnedIds,
                        hiddenShowIds = hiddenIds,
                        showsOrderRefreshGeneration = refreshGeneration,
                    )
                }.debounce(100L).collect { wrapper ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val rankingNowMs = System.currentTimeMillis()
                        val allHistory = wrapper.history
                        val scoringHistory = wrapper.scoringHistory
                        val staleRestartEnabled = wrapper.staleRestartEnabled
                        val subscribedIds = wrapper.subs.map(Podcast::id).toSet()
                        val rankingPlan = yourShowsRanker.plan(
                            subIds = subscribedIds,
                            history = allHistory,
                            staleRestartEnabled = staleRestartEnabled,
                            requestedGeneration = wrapper.showsOrderRefreshGeneration,
                        )
                        val ranked = rankingCache.get(
                            HomeDiscoveryRankingInput(
                                trending = wrapper.trending,
                                recommendations = wrapper.recommendations,
                                rankingPass = rankingPlan.discoveryPass,
                            ),
                        ) { input -> rankDiscovery(input, scoringHistory, subscribedIds) }
                        // Hidden shows leave after ranking, so hiding one never ranks again.
                        val hiddenIds = wrapper.hiddenShowIds
                        val trendingList = ranked.trending.withoutHiddenShows(hiddenIds)
                        val rankedRecommendations = ranked.recommendations.withoutHiddenShowEpisodes(hiddenIds)
                        val editorialRows = HomeHiddenShowsLogic.editorialRows(wrapper.editorialRows, hiddenIds)
                        val resumeList = wrapper.resume
                        val subs = wrapper.subs
                        val resolvedSerial = wrapper.resolvedSerial
                        val completedEpisodeIds = wrapper.completedEpisodeIds
                        val dismissedEpisodeIds = wrapper.dismissedEpisodeIds

                        // Prompts count only episodes finished here, so a restore or import can't trigger them.
                        val completedCount = allHistory.countFinishedSince(installedAtMs)

                        // Prompts appear only at a finish moment: the player here played an episode to the end
                        // recently, in this run or before a restart.
                        val lastFinishedAtMs = engagementCoordinator.lastFinishedAtMs(cx.aswin.boxlore.core.playback.PlaybackFinishes.lastAtMs)
                        if (!isPromptSheetOpen) {
                            val isPlayingNow = playerState.value.isPlaying
                            if (engagementCoordinator.shouldShowNpsSurvey(isPlayingNow, installedAtMs, completedCount, lastFinishedAtMs)) {
                                // Recorded once the sheet is on screen (NpsSurveyController.onDisplayed).
                                engagementCoordinator.reserveSessionForPrompt()
                                npsSurvey.open(
                                    manual = false,
                                    copy = npsSurveyCopy(),
                                    expiresAtMs = lastFinishedAtMs?.plus(cx.aswin.boxlore.core.prefs.NpsSurveySchedule.FINISH_MOMENT_WINDOW_MS),
                                )
                            } else if (engagementCoordinator.canShowProactivePrompt(isPlayingNow)) {
                                userPrefs.syncReviewMilestonePending(completedCount)
                                val shouldPrompt =
                                    engagementCoordinator.isFinishMoment(lastFinishedAtMs) &&
                                        userPrefs.shouldShowReviewPrompt(isPlayingNow, installedAtMs)
                                if (shouldPrompt) {
                                    engagementCoordinator.reserveSessionForPrompt()
                                    reviewPromptRecorder.decided(
                                        ReviewPromptRecord(
                                            promptType = "milestone_review",
                                            source = "episode_milestone",
                                            completedEpisodes = completedCount,
                                            npsScore = userPrefs.npsLastScore(),
                                        ),
                                    )
                                    _showReviewPrompt.value = true
                                }
                            }
                        }

                        val podScoresMap =
                            if (rankingPlan.needsScores) {
                                adaptiveScorer.scorePodcasts(
                                    podcasts = wrapper.subs.map { it.toScorable() },
                                    history = scoringHistory,
                                    objective = RankingObjective.YOUR_SHOWS,
                                    surface = RankingSurface.HOME,
                                    nowMs = rankingNowMs,
                                )
                            } else {
                                emptyMap()
                            }

                        val assembled =
                            HomeUiAssemblyLogic.assemble(
                                trendingList = trendingList,
                                rankedRecommendations = rankedRecommendations,
                                resumeList = resumeList,
                                subs = subs,
                                allHistory = allHistory,
                                episodeAliases = wrapper.episodeAliases,
                                installedAtMs = installedAtMs,
                                resolvedSerial = resolvedSerial,
                                completedEpisodeIds = completedEpisodeIds,
                                dismissedEpisodeIds = dismissedEpisodeIds,
                                region = region,
                                editorialRows = editorialRows,
                                previousStableOrder = rankingPlan.previousOrder,
                                podcastScores = podScoresMap,
                                previousMixtape = HomeHiddenShowsLogic.mixtape(rankingPlan.previousMixtape, hiddenIds),
                                buildMixtape = { scores, recommendations ->
                                    MixtapeEngine.build(
                                        subscriptions = subs,
                                        history = scoringHistory,
                                        completedIds = completedEpisodeIds,
                                        inProgress = wrapper.inProgressHistory,
                                        resolvedSerialEpisodes = _resolvedSerialEpisodes.value,
                                        recommendations = recommendations,
                                        podcastScores = scores,
                                        adaptiveRanking =
                                        MixtapeEngine.AdaptiveRanking(
                                            scorer = adaptiveScorer,
                                            surface = RankingSurface.HOME,
                                        ),
                                        staleRestartEnabled = staleRestartEnabled,
                                        dismissedIds = dismissedEpisodeIds,
                                    )
                                },
                                isTrendingLoaded = wrapper.isTrendingLoaded,
                                hasDismissedImportBanner = wrapper.hasDismissedImportBanner,
                                rawBriefing = wrapper.briefing,
                                rawBriefingChapters = wrapper.briefingChapters,
                                briefingDismissedDate = wrapper.briefingDismissedDate,
                                briefingDismissedForever = wrapper.briefingDismissedForever,
                                staleRestartEnabled = staleRestartEnabled,
                                nowMs = rankingNowMs,
                                pinnedPodcastIds = wrapper.pinnedPodcastIds,
                                refreshShowsOrderFromScores = rankingPlan.refreshOrder,
                            )

                        yourShowsRanker.commit(rankingPlan, assembled.stablePodcastOrder, assembled.mixtapeCache, rankingNowMs)
                        // Unfinished episodes are read again with each ranking pass, never per playback tick.
                        unfinishedTidyUp.onRankingPass(rankingPlan.discoveryPass)
                        assembled.mixtapeCache?.let { currentUnplayedEpisodes = it.episodes }

                        if (assembled.shouldUpdateForYouCache) {
                            cachedRegion = region
                            cachedForYouTrending = trendingList
                            cachedHeroItems = assembled.heroItems
                            cachedLatestEpisodes = assembled.latestEpisodes
                        }

                        val nextState =
                            HomeUiState(
                                heroItems = assembled.heroItems,
                                latestEpisodes = assembled.latestEpisodes,
                                unplayedEpisodeCount = assembled.unplayedEpisodeCount,
                                completedEpisodeCount = assembled.completedEpisodeCount,
                                subscribedPodcasts = assembled.subscribedPodcasts,
                                selectedCategory = _selectedCategory.value,
                                discoveryGreeting =
                                discoveryGreetingFor(
                                    daypart = daypart,
                                    date = clockContextFlow.value.date,
                                ),
                                discoverPodcasts = assembled.discoverPodcasts,
                                recommendations = assembled.recommendations,
                                isLoading = assembled.isLoading,
                                isFilterLoading = assembled.isFilterLoading,
                                isError = false,
                                episodePlaybackState = assembled.episodePlaybackState,
                                softExpireProgressEpisodeIds = assembled.softExpireProgressEpisodeIds,
                                showImportBanner = assembled.showImportBanner,
                                briefing = assembled.briefing,
                                briefingChapters = assembled.briefingChapters,
                                isRecommendationsLoading = !wrapper.isRecommendationsLoaded,
                                seemsToLikePodcast = wrapper.seemsToLikePodcast,
                                becauseYouLikeRecommendations = wrapper.becauseYouLikeRecommendations,
                                becauseYouLikePodcasts = wrapper.becauseYouLikePodcasts,
                                isBecauseYouLikeLoading = wrapper.isBecauseYouLikeLoading,
                                isRecommendationsFallback = wrapper.isRecommendationsFallback,
                                editorialRows = editorialRows,
                                isEditorialRowsLoading = wrapper.isEditorialRowsLoading,
                                pinnedPodcastIds = wrapper.pinnedPodcastIds.toSet(),
                                sectionHeader = wrapper.sectionHeader,
                                sectionAnalytics = wrapper.sectionAnalytics,
                            )
                        _uiState.update { previous ->
                            HomeHiddenShowsLogic.discovery(nextState.withCurrentCategoryDiscovery(previous).withSelectedShowFrom(previous), hiddenIds)
                        }
                    }
                }
            }
    }

    // --- CATEGORY OBSERVER (Considers Region) ---
    viewModelScope.launch {
        combine(_selectedCategory, userPrefs.regionStream) { category, region ->
            category to region
        }.collectLatest { (category, region) ->
            if (category == null) {
                // "For You" - use cached data instantly if it matches current region
                if (cachedRegion == region && cachedHeroItems.isNotEmpty()) {
                    val discover =
                        discoverPodcastsExcluding(
                            trending = cachedForYouTrending,
                            heroItems = cachedHeroItems,
                            editorialRows = _editorialSection.value.rows,
                        ).orEmpty()

                    _uiState.update {
                        it.copy(
                            selectedCategory = null,
                            discoverPodcasts = discover,
                            isFilterLoading = false,
                        )
                    }
                } else {
                    // Region has changed or cache is empty / stale, so clear discover list and wait for load
                    _uiState.update {
                        it.copy(
                            selectedCategory = null,
                            discoverPodcasts = emptyList(),
                            isFilterLoading = true,
                        )
                    }
                }
            } else {
                // Category selected
                _uiState.update {
                    it.copy(
                        isFilterLoading = true,
                        selectedCategory = category,
                        discoverPodcasts = emptyList(),
                    )
                }

                try {
                    android.util.Log.d("HomeViewModel", "Category: Fetching '$category' for region '$region'...")
                    var finalList: List<Podcast> = emptyList()
                    podcastRepository
                        .getTrendingPodcastsStream(region, 50, category.lowercase())
                        .collect { items ->
                            finalList = items
                            _uiState.update {
                                it.copy(
                                    discoverPodcasts = items,
                                    isFilterLoading = items.size < 10,
                                )
                            }
                        }
                    _uiState.update {
                        it.copy(
                            discoverPodcasts = finalList,
                            isFilterLoading = false,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("HomeViewModel", "Category stream error", e)
                    _uiState.update { it.copy(isFilterLoading = false) }
                }
            }
        }
    }
}
