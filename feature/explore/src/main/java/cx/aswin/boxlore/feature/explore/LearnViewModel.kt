package cx.aswin.boxlore.feature.explore

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.model.text.UiText
import cx.aswin.boxlore.core.ranking.CandidateFeatureBuilder
import cx.aswin.boxlore.core.ranking.CandidateSignals
import cx.aswin.boxlore.core.ranking.CandidateSource
import cx.aswin.boxlore.core.ranking.FeedbackTarget
import cx.aswin.boxlore.core.ranking.RankingAction
import cx.aswin.boxlore.core.ranking.RankingExposure
import cx.aswin.boxlore.core.ranking.RankingFeedbackRepository
import cx.aswin.boxlore.core.ranking.RankingObjective
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.feature.explore.logic.LoreHiddenShows
import cx.aswin.boxlore.feature.explore.logic.filterAndShuffleNewItems
import cx.aswin.boxlore.feature.explore.logic.spreadRepeats
import cx.aswin.boxlore.feature.explore.logic.weightedShuffle
import cx.aswin.boxlore.feature.explore.lore.LoreLook
import cx.aswin.boxlore.feature.explore.lore.LoreSlide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LearnUiState {
    data object Loading : LearnUiState

    /**
     * The first of [questionsStack] is on screen. [passed] holds the ones already moved past since
     * the last refresh, latest last, so swiping down can bring them back.
     */
    data class Success(
        val questionsStack: List<LearnCuriosityCard>,
        val isRefreshing: Boolean = false,
        val passed: List<LearnCuriosityCard> = emptyList(),
    ) : LearnUiState

    data class CaughtUp(val isRefreshing: Boolean = false) : LearnUiState

    data class Error(val message: UiText) : LearnUiState
}

