package cx.aswin.boxlore.feature.explore

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreConfigurationWindowSize
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.designsystem.theme.TrackScreenSession
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.model.text.ListeningTime
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.playQueue
import cx.aswin.boxlore.core.playback.togglePlayPause
import cx.aswin.boxlore.feature.explore.lore.LoreDeck
import cx.aswin.boxlore.feature.explore.lore.LoreDeckActions
import cx.aswin.boxlore.feature.explore.lore.LoreDeckPage
import cx.aswin.boxlore.feature.explore.lore.LoreEpisodeState
import cx.aswin.boxlore.feature.explore.lore.LoreListening
import cx.aswin.boxlore.feature.explore.lore.LoreLoadingPage
import cx.aswin.boxlore.feature.explore.lore.LoreLook
import cx.aswin.boxlore.feature.explore.lore.LoreMessageAction
import cx.aswin.boxlore.feature.explore.lore.LoreMessagePage
import cx.aswin.boxlore.feature.explore.lore.LoreSurroundings
import cx.aswin.boxlore.feature.explore.lore.LoreTop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Lore: one question at a time, its first word filling the page. The header, and any server cards
 * under it, stay put while the page behind them changes between questions, loading, caught up and
 * failed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(
    viewModel: LearnViewModel,
    playbackRepository: PlaybackRepository,
    bottomContentPadding: Dp,
    onEpisodeClick: (Episode) -> Unit,
    onQueueEpisode: (Episode) -> Unit,
    onPodcastClick: (feedId: Long?, itunesId: Long?, feedUrl: String, title: String) -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val stablePlayerState = remember(playbackRepository) {
        playbackRepository.playerState
            .map { it.copy(position = 0L, bufferedPosition = 0L) }
            .distinctUntilChanged()
    }
    val playerState by stablePlayerState.collectAsState(initial = PlayerState())
    val listening = rememberLoreListening(playbackRepository)
    val coroutineScope = rememberCoroutineScope()

    TrackScreenView("learn") { AnalyticsHelper.trackLearnScreenViewed() }
    TrackScreenSession(
        onSessionResume = viewModel::onScreenResume,
        onSessionExit = viewModel::trackScreenExit
    )

    val podcastFallback = stringResource(R.string.lore_podcast_fallback)
    val unknownArtist = stringResource(R.string.lore_unknown_artist)
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val actions = LoreDeckActions(
        onNext = viewModel::nextCuriosity,
        onBack = { viewModel.previousCuriosity() },
        onPlay = { card ->
            asked = null
            viewModel.trackPlayClicked(card)
            AnalyticsHelper.trackLearnCardPlayClicked(card.episodeId, card.episodeTitle, card.podcastId, card.podcastTitle)
            playLoreEpisode(card.toEpisode(), playerState, playbackRepository, coroutineScope, podcastFallback to unknownArtist)
        },
        onQueue = { card ->
            AnalyticsHelper.trackLearnCardQueued(card.episodeId, card.episodeTitle, card.podcastId, card.podcastTitle)
            asked = card.episodeId
            onQueueEpisode(card.toEpisode())
        },
        onPodcast = { card ->
            viewModel.trackPodcastClicked(card)
            AnalyticsHelper.trackLearnCardPodcastClicked(card.podcastId, card.podcastTitle)
            onPodcastClick(card.podcastId?.toLongOrNull(), null, "", card.podcastTitle ?: podcastFallback)
        },
        onEpisode = { card -> onEpisodeClick(card.toEpisode()) },
        onDetails = { card ->
            viewModel.trackInfoClicked(card)
            AnalyticsHelper.trackLearnCardInfoClicked(card.episodeId, card.episodeTitle, card.podcastId, card.podcastTitle)
        },
    )

    LoreQueueReceipt(asked, uiState, playerState) { card ->
        asked = null
        viewModel.trackCardQueued(card)
        viewModel.queueCuriosity(card)
    }

    val surroundings = remember { LoreSurroundings() }
    // Colour runs edge to edge; everything on it stays clear of the app's bars and a sideways phone's camera.
    val area = Modifier.navigationBarsPadding()
        .lorePlayerClearance(bottomContentPadding + 16.dp, playerState.currentEpisode != null)
        .statusBarsPadding()
        .boxloreHorizontalSafePadding()
    PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = viewModel::refresh, modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState,
            contentKey = { it.page },
            // The new page fades in over the old one, which stays whole behind it.
            transitionSpec = { fadeIn(tween(PAGE_FADE_MS)) togetherWith ExitTransition.KeepUntilTransitionsFinished using null },
            label = "LoreState",
        ) { state ->
            when (state.page) {
                LoreStatePage.Loading -> LoreLoadingPage(surroundings, area)
                LoreStatePage.Deck -> {
                    val deck = remember(state) { (state as LearnUiState.Success).let { LoreDeck(it.questionsStack, it.passed.lastOrNull()) } }
                    LaunchedEffect(deck.current.episodeId) { viewModel.trackCardVisible(deck.current) }
                    LoreDeckPage(deck, playerState::loreStateOf, listening, actions, surroundings, area)
                }
                LoreStatePage.CaughtUp -> LoreMessagePage(
                    message = stringResource(R.string.lore_caught_up),
                    look = LoreLook.Other,
                    note = null,
                    primary = LoreMessageAction(stringResource(R.string.lore_check_new_cards), viewModel::refresh),
                    secondary = LoreMessageAction(stringResource(R.string.lore_open_history), onNavigateToHistory),
                    surroundings = surroundings,
                    area = area,
                )
                LoreStatePage.Error -> LoreMessagePage(
                    message = stringResource(R.string.lore_error_title),
                    look = LoreLook.Trouble,
                    note = (state as? LearnUiState.Error)?.message?.asString(),
                    primary = LoreMessageAction(stringResource(R.string.explore_try_again), viewModel::refresh),
                    secondary = LoreMessageAction(stringResource(R.string.lore_open_history), onNavigateToHistory),
                    surroundings = surroundings,
                    area = area,
                )
            }
        }
        LoreTop(surroundings, area) {
            LoreHeader({ surroundings.headerInk() }, { surroundings.headerSoft() }, onNavigateToHistory)
            LoreServerCards()
        }
    }
}

