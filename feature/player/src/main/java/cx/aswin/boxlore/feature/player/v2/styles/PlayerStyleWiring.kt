package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.analytics.PlayerSessionAggregator
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.theme.cachedArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.expressivePlayerColorScheme
import cx.aswin.boxlore.core.designsystem.theme.loadArtworkPalette
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.playback.CastMediaEligibility
import cx.aswin.boxlore.core.playback.PlaybackArtworkResolver
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.addSameShowContinuationEpisodes
import cx.aswin.boxlore.core.playback.dismissSameShowContinuation
import cx.aswin.boxlore.core.playback.setOutputVolume
import cx.aswin.boxlore.core.playback.skipBackward
import cx.aswin.boxlore.core.playback.skipForward
import cx.aswin.boxlore.core.playback.skipToNextEpisode
import cx.aswin.boxlore.core.playback.stopCasting
import cx.aswin.boxlore.feature.player.v2.FullPlayerActions
import cx.aswin.boxlore.feature.player.v2.FullPlayerCastHeroActions
import cx.aswin.boxlore.feature.player.v2.FullPlayerControlModel
import cx.aswin.boxlore.feature.player.v2.FullPlayerDependencies
import cx.aswin.boxlore.feature.player.v2.FullPlayerDisplay
import cx.aswin.boxlore.feature.player.v2.FullPlayerDownloadState
import cx.aswin.boxlore.feature.player.v2.FullPlayerUiState
import cx.aswin.boxlore.feature.player.v2.LocalCastPicker
import cx.aswin.boxlore.feature.player.v2.PlayerProgressFlows
import cx.aswin.boxlore.feature.player.v2.PlayerQueueSheetCallbacks
import cx.aswin.boxlore.feature.player.v2.PlayerQueueSheetResources
import cx.aswin.boxlore.feature.player.v2.PlayerSupportingTab
import cx.aswin.boxlore.feature.player.v2.canSkipFromCastHero
import cx.aswin.boxlore.feature.player.v2.fullPlayerClickActions
import cx.aswin.boxlore.feature.player.v2.fullPlayerSelectionActions
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import cx.aswin.boxlore.feature.player.v2.queueSheetActions
import cx.aswin.boxlore.feature.player.v2.togglePlayback
import cx.aswin.boxlore.feature.player.v2.togglePlayerTranscript
import kotlinx.coroutines.launch

/** What is playing, as an expressive look needs it. */
internal data class PlayerStyleSource(val state: PlayerState, val episode: Episode, val podcast: Podcast, val download: FullPlayerDownloadState, val flows: PlayerProgressFlows)

/** What an expressive look's taps reach. */
internal data class PlayerStyleHooks(
    val dependencies: FullPlayerDependencies,
    val display: FullPlayerDisplay,
    val actions: FullPlayerActions,
    val ui: FullPlayerUiState,
    val queue: PlayerQueueSheetResources,
    /** Tablets keep Up next, chapters, the transcript and notes in a panel beside the player. */
    val tablet: Boolean,
) {
    val repository: PlaybackRepository get() = dependencies.playbackRepository

    fun log(action: String) = PlayerSessionAggregator.logAction(action)
}

/** The expressive scheme for the cover on screen; the cover's second colour joins once it is read. */
@Composable
internal fun rememberExpressivePlayerColors(base: ColorScheme, episode: Episode, podcast: Podcast, dark: Boolean): ColorScheme {
    val context = LocalContext.current
    val url = remember(episode.imageUrl, episode.podcastImageUrl, podcast.imageUrl) {
        PlaybackArtworkResolver.resolveEpisodeImageUrl(episode.imageUrl, episode.podcastImageUrl, podcast.imageUrl)?.trim()?.takeIf { it.isNotEmpty() }
    }
    val accent by produceState(url?.let(::cachedArtworkPalette)?.accent, url) {
        value = url?.let { runCatching { loadArtworkPalette(context, it) }.getOrNull()?.accent }
    }
    return remember(base, accent, dark) { expressivePlayerColorScheme(base, accent?.let { Color(it) }, dark) }
}

@Composable
internal fun playerStyleBindings(look: PlayerLook, source: PlayerStyleSource, hooks: PlayerStyleHooks, dark: Boolean): PlayerStyleBindings {
    val ui = hooks.ui
    val display = hooks.display
    val model = PlayerStyleModel(
        state = source.state,
        episode = source.episode,
        podcast = source.podcast,
        download = source.download,
        flows = source.flows,
        colors = display.colorScheme,
        isDark = dark,
        showTotalDuration = ui.showTotalDurationState,
        isExpanded = display.isExpanded,
        hasSupportPanel = hooks.tablet,
        showsTranscript = look == PlayerLook.HEADLINE && ui.showInlineTranscript && !hooks.tablet,
        followsTranscript = ui.isSyncEnabled,
    )
    return PlayerStyleBindings(look, model, playerStyleActions(look, source, hooks), playerStyleTop(source, hooks), stackQueue(source, hooks))
}