class LearnViewModel(
    private val podcastRepository: PodcastRepository,
    application: Application,
    private val rankingFeedback: RankingFeedbackRepository,
    private val historyStore: LearnCuriosityHistoryStore = LearnCuriosityHistoryStore(application),
    /** Every ID of the shows hidden everywhere; their cards leave the deck at once and never join it. */
    private val hiddenShowIds: Flow<Set<String>> = flowOf(emptySet()),
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<LearnUiState>(LearnUiState.Loading)
    val uiState: StateFlow<LearnUiState> = _uiState.asStateFlow()

    // Telemetry tracking fields
    private var sessionStartTime = System.currentTimeMillis()
    private var hasTrackedExit = false
    private var cardsDismissedCount = 0
    private var cardsQueuedCount = 0
    private var playsCount = 0
    private var podcastsClickedCount = 0
    private var infosClickedCount = 0
    private val visibleSince = mutableMapOf<String, Long>()

    /** Questions sent to the queue whose episodes the player doesn't hold yet. */
    private val askedToQueue = mutableMapOf<String, LearnCuriosityCard>()

    fun onScreenResume() {
        applyPendingRestores()
        if (hasTrackedExit) {
            sessionStartTime = System.currentTimeMillis()
            hasTrackedExit = false
            cardsDismissedCount = 0
            cardsQueuedCount = 0
            playsCount = 0
            podcastsClickedCount = 0
            infosClickedCount = 0
        }
    }

    private fun applyPendingRestores() {
        val restored = historyStore.consumePendingRestores()
        if (restored.isEmpty()) return

        val restoredCards = restored.map { it.toLearnCuriosityCard() }
        _uiState.update { currentState ->
            when (currentState) {
                is LearnUiState.Success -> {
                    val restoredIds = restoredCards.map { it.episodeId }.toSet()
                    val merged = restoredCards + currentState.questionsStack.filterNot {
                        it.episodeId in restoredIds
                    }
                    currentState.copy(questionsStack = merged, passed = currentState.passed.filterNot { it.episodeId in restoredIds })
                }
                is LearnUiState.CaughtUp -> LearnUiState.Success(restoredCards)
                else -> currentState
            }
        }
    }

    fun trackScreenExit() {
        if (hasTrackedExit) return
        hasTrackedExit = true
        val timeSpent = (System.currentTimeMillis() - sessionStartTime) / 1000f
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLearnScreenSession(
            timeSpentSeconds = timeSpent,
            cardsDismissedCount = cardsDismissedCount,
            cardsQueuedCount = cardsQueuedCount,
            playsCount = playsCount,
            podcastsClickedCount = podcastsClickedCount,
            infosClickedCount = infosClickedCount
        )
    }

    fun trackCardVisible(card: LearnCuriosityCard) {
        if (visibleSince.putIfAbsent(card.episodeId, System.currentTimeMillis()) != null) return
        viewModelScope.launch {
            rankingFeedback.recordExposure(
                RankingExposure(
                    episodeId = card.episodeId,
                    podcastId = card.podcastId.orEmpty(),
                    objective = RankingObjective.DISCOVERY,
                    surface = RankingSurface.EXPLORE,
                    source = CandidateSource.CURATED_INTENT,
                    features = CandidateFeatureBuilder.build(
                        CandidateSignals(
                            isUnseenShow = true,
                            serverRelevance = card.curiosityScore / 10.0,
                            isUnplayed = true,
                        ),
                    ),
                    entryPoint = "lore",
                    online = true,
                ),
            )
        }
    }

    fun trackCardDismissed(card: LearnCuriosityCard) {
        cardsDismissedCount++
        val dwellMillis = System.currentTimeMillis() - (visibleSince.remove(card.episodeId) ?: return)
        if (dwellMillis < MEANINGFUL_LORE_DWELL_MILLIS) return
        recordLoreAction(card, RankingAction.DISMISS)
    }

    private fun trackCardQueued(card: LearnCuriosityCard) {
        cardsQueuedCount++
        visibleSince.remove(card.episodeId)
        recordLoreAction(card, RankingAction.EXPLICIT_QUEUE)
    }

    fun trackPlayClicked(card: LearnCuriosityCard) {
        playsCount++
        askedToQueue.remove(card.episodeId)
        recordLoreAction(card, RankingAction.OPEN_DETAILS)
    }

    fun trackPodcastClicked(card: LearnCuriosityCard) {
        podcastsClickedCount++
        recordLoreAction(card, RankingAction.OPEN_DETAILS)
    }

    fun trackInfoClicked(card: LearnCuriosityCard) {
        infosClickedCount++
        recordLoreAction(card, RankingAction.OPEN_DETAILS)
    }

    private fun recordLoreAction(
        card: LearnCuriosityCard,
        action: RankingAction,
    ) {
        viewModelScope.launch {
            rankingFeedback.recordAction(
                target = FeedbackTarget(
                    episodeId = card.episodeId,
                    podcastId = card.podcastId.orEmpty(),
                    source = CandidateSource.CURATED_INTENT,
                ),
                action = action,
            )
        }
    }

    private val paging = CuriosityDeckPaging()
    private var isLoadingMore = false
    private var fetchJob: Job? = null
    private val scanResume = CuriosityScanResume()

    @Volatile
    private var hiddenIds: Set<String> = emptySet()

    private fun List<LearnCuriosityCard>.withoutHiddenShows(): List<LearnCuriosityCard> = LoreHiddenShows.withoutHiddenShows(this, hiddenIds)

    init {
        viewModelScope.launch {
            hiddenShowIds.distinctUntilChanged().collect { ids ->
                hiddenIds = ids
                val state = _uiState.value as? LearnUiState.Success ?: return@collect
                val passed = state.passed.withoutHiddenShows()
                if (passed.size != state.passed.size) _uiState.value = state.copy(passed = passed)
                when (val change = LoreHiddenShows.change(state.questionsStack, ids, paging.isEndOfContent)) {
                    LoreHiddenShows.Change.None -> Unit
                    LoreHiddenShows.Change.CaughtUp -> showCaughtUp()
                    is LoreHiddenShows.Change.Deck -> {
                        _uiState.value = state.copy(questionsStack = change.cards, passed = passed)
                        if (change.loadMore) fetchNextPage()
                    }
                }
            }
        }
        loadData()
    }

    private fun getDismissedIds(): Set<String> = historyStore.getDismissedIds()

    /** Scans for the first deck with unseen cards, carrying on where an earlier check stopped ([CuriosityScanResume]). */
    private suspend fun loadFirstAvailableDeck(
        bypassCache: Boolean
    ): InitialCuriosityDeckResult {
        val dismissedIds = getDismissedIds()
        // Read the hidden shows first so the scan never waits on the collector to see them.
        val hidden = hiddenShowIds.first().also { hiddenIds = it }
        return findFirstUnseenCuriosityDeck(
            dismissedIds = dismissedIds,
            startPage = scanResume.startPage(dismissedIds),
            isHidden = { LoreHiddenShows.isHidden(it, hidden) },
            fetchPage = { page ->
                podcastRepository.getCuratedCuriosity(
                    page = page,
                    bypassCache = bypassCache
                )?.questionsStack?.map { it.toLearnCuriosityCard() }
            }
        ).also {
            scanResume.after(it, dismissedIds, freshPages = bypassCache)
            paging.onScan(it)
        }
    }

    /**
     * No unseen card found: caught up. After [InitialCuriosityDeckResult.Capped] the list goes on,
     * so paging stays open and the next check carries on further down.
     */
    private fun showCaughtUp() {
        _uiState.value = LearnUiState.CaughtUp()
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLearnCaughtUp(0)
    }

    private fun showDeck(result: InitialCuriosityDeckResult.Found) {
        val unhidden = result.unseenItems.withoutHiddenShows()
        if (unhidden.isEmpty()) return showCaughtUp()
        val shuffled = weightedShuffle(
            list = unhidden,
            curiosityScore = LearnCuriosityCard::curiosityScore,
        )
        _uiState.value = LearnUiState.Success(
            questionsStack = spreadRepeats(shuffled, key = LearnCuriosityCard::look)
        )
    }

    /**
     * Counts [card] as queued once the player holds it, not before: the app may first ask about the
     * queue already there, and the listener can keep that one. It stays on screen until they move on.
     */
    fun askToQueue(card: LearnCuriosityCard) {
        askedToQueue[card.episodeId] = card
    }

    /** The player now has [episodeIds], playing or queued. */
    fun onPlayerHolds(episodeIds: Set<String>) {
        episodeIds.mapNotNull { askedToQueue.remove(it) }.forEach { card ->
            trackCardQueued(card)
            historyStore.recordDismissal(card, LearnHistoryAction.QUEUE)
        }
    }

    /** Moves past [card] to the next question. One that was queued isn't counted as skipped. */
    fun nextCuriosity(card: LearnCuriosityCard) {
        if (!historyStore.isQueued(card.episodeId)) {
            trackCardDismissed(card)
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLearnCardDismissed(card.episodeId, card.episodeTitle, card.podcastId, card.podcastTitle)
        }
        dismissCuriosity(card)
    }

    /** Brings back the question before the one on screen, and takes its skip back. */
    fun previousCuriosity() {
        val state = _uiState.value as? LearnUiState.Success ?: return
        val card = state.passed.lastOrNull() ?: return
        if (!historyStore.isQueued(card.episodeId)) historyStore.removeEntry(card.episodeId)
        _uiState.value = state.copy(
            questionsStack = listOf(card) + state.questionsStack.filterNot { it.episodeId == card.episodeId },
            passed = state.passed.dropLast(1),
        )
    }

    private fun dismissCuriosity(card: LearnCuriosityCard) {
        historyStore.recordDismissal(card, LearnHistoryAction.DISMISS)
        val state = _uiState.value as? LearnUiState.Success ?: return
        val left = state.questionsStack.filterNot { it.episodeId == card.episodeId }
        if (left.isEmpty() && paging.isEndOfContent) return showCaughtUp()
        _uiState.value = state.copy(questionsStack = left, passed = (state.passed + card).takeLast(MAX_PASSED))
        if (left.size < LOAD_MORE_UNDER) fetchNextPage()
    }

    /** The unseen cards of [page], or null when it couldn't be read. */
    private suspend fun fetchPageAndFilter(
        page: Int,
        currentStack: List<LearnCuriosityCard>
    ): List<LearnCuriosityCard>? {
        val res = podcastRepository.getCuratedCuriosity(page = page, bypassCache = false) ?: return null
        if (res.questionsStack.isEmpty()) {
            paging.onListEnded()
            return emptyList()
        }
        paging.onPageLoaded(page)
        return filterAndShuffleNewItems(
            rawItems = res.questionsStack.map { it.toLearnCuriosityCard() }.withoutHiddenShows(),
            currentStack = currentStack,
            dismissedIds = getDismissedIds(),
            episodeId = LearnCuriosityCard::episodeId,
            curiosityScore = LearnCuriosityCard::curiosityScore,
        )
    }

    private fun appendCuriositiesToSuccessState(newItems: List<LearnCuriosityCard>) {
        _uiState.update { state ->
            if (state is LearnUiState.Success) {
                state.copy(questionsStack = state.questionsStack + spreadRepeats(newItems, state.questionsStack.lastOrNull(), LearnCuriosityCard::look))
            } else {
                state
            }
        }
    }

    /** The last question was passed while more were loading, and none came: say so instead of waiting on. */
    private fun endEmptyDeck(answered: Boolean) {
        val state = _uiState.value as? LearnUiState.Success ?: return
        if (state.questionsStack.isNotEmpty()) return
        if (answered) showCaughtUp() else _uiState.value = LearnUiState.Error(UiText.res(R.string.explore_load_failed_hint))
    }

    /**
     * Reads on until a page has unseen cards; empty when none do. Null when a page couldn't be read:
     * the next look starts from it again, so its cards are never skipped.
     */
    private suspend fun findMoreCuriosities(): List<LearnCuriosityCard>? {
        var found: List<LearnCuriosityCard>? = emptyList()
        var attempts = 0
        while (found?.isEmpty() == true && !paging.isEndOfContent && attempts < MAX_PAGES_AHEAD) {
            attempts++
            found = fetchPageAndFilter(paging.currentPage + 1, (_uiState.value as? LearnUiState.Success)?.questionsStack.orEmpty())
        }
        return found
    }

    private fun fetchNextPage() {
        if (isLoadingMore || paging.isEndOfContent || fetchJob?.isActive == true) return
        if (_uiState.value !is LearnUiState.Success) return

        isLoadingMore = true
        fetchJob = viewModelScope.launch {
            try {
                val found = findMoreCuriosities()
                if (found.isNullOrEmpty()) endEmptyDeck(answered = found != null) else appendCuriositiesToSuccessState(found)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("LearnViewModel", "Failed to load page ${paging.currentPage + 1}", e)
                endEmptyDeck(answered = false)
            } finally {
                isLoadingMore = false
            }
        }
    }

    fun loadData() {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.value = LearnUiState.Loading
            paging.reset()
            isLoadingMore = false
            try {
                when (val result = loadFirstAvailableDeck(bypassCache = false)) {
                    is InitialCuriosityDeckResult.Found -> showDeck(result)
                    is InitialCuriosityDeckResult.Exhausted,
                    is InitialCuriosityDeckResult.Capped -> showCaughtUp()
                    is InitialCuriosityDeckResult.Failed -> {
                        _uiState.value = LearnUiState.Error(UiText.res(R.string.explore_load_failed_hint))
                    }
                }
            } catch (e: Exception) {
                _uiState.value = LearnUiState.Error(UiText.res(R.string.explore_load_failed_hint))
            }
        }
    }

    fun refresh() {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val current = _uiState.value
            when (current) {
                is LearnUiState.Success -> _uiState.value = current.copy(isRefreshing = true)
                is LearnUiState.CaughtUp -> _uiState.value = current.copy(isRefreshing = true)
                else -> Unit
            }
            try {
                isLoadingMore = false
                // A failed check keeps what is shown and the paging behind it: only an answer moves [paging].
                when (val result = loadFirstAvailableDeck(bypassCache = true)) {
                    is InitialCuriosityDeckResult.Found -> showDeck(result)
                    is InitialCuriosityDeckResult.Exhausted,
                    is InitialCuriosityDeckResult.Capped -> showCaughtUp()
                    is InitialCuriosityDeckResult.Failed -> endFailedRefresh()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("LearnViewModel", "Failed to refresh", e)
                endFailedRefresh()
            }
        }
    }

    /** Keeps the deck as it is now, not as it was when the refresh began: the listener may have moved on or back since. */
    private fun endFailedRefresh() {
        _uiState.update { state ->
            when (state) {
                is LearnUiState.Success -> state.copy(isRefreshing = false)
                is LearnUiState.CaughtUp -> state.copy(isRefreshing = false)
                else -> LearnUiState.Error(UiText.res(R.string.explore_load_failed_hint))
            }
        }
        endEmptyDeck(answered = false)
    }

    companion object {
        /** How many pages of seen cards one look ahead reads past. */
        private const val MAX_PAGES_AHEAD = 5

        private const val MEANINGFUL_LORE_DWELL_MILLIS = 3_000L

        /** How many questions back a listener can swipe. */
        private const val MAX_PASSED = 20
        private const val LOAD_MORE_UNDER = 3
    }
}

private val LearnCuriosityCard.look: LoreLook get() = LoreSlide.of(episodeId, question).look