/**
 * Counts the question [asked] for as queued once the player holds its episode, not before: the app
 * may first ask about the queue already there, and the listener can keep that one.
 */
@Composable
private fun LoreQueueReceipt(asked: String?, uiState: LearnUiState, playerState: PlayerState, onQueued: (LearnCuriosityCard) -> Unit) {
    val latestOnQueued by rememberUpdatedState(onQueued)
    val card = (uiState as? LearnUiState.Success)?.run { questionsStack + passed }?.find { it.episodeId == asked } ?: return
    val held = playerState.currentEpisode?.id == asked || playerState.queue.any { it.id == asked }
    LaunchedEffect(asked, held) { if (held) latestOnQueued(card) }
}

/** Server cards under the header. The question gives up the room they take, and gets it all in short windows. */
@Composable
private fun LoreServerCards() {
    val windowSize = loreTabletPaneSize(LocalBoxloreWindowLayout.current, LocalBoxlorePaneBounds.current)
        ?: boxloreConfigurationWindowSize()
    // Held outside the gate, so a long card keeps its place when the window dips under it and back.
    val scroll = rememberScrollState()
    if (!loreShowsServerCards(windowSize.height)) return
    ServerCardSlot(
        ServerCardPlace.LORE,
        // Long cards (large text) scroll in a capped share of the page, so the buttons stay on screen.
        Modifier.padding(top = 8.dp).heightIn(max = loreServerCardsMaxHeight(windowSize.height)).verticalScroll(scroll),
    )
}