private fun playerStyleTop(source: PlayerStyleSource, hooks: PlayerStyleHooks) = PlayerStyleTop(
    route = source.state.playbackRoute,
    canCast = CastMediaEligibility.isCastable(source.episode.audioUrl),
    showSwipeTip = hooks.display.showSwipeMinimizeTip,
    isExpanded = hooks.display.isExpanded,
    onSwipeTipSeen = hooks.actions.onSwipeMinimizeTipDismissed,
    onCollapse = {
        hooks.log("collapsed")
        hooks.actions.onCollapse()
    },
    onShare = { hooks.ui.showShareSheet = true },
    onCastControls = { hooks.ui.showCastSheet = true },
)

private fun controlModel(source: PlayerStyleSource, hooks: PlayerStyleHooks) =
    FullPlayerControlModel(source.state, source.episode, source.podcast, hooks.display.colorScheme, source.download.isDownloaded, source.download.isDownloading, isCompact = false)

private fun playerStyleActions(look: PlayerLook, source: PlayerStyleSource, hooks: PlayerStyleHooks): PlayerStyleActions {
    val ui = hooks.ui
    val clicks = fullPlayerClickActions(controlModel(source, hooks), hooks.dependencies, ui, hooks.queue.scope, inlineSupportingContent = hooks.tablet)
    return PlayerStyleActions(
        onPlayPause = {
            hooks.log("play_pause")
            togglePlayback(source.state, hooks.repository)
        },
        onBack = {
            hooks.log("previous")
            hooks.repository.skipBackward()
        },
        onForward = {
            hooks.log("next")
            hooks.repository.skipForward()
        },
        onSeek = {
            hooks.log("seek")
            hooks.repository.seekTo(it)
        },
        onNext = {
            hooks.log("skip_next_episode")
            hooks.repository.skipToNextEpisode()
        },
        onQueue = clicks.onQueueClick,
        onChapters = clicks.onChaptersClick,
        onTranscript = { openTranscript(look, source, hooks) },
        onFullscreenTranscript = { ui.showFullscreenTranscript = true },
        onTranscriptSeek = {
            AnalyticsHelper.setSeekSource("transcript_tap")
            hooks.repository.seekTo(it)
        },
        onFollowTranscript = { ui.isSyncEnabled = it },
        onSpeed = { ui.showSpeedSheet = true },
        onSleep = { ui.showSleepSheet = true },
        onMore = { ui.showToolsSheet = true },
        onLike = clicks.onLikeClick,
        onDownload = clicks.onDownloadClick,
        onEpisode = { openEpisode(source, hooks) },
        onShow = {
            hooks.log("podcast_info")
            hooks.actions.onCollapse()
            hooks.actions.onPodcastInfoClick(source.podcast)
        },
    )
}

/** Headline swaps its title for the words, tablets use their panel, and the other looks open them full screen. */
private fun openTranscript(look: PlayerLook, source: PlayerStyleSource, hooks: PlayerStyleHooks) {
    if (hooks.tablet || look == PlayerLook.HEADLINE) {
        togglePlayerTranscript(source.state, hooks.ui, inlineSupportingContent = hooks.tablet)
    } else if (source.state.currentTranscript.isNotEmpty()) {
        hooks.log(PlayerSessionAggregator.TRANSCRIPT_OPENED)
        hooks.ui.showFullscreenTranscript = true
    }
}

private fun openEpisode(source: PlayerStyleSource, hooks: PlayerStyleHooks) {
    hooks.log("episode_info")
    hooks.actions.onCollapse()
    hooks.actions.onEpisodeInfoClick(source.episode)
}

