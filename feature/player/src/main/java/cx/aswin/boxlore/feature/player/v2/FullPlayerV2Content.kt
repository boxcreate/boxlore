package cx.aswin.boxlore.feature.player.v2

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.catalog.ChapterRepository
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet as ModalBottomSheet
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.tabletInputFeedback
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.addSameShowContinuationEpisodes
import cx.aswin.boxlore.core.playback.confirmQueueRemoval
import cx.aswin.boxlore.core.playback.dismissSameShowContinuation
import cx.aswin.boxlore.core.playback.moveQueueItem
import cx.aswin.boxlore.core.playback.pause
import cx.aswin.boxlore.core.playback.persistQueueOrder
import cx.aswin.boxlore.core.playback.playFromQueueIndex
import cx.aswin.boxlore.core.playback.removeFromQueue
import cx.aswin.boxlore.core.playback.resume
import cx.aswin.boxlore.core.playback.setPlaybackSpeed
import cx.aswin.boxlore.core.playback.setSleepTimer
import cx.aswin.boxlore.core.playback.setTrimSilence
import cx.aswin.boxlore.core.playback.skipBackward
import cx.aswin.boxlore.core.playback.skipForward
import cx.aswin.boxlore.core.playback.skipToNextEpisode
import cx.aswin.boxlore.core.playback.toggleCompletion
import cx.aswin.boxlore.core.playback.toggleLike
import cx.aswin.boxlore.core.playback.undoQueueRemoval
import cx.aswin.boxlore.core.playback.useAppSpeedForPlayingShow
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.feature.player.ChaptersSheetContent
import cx.aswin.boxlore.feature.player.QueueSheetActions
import cx.aswin.boxlore.feature.player.QueueSheetContent
import cx.aswin.boxlore.feature.player.rememberPlacedListState
import cx.aswin.boxlore.feature.player.v2.logic.PlayerMetadataStylingLogic
import cx.aswin.boxlore.feature.player.v2.logic.resolveQueuePodcast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PlayerMetadata(
    episode: Episode,
    podcast: Podcast,
    colorScheme: ColorScheme,
    actions: FullPlayerActions,
    isTranscriptMode: Boolean = false,
) {
    val episodeTitleStyle = if (isTranscriptMode) {
        MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.bold)
    } else {
        MaterialTheme.typography.titleLarge.copy(fontWeight = GoogleSansWeight.bold)
    }

    val podcastTitleStyle = if (isTranscriptMode) {
        MaterialTheme.typography.bodySmall.copy(fontWeight = GoogleSansWeight.medium)
    } else {
        MaterialTheme.typography.bodyLarge.copy(fontWeight = GoogleSansWeight.medium)
    }

    val targetColors = PlayerMetadataStylingLogic.resolveTargetColors(
        isTranscriptMode = isTranscriptMode,
        onSurface = colorScheme.onSurface,
        onSurfaceVariant = colorScheme.onSurfaceVariant,
    )

    val episodeColor by animateColorAsState(
        targetValue = targetColors.episodeColor,
        animationSpec = tween(durationMillis = 240),
        label = "episodeTitleColor",
    )

    val podcastColor by animateColorAsState(
        targetValue = targetColors.podcastColor,
        animationSpec = tween(durationMillis = 240),
        label = "podcastTitleColor",
    )

    val (episodeVelocity, podcastVelocity) =
        PlayerMetadataStylingLogic.resolveMarqueeVelocity(isTranscriptMode)

    MarqueeMetadataText(
        text = episode.title.replace("+", " "),
        style = episodeTitleStyle,
        color = episodeColor,
        velocity = episodeVelocity,
        onClick = {
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("episode_info")
            actions.onCollapse()
            actions.onEpisodeInfoClick(episode)
        },
    )
    Spacer(modifier = Modifier.height(if (isTranscriptMode) 1.dp else 3.dp))
    MarqueeMetadataText(
        text = podcast.title.replace("+", " "),
        style = podcastTitleStyle,
        color = podcastColor,
        velocity = podcastVelocity,
        onClick = {
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("podcast_info")
            actions.onCollapse()
            actions.onPodcastInfoClick(podcast)
        },
    )
}