/** How far the player is, kept out of composition: only the ring and the minutes left follow it. */
@Composable
private fun rememberLoreListening(playbackRepository: PlaybackRepository): LoreListening {
    val position = remember(playbackRepository) {
        playbackRepository.playerState.map { it.position to it.duration }.distinctUntilChanged()
    }.collectAsState(initial = 0L to 0L)
    return remember(position) {
        val minutesLeft = derivedStateOf { position.value.let { (at, length) -> ListeningTime.minutesLeft(at, length) } }
        LoreListening(
            played = { position.value.let { (at, length) -> if (length > 0L) at / length.toFloat() else 0f } },
            minutesLeft = { minutesLeft.value },
        )
    }
}

private fun PlayerState.loreStateOf(card: LearnCuriosityCard): LoreEpisodeState {
    val isCurrent = currentEpisode?.id == card.episodeId
    return LoreEpisodeState(
        isCurrent = isCurrent,
        isPlaying = isCurrent && isPlaying,
        isLoading = isCurrent && isLoading,
        isQueued = !isCurrent && queue.any { it.id == card.episodeId },
    )
}

private enum class LoreStatePage { Loading, Deck, CaughtUp, Error }

/** Which page a state shows. A deck run dry while more questions load waits on the loading page. */
private val LearnUiState.page: LoreStatePage
    get() = when (this) {
        is LearnUiState.Loading -> LoreStatePage.Loading
        is LearnUiState.Success -> if (questionsStack.isEmpty()) LoreStatePage.Loading else LoreStatePage.Deck
        is LearnUiState.CaughtUp -> LoreStatePage.CaughtUp
        is LearnUiState.Error -> LoreStatePage.Error
    }

private val LearnUiState.isRefreshing: Boolean
    get() = when (this) {
        is LearnUiState.Success -> isRefreshing
        is LearnUiState.CaughtUp -> isRefreshing
        else -> false
    }

private const val PAGE_FADE_MS = 280

/** The pane Lore fills on tablets; null on phones, which measure their window. */
internal fun loreTabletPaneSize(window: BoxloreWindowLayout, pane: BoxloreLayoutBounds?): DpSize? =
    if (window.usesTabletLayout && pane != null) DpSize(pane.width.dp, pane.height.dp) else null

/** Keep playback action branching out of the screen layout; reuse the injected player. */
private fun playLoreEpisode(
    episode: Episode,
    playerState: PlayerState,
    playbackRepository: PlaybackRepository,
    scope: CoroutineScope,
    fallbackTitleAndArtist: Pair<String, String>,
) {
    if (playerState.currentEpisode?.id == episode.id) {
        playbackRepository.togglePlayPause()
    } else {
        val podcast = cx.aswin.boxlore.core.model.Podcast(
            id = episode.podcastId ?: "learn_fallback",
            title = episode.podcastTitle ?: fallbackTitleAndArtist.first,
            artist = episode.podcastTitle ?: fallbackTitleAndArtist.second,
            imageUrl = episode.imageUrl ?: ""
        )
        scope.launch {
            playbackRepository.playQueue(
                episodes = listOf(episode),
                podcast = podcast,
                startIndex = 0,
                entryPoint = cx.aswin.boxlore.core.model.PlaybackEntryPoint.LEARN
            )
        }
    }
}

/** Whether Lore has room for server cards above its deck: not in a window shorter than [LORE_CARDS_MIN_HEIGHT]. */
internal fun loreShowsServerCards(windowHeight: Dp): Boolean = windowHeight >= LORE_CARDS_MIN_HEIGHT

internal val LORE_CARDS_MIN_HEIGHT = 600.dp

/** The most of Lore's height its server cards take; longer cards scroll inside it. */
internal fun loreServerCardsMaxHeight(windowHeight: Dp): Dp = windowHeight * LORE_CARDS_MAX_SHARE

private const val LORE_CARDS_MAX_SHARE = 0.25f