@Composable
private fun stackQueue(source: PlayerStyleSource, hooks: PlayerStyleHooks): StackQueueModel {
    val sameShowOnly by hooks.dependencies.userPrefs.sameShowQueueOnlyStream.collectAsStateWithLifecycle(initialValue = false)
    val scope = hooks.queue.scope
    val callbacks = PlayerQueueSheetCallbacks(
        onEnableSmartQueue = { scope.launch { hooks.dependencies.userPrefs.setSameShowQueueOnly(false) } },
        onAddSameShowEpisodes = { scope.launch { hooks.repository.addSameShowContinuationEpisodes() } },
        onDismissSameShowBanner = { hooks.repository.dismissSameShowContinuation() },
    )
    return StackQueueModel(
        open = hooks.ui.stackQueueOpen,
        onOpenChange = { open ->
            if (open) hooks.log("queue")
            hooks.ui.stackQueueOpen = open
        },
        actions = queueSheetActions(hooks.repository, source.podcast, hooks.queue, hooks.ui, hooks.actions, callbacks),
        smartQueueEnabled = !sameShowOnly,
        after = { ServerCardSlot(ServerCardPlace.PLAYER, Modifier) },
    )
}

internal fun playerStyleSurfaces(ui: FullPlayerUiState) = PlayerStyleSurfaces(
    inlineTranscript = ui.showInlineTranscript,
    queueSheet = ui.showQueueSheet,
    openFullscreenTranscript = {
        ui.showInlineTranscript = false
        ui.showFullscreenTranscript = true
    },
    openStackQueue = {
        ui.showQueueSheet = false
        ui.stackQueueOpen = true
    },
)

/** The looks' own sheets: speed, sleep or all tools, the notes, and the Cast device's controls. */
@Composable
internal fun PlayerStyleSheets(style: PlayerStyleBindings, hooks: PlayerStyleHooks) {
    val ui = hooks.ui
    val model = style.model
    val page = when {
        ui.showToolsSheet -> PlayerToolsPage.All
        ui.showSpeedSheet -> PlayerToolsPage.Speed
        ui.showSleepSheet -> PlayerToolsPage.Sleep
        else -> null
    }
    if (page != null) {
        PlayerToolsSheet(page, model, toolsActions(style, hooks))
    }
    if (ui.showNotesSheet && !hooks.tablet) {
        PlayerNotesSheet(model.title, model.episode.description, model.colors, onEpisode = {
            ui.showNotesSheet = false
            style.actions.onEpisode()
        }) { ui.showNotesSheet = false }
    }
    val casting = model.state.playbackRoute.isRemote
    LaunchedEffect(casting) { if (!casting) ui.showCastSheet = false }
    if (ui.showCastSheet && casting) CastControls(style, hooks)
    // Stack's queue is part of the page, so it reports itself as the queue sheet does.
    if (style.look == PlayerLook.STACK && ui.stackQueueOpen && !hooks.tablet) TrackScreenView("player_queue")
}

/** Opening another surface closes the sheet first, so two never stack. */
private fun toolsActions(style: PlayerStyleBindings, hooks: PlayerStyleHooks): PlayerToolsActions {
    val ui = hooks.ui
    val close = {
        ui.showToolsSheet = false
        ui.showSpeedSheet = false
        ui.showSleepSheet = false
    }
    fun closeThen(next: () -> Unit): () -> Unit = {
        close()
        next()
    }
    val source = PlayerStyleSource(style.model.state, style.model.episode, style.model.podcast, style.model.download, style.model.flows)
    val clicks = fullPlayerClickActions(controlModel(source, hooks), hooks.dependencies, ui, hooks.queue.scope, inlineSupportingContent = hooks.tablet)
    return PlayerToolsActions(
        selection = fullPlayerSelectionActions(hooks.repository),
        onLike = clicks.onLikeClick,
        onDownload = if (style.model.download.isDownloaded) closeThen(clicks.onDownloadClick) else clicks.onDownloadClick,
        onComplete = clicks.onMarkPlayedClick,
        onChapters = closeThen(style.actions.onChapters),
        onTranscript = closeThen(style.actions.onTranscript),
        onNotes = closeThen { if (hooks.tablet) ui.selectSupportingTab(PlayerSupportingTab.Notes) else ui.showNotesSheet = true },
        onQueue = closeThen { if (style.look == PlayerLook.STACK) style.queue.onOpenChange(true) else style.actions.onQueue() },
        onDismiss = close,
    )
}

@Composable
private fun CastControls(style: PlayerStyleBindings, hooks: PlayerStyleHooks) {
    val picker = LocalCastPicker.current
    val close = { hooks.ui.showCastSheet = false }
    val actions = FullPlayerCastHeroActions(
        onVolumeChange = hooks.repository::setOutputVolume,
        onChangeDevice = {
            close()
            picker?.onCastClick?.invoke()
        },
        onSkipNext = style.actions.onNext,
        onStopCasting = {
            close()
            hooks.repository.stopCasting()
        },
    )
    PlayerCastSheet(style.model.state.playbackRoute, canSkipFromCastHero(style.model.upNext.firstOrNull()?.id), style.model.colors, actions, close)
}
