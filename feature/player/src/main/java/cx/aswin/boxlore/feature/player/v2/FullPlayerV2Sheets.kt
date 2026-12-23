package cx.aswin.boxlore.feature.player.v2

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.RemoveDownloadConfirmationDialog
import cx.aswin.boxlore.core.designsystem.layout.boxloreFoldSafeViewport
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.pause
import cx.aswin.boxlore.core.playback.resume
import cx.aswin.boxlore.core.playback.setPlaybackSpeed
import cx.aswin.boxlore.core.playback.setSleepTimer
import cx.aswin.boxlore.core.playback.setTrimSilence
import cx.aswin.boxlore.core.playback.skipBackward
import cx.aswin.boxlore.core.playback.skipForward
import cx.aswin.boxlore.core.playback.useAppSpeedForPlayingShow
import cx.aswin.boxlore.feature.player.FullscreenTranscriptScreen
import cx.aswin.boxlore.feature.player.fitVisibleHeight
import cx.aswin.boxlore.feature.player.v2.logic.ResponsiveHeroLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun FullPlayerFullscreenOverlays(
    dependencies: FullPlayerDependencies,
    model: FullPlayerOverlayModel,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    ui: FullPlayerUiState
) {
    FullPlayerTranscriptOverlay(dependencies.playbackRepository, model, ui, display.visibleHeight)
    VideoFullscreenOverlay(
        content = VideoFullscreenContent(
            visible = display.isFullscreenVideo,
            episodeTitle = model.episode.title,
            isPlaying = model.state.isPlaying,
            durationMs = model.state.duration,
            seekBackwardSeconds = (model.state.seekBackwardMs / 1_000L).toInt(),
            seekForwardSeconds = (model.state.seekForwardMs / 1_000L).toInt(),
            positionFlow = model.positionFlow,
            controller = dependencies.playbackRepository.controller,
            visibleHeight = display.visibleHeight
        ),
        colorScheme = model.colorScheme,
        actions = VideoFullscreenActions(
            onExit = { actions.onFullscreenVideoChange(false) },
            onPlayPause = { togglePlayback(model.state, dependencies.playbackRepository) },
            onReplay = dependencies.playbackRepository::skipBackward,
            onForward = dependencies.playbackRepository::skipForward,
            onSeek = dependencies.playbackRepository::seekTo
        )
    )
}

@Composable
internal fun FullPlayerTranscriptOverlay(
    playbackRepository: PlaybackRepository,
    model: FullPlayerOverlayModel,
    ui: FullPlayerUiState,
    visibleHeight: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
) {
    val fullscreenRequest = LocalPlayerFullscreenRequest.current
    val tabletop = cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout.current.tabletopFold != null
    AnimatedVisibility(
        visible = ui.showFullscreenTranscript,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it })
    ) {
        FullscreenTranscriptScreen(
            transcript = model.state.currentTranscript,
            positionFlow = model.positionFlow,
            isPlaying = model.state.isPlaying,
            isLoading = model.state.isLoading,
            durationMs = model.state.duration,
            seekBackwardMs = model.state.seekBackwardMs,
            seekForwardMs = model.state.seekForwardMs,
            colorScheme = model.colorScheme,
            isSyncEnabled = ui.isSyncEnabled,
            onSyncEnabledChange = { ui.isSyncEnabled = it },
            onSeek = { seekPosition ->
                cx.aswin.boxlore.core.analytics.AnalyticsHelper.setSeekSource("transcript_tap")
                playbackRepository.seekTo(seekPosition)
            },
            onPlayPause = { togglePlayback(model.state, playbackRepository) },
            onClose = {
                ui.showFullscreenTranscript = false
                fullscreenRequest?.invoke(PlayerFullscreenOverlay.Transcript, false)
            },
            // The sheet can be taller than the screen; keep the controls in view, then away from a fold.
            // Half-open on a table the screen splits itself around the hinge instead of using one half.
            modifier = Modifier.fitVisibleHeight(visibleHeight).let { fitted -> if (tabletop) fitted else fitted.boxloreFoldSafeViewport() },
            transcriptUrl = model.episode.transcriptUrl
        )
    }
}

internal fun togglePlayback(state: PlayerState, playbackRepository: PlaybackRepository) {
    if (state.isPlaying) playbackRepository.pause() else playbackRepository.resume()
}