@Composable
internal fun MarqueeMetadataText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    velocity: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .tabletInputFeedback(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .basicMarquee(
                iterations = Int.MAX_VALUE,
                animationMode = MarqueeAnimationMode.Immediately,
                repeatDelayMillis = 1_600,
                initialDelayMillis = 1_800,
                spacing = MarqueeSpacing.fractionOfContainer(0.18f),
                velocity = velocity
            )
    )
}

@Composable
@Suppress("LongParameterList")
internal fun FullPlayerControls(
    model: FullPlayerControlModel,
    dependencies: FullPlayerDependencies,
    flows: FullPlayerFlows,
    ui: FullPlayerUiState,
    scope: CoroutineScope,
    inlineSupportingContent: Boolean = false,
    primaryControlHeight: Dp = 104.dp,
    /** Space above and below the play controls; by default 14dp on compact layouts and 18dp otherwise. */
    controlGap: Dp = if (model.isCompact) 14.dp else 18.dp,
) {
    if (model.state.duration > 0) {
        PlayerSeekbar(
            progressFlows = PlayerProgressFlows(flows.position, flows.bufferedPosition),
            durationMs = model.state.duration,
            isPlaying = model.state.isPlaying,
            colorScheme = model.colorScheme,
            onSeek = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("seek")
                dependencies.playbackRepository.seekTo(it)
            },
            chapters = model.state.currentChapters,
            showTotalDuration = ui.showTotalDurationState,
        )
    }
    Spacer(modifier = Modifier.height(controlGap))
    FullPlayerPrimaryControls(model, dependencies.playbackRepository, primaryControlHeight)
    Spacer(modifier = Modifier.height(controlGap))
    FullPlayerSecondaryControls(model, dependencies, ui, scope, inlineSupportingContent)
}

@Composable
internal fun FullPlayerPrimaryControls(
    model: FullPlayerControlModel,
    playbackRepository: PlaybackRepository,
    controlHeight: Dp = 104.dp,
) {
    PrimaryControls(
        isPlaying = model.state.isPlaying,
        isLoading = model.state.isLoading,
        colorScheme = model.colorScheme,
        controlHeight = controlHeight,
        actions = PrimaryControlActions(
            onPlayPause = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("play_pause")
                if (model.state.isPlaying) playbackRepository.pause() else playbackRepository.resume()
            },
            onReplay = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("previous")
                playbackRepository.skipBackward()
            },
            onForward = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("next")
                playbackRepository.skipForward()
            },
        ),
        seekDurations = cx.aswin.boxlore.feature.player.SeekControlDurations(
            backwardSeconds = (model.state.seekBackwardMs / 1_000L).toInt(),
            forwardSeconds = (model.state.seekForwardMs / 1_000L).toInt(),
        ),
    )
}

@Composable
internal fun FullPlayerSecondaryControls(
    model: FullPlayerControlModel,
    dependencies: FullPlayerDependencies,
    ui: FullPlayerUiState,
    scope: CoroutineScope,
    inlineSupportingContent: Boolean = false,
) {
    SecondaryRail(
        playback = SecondaryPlaybackState(
            model.state.playbackSpeed,
            model.state.sleepTimerEnd,
            model.state.sleepAtEndOfEpisode,
            audio = PlayerSpeedAudio.from(model.state),
            sleepTimerPresetMinutes = model.state.sleepTimerPresetMinutes
        ),
        availability = SecondaryAvailabilityState(
            hasChapters = !model.episode.chaptersUrl.isNullOrEmpty() ||
                model.state.currentChapters.isNotEmpty() ||
                ChapterRepository.hasChaptersInDescription(model.episode.description),
            hasTranscript = model.state.currentTranscript.isNotEmpty() ||
                !model.episode.transcriptUrl.isNullOrEmpty(),
            isTranscriptVisible = if (inlineSupportingContent) ui.supportingTab == PlayerSupportingTab.Transcript else ui.showInlineTranscript,
            isChaptersLoading = model.state.isChaptersLoading,
            autoTranscriptState = model.state.autoTranscriptState,
            autoChaptersState = model.state.autoChaptersState
        ),
        library = SecondaryLibraryState(
            model.state.isLiked,
            model.isDownloaded,
            model.isDownloading,
            model.state.isCompleted
        ),
        colorScheme = model.colorScheme,
        selectionActions = fullPlayerSelectionActions(dependencies.playbackRepository),
        clickActions = fullPlayerClickActions(model, dependencies, ui, scope, inlineSupportingContent),
        controlModeState = ui.quickControlModeState
    )
}

internal fun fullPlayerSelectionActions(
    playbackRepository: PlaybackRepository
) = SecondarySelectionActions(
    onSpeedSelected = { speed ->
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction(
            "speed_change",
            value = speed.toString()
        )
        playbackRepository.setPlaybackSpeed(speed)
    },
    onSleepTimerSelected = { minutes ->
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction(
            "sleep_timer",
            value = minutes.toString()
        )
        playbackRepository.setSleepTimer(minutes)
    },
    onTrimSilenceChange = { enabled -> playbackRepository.setTrimSilence(enabled) },
    onUseAppSpeed = { playbackRepository.useAppSpeedForPlayingShow() }
)

internal fun fullPlayerClickActions(
    model: FullPlayerControlModel,
    dependencies: FullPlayerDependencies,
    ui: FullPlayerUiState,
    scope: CoroutineScope,
    inlineSupportingContent: Boolean = false,
) = SecondaryClickActions(
    onQueueClick = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("queue")
        if (inlineSupportingContent) ui.selectSupportingTab(PlayerSupportingTab.UpNext) else ui.showQueueSheet = true
    },
    onChaptersClick = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("chapters_sheet")
        if (inlineSupportingContent) ui.selectSupportingTab(PlayerSupportingTab.Chapters) else ui.showChaptersSheet = true
    },
    onTranscriptClick = {
        togglePlayerTranscript(model.state, ui, inlineSupportingContent)
    },
    onLikeClick = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("like")
        scope.launch { dependencies.playbackRepository.toggleLike() }
    },
    onDownloadClick = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("download")
        when (cx.aswin.boxlore.core.downloads.DownloadTogglePolicy.resolveAction(model.isDownloaded, model.isDownloading)) {
            cx.aswin.boxlore.core.downloads.DownloadToggleAction.CONFIRM_REMOVAL -> {
                ui.showRemoveDownloadDialog = true
            }
            cx.aswin.boxlore.core.downloads.DownloadToggleAction.CANCEL_DOWNLOAD -> {
                scope.launch { dependencies.downloadRepository.removeDownload(model.episode.id) }
            }
            cx.aswin.boxlore.core.downloads.DownloadToggleAction.START_DOWNLOAD -> {
                scope.launch { dependencies.downloadRepository.addDownload(model.episode, model.podcast) }
            }
        }
    },
    onMarkPlayedClick = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("mark_played")
        scope.launch {
            dependencies.playbackRepository.toggleCompletion(
                episode = model.episode,
                podcastId = model.podcast.id,
                podcastTitle = model.podcast.title,
                podcastImageUrl = model.podcast.imageUrl
            )
        }
    }
)

internal suspend fun toggleEpisodeDownload(
    model: FullPlayerControlModel,
    downloadRepository: cx.aswin.boxlore.core.downloads.DownloadRepository
) {
    when (cx.aswin.boxlore.core.downloads.DownloadTogglePolicy.resolveAction(model.isDownloaded, model.isDownloading)) {
        cx.aswin.boxlore.core.downloads.DownloadToggleAction.CONFIRM_REMOVAL,
        cx.aswin.boxlore.core.downloads.DownloadToggleAction.CANCEL_DOWNLOAD -> {
            downloadRepository.removeDownload(model.episode.id)
        }
        cx.aswin.boxlore.core.downloads.DownloadToggleAction.START_DOWNLOAD -> {
            downloadRepository.addDownload(model.episode, model.podcast)
        }
    }
}