@OptIn(ExperimentalMaterial3Api::class)
internal data class FullPlayerModalResources(
    val scope: CoroutineScope,
    val snackbarHostState: SnackbarHostState,
    val queueSheetState: SheetState,
    val chaptersSheetState: SheetState,
    val context: android.content.Context
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun FullPlayerModalSheets(
    dependencies: FullPlayerDependencies,
    model: FullPlayerModalModel,
    ui: FullPlayerUiState,
    resources: FullPlayerModalResources,
    actions: FullPlayerActions? = null,
) {
    val usesTabletLayout = cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout.current.usesTabletLayout
    if (ui.showQueueSheet && !usesTabletLayout) {
        PlayerQueueSheet(
            playbackRepository = dependencies.playbackRepository,
            userPrefs = dependencies.userPrefs,
            model = PlayerQueueSheetModel(model.state, model.podcast, model.colorScheme),
            resources = PlayerQueueSheetResources(
                resources.scope,
                resources.snackbarHostState,
                resources.queueSheetState,
                playerQueueText(),
            ),
            ui = ui,
            actions = actions,
        )
    }
    if (ui.showChaptersSheet && !usesTabletLayout) {
        PlayerChaptersSheet(
            playbackRepository = dependencies.playbackRepository,
            state = model.state,
            episode = model.episode,
            positionFlow = model.positionFlow,
            colorScheme = model.colorScheme,
            sheetState = resources.chaptersSheetState,
            ui = ui
        )
    }
    if (ui.showSpeedSheet && !model.hasStyleTools) {
        PlayerSpeedSheet(dependencies.playbackRepository, model, ui)
    }
    if (ui.showSleepSheet && !model.hasStyleTools) {
        PlayerSleepSheet(dependencies.playbackRepository, model, ui)
    }
    if (ui.showShareSheet) {
        PlayerShareSheet(model, ui, resources.context)
    }
    if (ui.showRemoveDownloadDialog) {
        RemoveDownloadConfirmationDialog(
            episodeTitle = model.episode.title,
            onConfirm = {
                ui.showRemoveDownloadDialog = false
                resources.scope.launch {
                    dependencies.downloadRepository.removeDownload(model.episode.id)
                }
            },
            onDismiss = { ui.showRemoveDownloadDialog = false },
        )
    }
}

@Composable
internal fun PlayerSpeedSheet(
    playbackRepository: PlaybackRepository,
    model: FullPlayerModalModel,
    ui: FullPlayerUiState
) {
    TrackScreenView("player_speed")
    SpeedSheet(
        currentSpeed = model.state.playbackSpeed,
        colorScheme = model.colorScheme,
        onSpeedSelected = { speed ->
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction(
                "speed_change",
                value = speed.toString()
            )
            playbackRepository.setPlaybackSpeed(speed)
            ui.showSpeedSheet = false
        },
        onDismiss = { ui.showSpeedSheet = false },
        audio = PlayerSpeedAudio.from(model.state),
        onUseAppSpeed = { playbackRepository.useAppSpeedForPlayingShow() },
        onTrimSilenceChange = { enabled -> playbackRepository.setTrimSilence(enabled) }
    )
}

@Composable
internal fun PlayerSleepSheet(
    playbackRepository: PlaybackRepository,
    model: FullPlayerModalModel,
    ui: FullPlayerUiState
) {
    TrackScreenView("player_sleep_timer")
    SleepSheet(
        sleepTimerEnd = model.state.sleepTimerEnd,
        colorScheme = model.colorScheme,
        onDurationSelected = { minutes ->
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction(
                "sleep_timer",
                value = minutes.toString()
            )
            playbackRepository.setSleepTimer(minutes)
            ui.showSleepSheet = false
        },
        onDismiss = { ui.showSleepSheet = false },
        presetMinutes = model.state.sleepTimerPresetMinutes,
        sleepAtEndOfEpisode = model.state.sleepAtEndOfEpisode
    )
}

@Composable
internal fun PlayerShareSheet(
    model: FullPlayerModalModel,
    ui: FullPlayerUiState,
    context: android.content.Context
) {
    TrackScreenView("player_share")
    val currentPosition by model.positionFlow.collectAsStateWithLifecycle(initialValue = 0L)
    cx.aswin.boxlore.core.designsystem.components.ShareBottomSheet(
        id = model.episode.id,
        type = "episode",
        title = model.episode.title,
        subtitle = model.podcast.title,
        imageUrl = model.episode.imageUrl ?: model.podcast.imageUrl,
        onDismissRequest = { ui.showShareSheet = false },
        durationMs = model.episode.duration * 1000L,
        currentPositionMs = currentPosition,
        showTimestampOption = true,
        episode = model.episode,
        onShare = { _, _, timestamp, target ->
            cx.aswin.boxlore.core.designsystem.share.ShareManager.shareEpisode(
                context = context,
                episode = model.episode,
                podcastTitle = model.podcast.title,
                timestampMs = timestamp,
                target = target
            )
        }
    )
}

internal data class FullPlayerBodyModel(
    val state: PlayerState,
    val episode: Episode,
    val podcast: Podcast,
    val nextEpisode: Episode?,
    val isVideo: Boolean,
    val isVideoPodcast: Boolean,
    val download: FullPlayerDownloadState
)

internal data class FullPlayerBodyResources(
    val scope: CoroutineScope,
    val snackbarHostState: SnackbarHostState,
    val statusBarPadding: Dp,
    val navBarPadding: Dp,
    val modifier: Modifier
)

internal data class FullPlayerScrollResources(
    val scope: CoroutineScope,
    val layout: ResponsiveHeroLayout
)