@Composable
internal fun FullPlayerSupportingContent(
    state: PlayerState,
    episode: Episode,
    nextEpisode: Episode?,
    colorScheme: ColorScheme,
    playbackRepository: PlaybackRepository,
    actions: FullPlayerActions,
    ui: FullPlayerUiState
) {
    if (nextEpisode != null) {
        UpNextCard(
            queuedEpisodes = state.queue.drop(1),
            colorScheme = colorScheme,
            onOpenQueue = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("queue")
                ui.showQueueSheet = true
            },
            onPlayNext = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("skip_next_episode")
                playbackRepository.skipToNextEpisode()
            }
        )
        Spacer(modifier = Modifier.height(12.dp))
    }
    // Below Up next and in the player's own colours, so a card stays part of the page.
    MaterialTheme(colorScheme = colorScheme) { ServerCardSlot(ServerCardPlace.PLAYER, Modifier.padding(bottom = 12.dp)) }
    NotesPreviewCard(
        description = episode.description,
        colorScheme = colorScheme,
        onOpenEpisodeInfo = {
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("episode_info")
            actions.onCollapse()
            actions.onEpisodeInfoClick(episode)
        },
        expandedState = ui.notesExpandedState
    )
}

internal data class PlayerQueueSheetModel(
    val state: PlayerState,
    val podcast: Podcast,
    val colorScheme: ColorScheme
)

@OptIn(ExperimentalMaterial3Api::class)
internal data class PlayerQueueSheetResources(
    val scope: CoroutineScope,
    val snackbarHostState: SnackbarHostState,
    val sheetState: SheetState,
    val text: PlayerQueueText,
)

internal data class PlayerQueueSheetCallbacks(
    val onEnableSmartQueue: () -> Unit = {},
    val onAddSameShowEpisodes: () -> Unit = {},
    val onDismissSameShowBanner: () -> Unit = {},
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun PlayerQueueSheet(
    playbackRepository: PlaybackRepository,
    userPrefs: UserPreferencesRepository,
    model: PlayerQueueSheetModel,
    resources: PlayerQueueSheetResources,
    ui: FullPlayerUiState,
    actions: FullPlayerActions? = null,
) {
    TrackScreenView("player_queue")
    val sameShowQueueOnly by userPrefs.sameShowQueueOnlyStream
        .collectAsStateWithLifecycle(initialValue = false)
    ModalBottomSheet(
        onDismissRequest = { ui.showQueueSheet = false },
        sheetState = resources.sheetState,
        containerColor = model.colorScheme.surface,
        contentColor = model.colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = model.colorScheme.onSurfaceVariant) }
    ) {
        QueueSheetContent(
            queue = model.state.queue.drop(1),
            currentPodcast = model.podcast,
            colorScheme = model.colorScheme,
            smartQueueEnabled = !sameShowQueueOnly,
            sameShowContinuation = model.state.sameShowContinuation,
            lazyListState = rememberPlacedListState(ui.queuePlace),
            actions = queueSheetActions(
                playbackRepository = playbackRepository,
                podcast = model.podcast,
                resources = resources,
                ui = ui,
                actions = actions,
                callbacks = PlayerQueueSheetCallbacks(
                    onEnableSmartQueue = {
                        resources.scope.launch { userPrefs.setSameShowQueueOnly(false) }
                    },
                    onAddSameShowEpisodes = {
                        resources.scope.launch {
                            playbackRepository.addSameShowContinuationEpisodes()
                        }
                    },
                    onDismissSameShowBanner = {
                        playbackRepository.dismissSameShowContinuation()
                    },
                ),
            ),
        )
    }
}
internal fun queueSheetActions(
    playbackRepository: PlaybackRepository,
    podcast: Podcast,
    resources: PlayerQueueSheetResources,
    ui: FullPlayerUiState,
    actions: FullPlayerActions? = null,
    callbacks: PlayerQueueSheetCallbacks = PlayerQueueSheetCallbacks(),
) = QueueSheetActions(
    onPlayEpisode = { episode ->
        resources.scope.launch {
            val freshQueue = playbackRepository.playerState.value.queue
            val episodePodcast = resolveQueuePodcast(episode, podcast, resources.text.unknownShow)
            playbackRepository.playFromQueueIndex(episode.id, freshQueue, episodePodcast)
            ui.showQueueSheet = false
        }
    },
    onRemoveEpisode = { episode ->
        resources.scope.launch {
            handleQueueRemoval(playbackRepository, episode.id, resources.snackbarHostState, resources.text)
        }
    },
    onClose = { ui.showQueueSheet = false },
    onMove = { fromUi, toUi ->
        playbackRepository.moveQueueItem(
            cx.aswin.boxlore.core.playback.QueueMath.uiIndexToQueueIndex(fromUi),
            cx.aswin.boxlore.core.playback.QueueMath.uiIndexToQueueIndex(toUi)
        )
    },
    onDragEnd = { episodeId, fromUi, toUi ->
        resources.scope.launch {
            playbackRepository.persistQueueOrder(
                movedEpisodeId = episodeId,
                fromQueueIndex = cx.aswin.boxlore.core.playback.QueueMath.uiIndexToQueueIndex(fromUi),
                toQueueIndex = cx.aswin.boxlore.core.playback.QueueMath.uiIndexToQueueIndex(toUi)
            )
        }
    },
    onEnableSmartQueue = callbacks.onEnableSmartQueue,
    onAddSameShowEpisodes = callbacks.onAddSameShowEpisodes,
    onDismissSameShowBanner = callbacks.onDismissSameShowBanner,
    onEpisodeInfoClick = { episode ->
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("episode_info")
        ui.showQueueSheet = false
        actions?.onCollapse?.invoke()
        actions?.onEpisodeInfoClick?.invoke(episode)
    },
)

internal suspend fun handleQueueRemoval(
    playbackRepository: PlaybackRepository,
    episodeId: String,
    snackbarHostState: SnackbarHostState,
    text: PlayerQueueText,
) {
    val removed = playbackRepository.removeFromQueue(episodeId, deferSkipSignal = true) ?: return
    settleQueueRemoval(
        removed = removed,
        awaitUndo = {
            snackbarHostState.showSnackbar(
                message = text.removed,
                actionLabel = text.undo,
                duration = SnackbarDuration.Short
            ) == SnackbarResult.ActionPerformed
        },
        undo = { playbackRepository.undoQueueRemoval(it) },
        confirm = { playbackRepository.confirmQueueRemoval(it) },
    )
}

/**
 * Settles a removal exactly once: Undo restores it, anything else confirms it, including the message
 * being cancelled because the player moved to another layout, so the skip is never lost.
 */
internal suspend fun <T> settleQueueRemoval(
    removed: T,
    awaitUndo: suspend () -> Boolean,
    undo: suspend (T) -> Unit,
    confirm: (T) -> Unit,
) {
    var undone = false
    try {
        undone = awaitUndo()
    } finally {
        withContext(NonCancellable) { if (undone) undo(removed) else confirm(removed) }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun PlayerChaptersSheet(
    playbackRepository: PlaybackRepository,
    state: PlayerState,
    episode: Episode,
    positionFlow: Flow<Long>,
    colorScheme: ColorScheme,
    sheetState: SheetState,
    ui: FullPlayerUiState
) {
    TrackScreenView("player_chapters")
    ModalBottomSheet(
        onDismissRequest = { ui.showChaptersSheet = false },
        sheetState = sheetState,
        containerColor = colorScheme.surface,
        contentColor = colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colorScheme.onSurfaceVariant) }
    ) {
        ChaptersSheetContent(
            chapters = state.currentChapters,
            positionFlow = positionFlow,
            colorScheme = colorScheme,
            onSeek = { seekPosition ->
                cx.aswin.boxlore.core.analytics.AnalyticsHelper.setSeekSource("chapters_list")
                playbackRepository.seekTo(seekPosition)
                ui.showChaptersSheet = false
            },
            onClose = { ui.showChaptersSheet = false },
            chaptersUrl = episode.chaptersUrl,
            isChaptersLoading = state.isChaptersLoading
        )
    }
}
