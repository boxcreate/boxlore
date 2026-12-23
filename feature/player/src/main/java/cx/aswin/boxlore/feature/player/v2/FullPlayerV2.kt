package cx.aswin.boxlore.feature.player.v2

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreConfigurationWindowSize
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreIsShortPane
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneBottomInset
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneTopInset
import cx.aswin.boxlore.core.designsystem.servercards.LocalServerCardSnackbarHost
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.playback.CastMediaEligibility
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.setOutputVolume
import cx.aswin.boxlore.core.playback.skipBackward
import cx.aswin.boxlore.core.playback.skipForward
import cx.aswin.boxlore.core.playback.skipToNextEpisode
import cx.aswin.boxlore.core.playback.stopCasting
import cx.aswin.boxlore.feature.player.ListPlace
import cx.aswin.boxlore.feature.player.ListSpot
import cx.aswin.boxlore.feature.player.LocalTranscriptLook
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.TranscriptLook
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import cx.aswin.boxlore.feature.player.v2.logic.PlayerMetadataStylingLogic
import cx.aswin.boxlore.feature.player.v2.logic.calculateResponsiveHeroLayout
import cx.aswin.boxlore.feature.player.v2.logic.castHeroDimensions
import cx.aswin.boxlore.feature.player.v2.logic.expressivePlayerLook
import cx.aswin.boxlore.feature.player.v2.logic.sidewaysHeroSize
import cx.aswin.boxlore.feature.player.v2.logic.useMinimalPlayer
import cx.aswin.boxlore.feature.player.v2.logic.usesSidewaysPhoneColumns
import cx.aswin.boxlore.feature.player.v2.logic.usesTightSidewaysControls
import cx.aswin.boxlore.feature.player.v2.styles.FoldedSurfaceEffect
import cx.aswin.boxlore.feature.player.v2.styles.PhonePlayerStyle
import cx.aswin.boxlore.feature.player.v2.styles.PlayerStyleHooks
import cx.aswin.boxlore.feature.player.v2.styles.PlayerStyleSheets
import cx.aswin.boxlore.feature.player.v2.styles.PlayerStyleSource
import cx.aswin.boxlore.feature.player.v2.styles.StackQueuePlace
import cx.aswin.boxlore.feature.player.v2.styles.playerStyleBindings
import cx.aswin.boxlore.feature.player.v2.styles.rememberExpressivePlayerColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * v2 full player: immersive artwork-tinted canvas, wavy seekbar, expressive control
 * deck, and below-the-fold Up Next + Show Notes cards.
 */
data class FullPlayerDependencies(
    val playbackRepository: PlaybackRepository,
    val downloadRepository: cx.aswin.boxlore.core.downloads.DownloadRepository,
    val userPrefs: cx.aswin.boxlore.core.prefs.UserPreferencesRepository,
)

/**
 * How the full player is shown. [visibleHeight] is the part of its container on screen; the container
 * itself runs past the screen's foot, so full-screen overlays such as the transcript fit this height.
 */
data class FullPlayerDisplay(
    val colorScheme: ColorScheme,
    val isFullscreenVideo: Boolean,
    val sheetNestedScrollConnection: NestedScrollConnection,
    val isExpanded: Boolean,
    val showSwipeMinimizeTip: Boolean = false,
    val visibleHeight: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
    val isContextPane: Boolean = false,
)

data class FullPlayerActions(
    val onFullscreenVideoChange: (Boolean) -> Unit,
    val onCollapse: () -> Unit,
    val onEpisodeInfoClick: (Episode) -> Unit,
    val onPodcastInfoClick: (Podcast) -> Unit,
    val onSwipeMinimizeTipDismissed: () -> Unit = {},
    val onOpenImmersivePlayer: (() -> Unit)? = null,
    val onDockPlayer: (() -> Unit)? = null,
)

@Stable
internal class FullPlayerUiState {
    var showQueueSheet by mutableStateOf(false)
    var showChaptersSheet by mutableStateOf(false)
    var showSpeedSheet by mutableStateOf(false)
    var showSleepSheet by mutableStateOf(false)
    var showShareSheet by mutableStateOf(false)
    var showFullscreenTranscript by mutableStateOf(false)
    var showInlineTranscript by mutableStateOf(false)
    var isSyncEnabled by mutableStateOf(true)
    var isAudioOnly by mutableStateOf(false)
    var showRemoveDownloadDialog by mutableStateOf(false)
    var supportingTab by mutableStateOf(PlayerSupportingTab.UpNext)
    var supportingContentUsesTablet by mutableStateOf(false)
    var restoreSupportingContentOnCompact by mutableStateOf(false)

    /** The quick-action tray's open panel, kept when the player moves between phone and tablet layouts. */
    val quickControlModeState = mutableStateOf(QuickControlMode.ACTIONS)
    var quickControlMode by quickControlModeState

    /** Whether the Cast hero shows receiver controls, and the route it last followed ([castRouteRemote]). */
    var showCastControls by mutableStateOf(false)
    var castRouteRemote by mutableStateOf(false)
    val notesExpandedState = mutableStateOf(false)
    var notesExpanded by notesExpandedState

    /** The seekbar's end label shows the total length instead of the time left. */
    val showTotalDurationState = mutableStateOf(false)
    var showTotalDuration by showTotalDurationState

    /** The expressive players' own surfaces: all tools, the notes, the Cast controls and Stack's open queue. */
    var showToolsSheet by mutableStateOf(false)
    var showNotesSheet by mutableStateOf(false)
    var showCastSheet by mutableStateOf(false)
    var stackQueueOpen by mutableStateOf(false)

    /** Where Stack's layout on screen keeps its queue; each layout reports its own. */
    var stackQueuePlace by mutableStateOf(StackQueuePlace.Page)

    /** How far the queue and the transcript were read, whichever layout shows them. */
    val queuePlace = ListPlace()
    val transcriptPlace = ListPlace()

    /**
     * Stack's queue is open, or is as soon as what another layout left open has moved here: drawn open
     * from the first frame, it neither opens again nor loses its place.
     */
    val opensStackQueue: Boolean
        get() {
            val leavesTab = supportingContentUsesTablet && restoreSupportingContentOnCompact && supportingTab == PlayerSupportingTab.UpNext
            return stackQueueOpen || showQueueSheet || leavesTab
        }

    /** Some layout shows the queue: as a sheet, in or beside Stack's page, or as a tablet's tab. */
    val showsQueue: Boolean
        get() {
            val onTab = supportingContentUsesTablet && supportingTab == PlayerSupportingTab.UpNext
            return showQueueSheet || stackQueueOpen || onTab || stackQueuePlace == StackQueuePlace.Beside
        }

    /** The notes were an open sheet before a tablet layout moved them to its tab, so a phone layout opens them again. */
    var notesSheetMoved by mutableStateOf(false)

    /** Carries the Cast toggle into the next episode's state, so the listener's choice and route stay as they were. */
    fun inheritCastToggle(previous: FullPlayerUiState) {
        showCastControls = previous.showCastControls
        castRouteRemote = previous.castRouteRemote
    }

    /** Follows a Cast connect or disconnect once; a layout change with the same route keeps the listener's toggle. */
    fun followCastRoute(isRemote: Boolean): Boolean {
        if (isRemote == castRouteRemote) return false
        castRouteRemote = isRemote
        showCastControls = isRemote
        return true
    }

    fun selectSupportingTab(tab: PlayerSupportingTab, restoreOnCompact: Boolean = true) {
        supportingTab = tab
        restoreSupportingContentOnCompact = restoreOnCompact
    }

    /**
     * Moves what a folded, turned or resized window left open to the place [look] has for it: only
     * Headline shows the transcript in its page, and only Stack its queue, where that has room.
     */
    fun settleSurfaces(look: PlayerLook) {
        if (look != PlayerLook.HEADLINE && showInlineTranscript) {
            showInlineTranscript = false
            showFullscreenTranscript = true
        }
        if (look == PlayerLook.STACK) {
            val open = showQueueSheet || stackQueueOpen
            showQueueSheet = open && stackQueuePlace == StackQueuePlace.Sheet
            stackQueueOpen = open && stackQueuePlace != StackQueuePlace.Sheet
        } else {
            stackQueueOpen = false
        }
    }

    fun updateSupportingContent(tablet: Boolean) {
        when {
            tablet -> moveToTablet()
            supportingContentUsesTablet -> returnToPhone()
        }
        supportingContentUsesTablet = tablet
    }

    /** What is open becomes the supporting panel's tab. */
    private fun moveToTablet() {
        if (showNotesSheet) notesSheetMoved = true
        val openSurface = when {
            showInlineTranscript -> PlayerSupportingTab.Transcript
            showChaptersSheet -> PlayerSupportingTab.Chapters
            showNotesSheet -> PlayerSupportingTab.Notes
            showQueueSheet || stackQueueOpen -> PlayerSupportingTab.UpNext
            else -> null
        }
        openSurface?.let { selectSupportingTab(it) }
        showInlineTranscript = false
        showChaptersSheet = false
        showQueueSheet = false
        showNotesSheet = false
        stackQueueOpen = false
    }

    private fun returnToPhone() {
        val opens = supportingTab.takeIf { restoreSupportingContentOnCompact }
        showInlineTranscript = opens == PlayerSupportingTab.Transcript
        showChaptersSheet = opens == PlayerSupportingTab.Chapters
        showQueueSheet = opens == PlayerSupportingTab.UpNext
        showNotesSheet = opens == PlayerSupportingTab.Notes && notesSheetMoved
        notesSheetMoved = false
        restoreSupportingContentOnCompact = false
    }
}

/** Hands the Cast toggle from one episode's state to the next while this player stays on screen. */
private class CastToggleHandOff {
    private var episodeId: String? = null
    private var ui: FullPlayerUiState? = null

    fun carry(id: String, next: FullPlayerUiState) {
        val previous = ui
        if (previous != null && previous !== next && episodeId != id) next.inheritCastToggle(previous)
        episodeId = id
        ui = next
    }
}

internal val FullPlayerUiStateSaver =
    listSaver<FullPlayerUiState, Any>(
        save = { state ->
            listOf(
                state.showQueueSheet,
                state.showChaptersSheet,
                state.showSpeedSheet,
                state.showSleepSheet,
                state.showShareSheet,
                state.showFullscreenTranscript,
                state.showInlineTranscript,
                state.isSyncEnabled,
                state.isAudioOnly,
                state.showRemoveDownloadDialog,
                state.supportingTab == PlayerSupportingTab.Chapters,
                state.supportingTab == PlayerSupportingTab.Transcript,
                state.supportingTab == PlayerSupportingTab.Notes,
                state.supportingContentUsesTablet,
                state.restoreSupportingContentOnCompact,
                // Appended later; lists saved before them restore with defaults.
                state.quickControlMode == QuickControlMode.SPEED,
                state.quickControlMode == QuickControlMode.SLEEP,
                state.showCastControls,
                state.castRouteRemote,
                state.notesExpanded,
                state.showTotalDuration,
                state.showToolsSheet,
                state.showNotesSheet,
                state.showCastSheet,
                state.stackQueueOpen,
                state.notesSheetMoved,
            ) + listOf(state.queuePlace.spot, state.transcriptPlace.spot).flatMap { listOf(it.row.toFloat(), it.share) }
        },
        restore = { saved ->
            val values = saved.filterIsInstance<Boolean>()
            val spots = saved.filterIsInstance<Float>().chunked(2) { (row, share) -> ListSpot(row.toInt(), share) }
            FullPlayerUiState().apply {
                spots.getOrNull(0)?.let(queuePlace::moveTo)
                spots.getOrNull(1)?.let(transcriptPlace::moveTo)
                showQueueSheet = values.getOrElse(0) { false }
                showChaptersSheet = values.getOrElse(1) { false }
                showSpeedSheet = values.getOrElse(2) { false }
                showSleepSheet = values.getOrElse(3) { false }
                showShareSheet = values.getOrElse(4) { false }
                showFullscreenTranscript = values.getOrElse(5) { false }
                showInlineTranscript = values.getOrElse(6) { false }
                isSyncEnabled = values.getOrElse(7) { true }
                isAudioOnly = values.getOrElse(8) { false }
                showRemoveDownloadDialog = values.getOrElse(9) { false }
                supportingTab = when {
                    values.getOrElse(10) { false } -> PlayerSupportingTab.Chapters
                    values.getOrElse(11) { false } -> PlayerSupportingTab.Transcript
                    values.getOrElse(12) { false } -> PlayerSupportingTab.Notes
                    else -> PlayerSupportingTab.UpNext
                }
                supportingContentUsesTablet = values.getOrElse(13) { false }
                restoreSupportingContentOnCompact = values.getOrElse(14) { false }
                quickControlMode = when {
                    values.getOrElse(15) { false } -> QuickControlMode.SPEED
                    values.getOrElse(16) { false } -> QuickControlMode.SLEEP
                    else -> QuickControlMode.ACTIONS
                }
                showCastControls = values.getOrElse(17) { false }
                castRouteRemote = values.getOrElse(18) { false }
                notesExpanded = values.getOrElse(19) { false }
                showTotalDuration = values.getOrElse(20) { false }
                showToolsSheet = values.getOrElse(21) { false }
                showNotesSheet = values.getOrElse(22) { false }
                showCastSheet = values.getOrElse(23) { false }
                stackQueueOpen = values.getOrElse(24) { false }
                notesSheetMoved = values.getOrElse(25) { false }
            }
        },
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerV2(
    dependencies: FullPlayerDependencies,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    modifier: Modifier = Modifier,
) {
    val playbackRepository = dependencies.playbackRepository
    val downloadRepository = dependencies.downloadRepository
    // Position ticks are split into separate flows so only the seekbar recomposes per tick.
    val state by remember(playbackRepository) {
        playbackRepository.playerState
            .map { it.copy(position = 0, bufferedPosition = 0) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = rememberInitialPlayerState(playbackRepository))

    val positionFlow =
        remember(playbackRepository) {
            playbackRepository.playerState.map { it.position }.distinctUntilChanged()
        }
    val bufferedPositionFlow =
        remember(playbackRepository) {
            playbackRepository.playerState.map { it.bufferedPosition }.distinctUntilChanged()
        }

    val episode = state.currentEpisode ?: return
    val podcast = state.currentPodcast ?: return
    val nextEpisode = state.queue.drop(1).firstOrNull()

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val window = (context as? android.app.Activity)?.window

    // Measured from the pane the player is in, so insets the shell already reserves are not added twice.
    val statusBarPadding = boxlorePaneTopInset()
    val navBarPadding = boxlorePaneBottomInset()

    val localUi = rememberSaveable(episode.id, saver = FullPlayerUiStateSaver) { FullPlayerUiState() }
    val castToggleHandOff = remember { CastToggleHandOff() }
    val ui = (LocalPlayerPresentationStore.current?.uiFor(episode.id, localUi) ?: localUi).also { castToggleHandOff.carry(episode.id, it) }
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    val fullscreenRequest = LocalPlayerFullscreenRequest.current.takeIf { tablet }
    val playerActions = actions.withFullscreen(fullscreenRequest)
    SideEffect { ui.updateSupportingContent(tablet) }
    ClosedQueuePlaceEffect(ui)

    val queueSnackbarHostState = remember { SnackbarHostState() }
    val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val chaptersSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isVideoPodcast = episode.enclosureType?.startsWith("video/") == true
    val isVideo = isVideoPodcast && !ui.isAudioOnly && !state.playbackRoute.isRemote

    val isDownloaded by remember(episode.id) { downloadRepository.isDownloaded(episode.id) }
        .collectAsStateWithLifecycle(initialValue = false)
    val isDownloading by remember(episode.id) { downloadRepository.isDownloading(episode.id) }
        .collectAsStateWithLifecycle(initialValue = false)

    TranscriptBackEffects(ui, state.currentTranscript.isEmpty(), fullscreenRequest)

    val resolvedDark = LocalEffectiveDarkTheme.current
    val styleName by dependencies.userPrefs.fullPlayerStyleStream.collectAsStateWithLifecycle(
        initialValue = dependencies.userPrefs.cachedFullPlayerStyle,
    )
    val look = expressivePlayerLook(styleName, isVideoPodcast)
    // The look's own colours reach its sheets and full-screen transcript too.
    val shown = if (look == null) display else display.copy(colorScheme = rememberExpressivePlayerColors(display.colorScheme, episode, podcast, resolvedDark))
    val colorScheme = shown.colorScheme
    val strongPage = look == PlayerLook.HEADLINE && display.isExpanded && !ui.showFullscreenTranscript
    PlayerSystemBars(window.takeUnless { display.isContextPane }, resolvedDark, strongPage)

    // One Cast picker above the phone and tablet layouts, so its sheet and Android 17's permission
    // answer survive a fold, unfold or resize that swaps the layout.
    val castPicker = rememberCastPickerState()
    // A server card hidden in the player offers Undo in the player's own snackbar.
    val transcriptLook = remember(ui) { TranscriptLook(place = ui.transcriptPlace) }
    CompositionLocalProvider(
        LocalCastPicker provides castPicker,
        LocalServerCardSnackbarHost provides queueSnackbarHostState,
        LocalTranscriptLook provides transcriptLook,
    ) {
        val queueResources = PlayerQueueSheetResources(scope, queueSnackbarHostState, queueSheetState, playerQueueText())
        val expressive = look?.let {
            val source = PlayerStyleSource(state, episode, podcast, FullPlayerDownloadState(isDownloaded, isDownloading), PlayerProgressFlows(positionFlow, bufferedPositionFlow))
            playerStyleBindings(it, source, PlayerStyleHooks(dependencies, shown, playerActions, ui, queueResources, tablet), resolvedDark)
        }
        val body = FullPlayerBodyModel(state, episode, podcast, nextEpisode, isVideo, isVideoPodcast, FullPlayerDownloadState(isDownloaded, isDownloading))
        val flows = FullPlayerFlows(positionFlow, bufferedPositionFlow)
        val resources = PlayerBodyResources(
            FullPlayerBodyResources(scope, queueSnackbarHostState, statusBarPadding, navBarPadding, modifier),
            queueResources,
            minimalPlayerActions(dependencies, state, ui, playerActions),
            useMinimalPlayer(styleName, isVideoPodcast),
            expressive,
        )
        if (tablet) {
            TabletFullPlayerBody(body, dependencies, shown, playerActions, flows, ui, resources)
        } else {
            PhoneFullPlayerBody(body, dependencies, display, playerActions, flows, ui, resources)
        }
        expressive?.let { PlayerStyleSheets(it, PlayerStyleHooks(dependencies, shown, playerActions, ui, queueResources, tablet)) }
    }

    // ------------------------------------------------------------------
    // Sheets
    // ------------------------------------------------------------------

    MaterialTheme(colorScheme = colorScheme) {
        CastPickerSheetHost(castPicker, isCasting = state.playbackRoute.isRemote)
    }

    FullPlayerModalSheets(
        dependencies = dependencies,
        model =
        FullPlayerModalModel(
            state,
            episode,
            podcast,
            colorScheme,
            positionFlow,
            hasStyleTools = look != null,
        ),
        ui = ui,
        resources =
        FullPlayerModalResources(
            scope,
            queueSnackbarHostState,
            queueSheetState,
            chaptersSheetState,
            context,
        ),
        actions = playerActions,
    )

    // ------------------------------------------------------------------
    // Fullscreen transcript overlay
    // ------------------------------------------------------------------

    FullPlayerFullscreenOverlays(
        dependencies = dependencies,
        model = FullPlayerOverlayModel(state, episode, colorScheme, positionFlow),
        display = display,
        actions = playerActions,
        ui = ui,
    )
}

private fun minimalPlayerActions(
    dependencies: FullPlayerDependencies,
    state: PlayerState,
    ui: FullPlayerUiState,
    actions: FullPlayerActions,
) = MinimalPlayerActions(
    onPlayPause = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("play_pause")
        togglePlayback(state, dependencies.playbackRepository)
    },
    onReplay = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("previous")
        dependencies.playbackRepository.skipBackward()
    },
    onForward = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("next")
        dependencies.playbackRepository.skipForward()
    },
    onSleep = { ui.showSleepSheet = true },
    onSpeed = { ui.showSpeedSheet = true },
    onQueue = { ui.showQueueSheet = true },
    onSeek = {
        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("seek")
        dependencies.playbackRepository.seekTo(it)
    },
    onCollapse = actions.onCollapse,
    onPodcastInfo = {
        state.currentPodcast?.let {
            actions.onCollapse()
            actions.onPodcastInfoClick(it)
        }
    },
)

/** The phone's player: an expressive look, bunpod, or Standard. */
@Composable
private fun PhoneFullPlayerBody(
    model: FullPlayerBodyModel,
    dependencies: FullPlayerDependencies,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    flows: FullPlayerFlows,
    ui: FullPlayerUiState,
    resources: PlayerBodyResources,
) {
    val body = resources.body
    val style = resources.style
    if (style == null && !resources.minimal) {
        FullPlayerBody(model, dependencies, display, actions, flows, ui, body)
        return
    }
    if (style != null) {
        BackHandler(enabled = ui.stackQueueOpen && ui.stackQueuePlace == StackQueuePlace.Page && display.isExpanded) { ui.stackQueueOpen = false }
        FoldedSurfaceEffect(style.look, ui)
        PhonePlayerStyle(style, display.sheetNestedScrollConnection, body.modifier) { ServerCardSlot(ServerCardPlace.PLAYER, Modifier.padding(vertical = 12.dp)) }
    } else {
        MinimalPlayerContent(model.state, display, PlayerProgressFlows(flows.position, flows.bufferedPosition), resources.minimalActions, body.modifier)
    }
    PlayerSnackbarHost(body.snackbarHostState, display.visibleHeight, body.navBarPadding)
}

/**
 * Dark system bar icons on light pages and light ones on dark pages. Headline's page is the cover's
 * strong colour, so its icons are light in both themes while it is open ([strongPage]).
 */
@Composable
private fun PlayerSystemBars(window: android.view.Window?, dark: Boolean, strongPage: Boolean) {
    fun apply(lightIcons: Boolean) {
        val win = window ?: return
        val controller = androidx.core.view.WindowCompat.getInsetsController(win, win.decorView)
        controller.isAppearanceLightStatusBars = !lightIcons
        controller.isAppearanceLightNavigationBars = !lightIcons
    }
    SideEffect { apply(dark || strongPage) }
    DisposableEffect(window, dark, strongPage) {
        onDispose { if (strongPage) apply(dark) }
    }
}

internal data class FullPlayerDownloadState(
    val isDownloaded: Boolean,
    val isDownloading: Boolean,
)

internal data class FullPlayerModalModel(
    val state: PlayerState,
    val episode: Episode,
    val podcast: Podcast,
    val colorScheme: ColorScheme,
    val positionFlow: Flow<Long>,
    /** An expressive look opens speed and the sleep timer in its own tools sheet. */
    val hasStyleTools: Boolean = false,
)

internal data class FullPlayerOverlayModel(
    val state: PlayerState,
    val episode: Episode,
    val colorScheme: ColorScheme,
    val positionFlow: Flow<Long>,
)

@Composable
private fun FullPlayerBody(
    model: FullPlayerBodyModel,
    dependencies: FullPlayerDependencies,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    flows: FullPlayerFlows,
    ui: FullPlayerUiState,
    resources: FullPlayerBodyResources,
) {
    // Both arrangements keep their own scroll position here, so turning the phone and back returns to it.
    val uprightScroll = rememberScrollState()
    val sidewaysScroll = rememberScrollState()
    // The sideways start column (cover, title, show) too: it leaves composition while the phone is upright.
    val sidewaysStartScroll = rememberScrollState()
    // Reset scroll when collapsing so reopen always starts at the top.
    LaunchedEffect(display.isExpanded) {
        if (!display.isExpanded) {
            uprightScroll.scrollTo(0)
            sidewaysScroll.scrollTo(0)
            sidewaysStartScroll.scrollTo(0)
        }
    }
    // One hero for both arrangements, so the inline transcript keeps its place when the phone turns.
    val hero = remember { movableContentOf { heroModel: FullPlayerHeroModel, bindings: FullPlayerHeroBindings -> FullPlayerHeroSection(heroModel, bindings) } }
    Box(
        modifier =
        resources.modifier
            .fillMaxSize()
            .playerCanvas(display.colorScheme),
    ) {
        val windowSize = boxloreConfigurationWindowSize()
        val screenWidth = windowSize.width
        val screenHeight = windowSize.height
        val finalMaxHeight = screenHeight - resources.statusBarPadding - resources.navBarPadding
        val sideways = usesSidewaysPhoneColumns(screenWidth.value, screenHeight.value, LocalBoxloreWindowLayout.current.usesTabletLayout, boxloreIsShortPane())
        val tight = sideways && usesTightSidewaysControls(finalMaxHeight)

        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(top = resources.statusBarPadding, bottom = resources.navBarPadding)
                // Sideways phones: Share, Cast and the controls stay clear of side system buttons and cutouts.
                .boxloreHorizontalSafePadding(),
        ) {
            PlayerTopBar(
                colorScheme = display.colorScheme,
                showSwipeMinimizeTip = display.showSwipeMinimizeTip,
                isExpanded = display.isExpanded,
                isCasting = model.state.playbackRoute.isRemote,
                canCast = CastMediaEligibility.isCastable(model.episode.audioUrl),
                actions =
                PlayerTopBarActions(
                    onSwipeMinimizeTipDismissed = actions.onSwipeMinimizeTipDismissed,
                    onCollapse = {
                        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator
                            .logAction("collapsed")
                        actions.onCollapse()
                    },
                    onShare = { ui.showShareSheet = true },
                ),
                tight = tight,
            )
            Box(
                modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(display.sheetNestedScrollConnection),
            ) {
                val layoutValues = calculateResponsiveHeroLayout(screenWidth, finalMaxHeight, model.isVideo)
                val scrollResources = FullPlayerScrollResources(resources.scope, layoutValues)
                val parts = FullPlayerBodyParts(dependencies, display, actions, flows, ui, hero)
                if (sideways) {
                    FullPlayerSidewaysContent(model, parts, scrollResources, sidewaysScroll, sidewaysStartScroll, tight)
                } else {
                    FullPlayerScrollableContent(model, parts, scrollResources, uprightScroll)
                }
            }
        }
        PlayerSnackbarHost(resources.snackbarHostState, display.visibleHeight, resources.navBarPadding)
    }
}

/** What both phone arrangements draw with, including the [hero] that moves between them. */
private data class FullPlayerBodyParts(
    val dependencies: FullPlayerDependencies,
    val display: FullPlayerDisplay,
    val actions: FullPlayerActions,
    val flows: FullPlayerFlows,
    val ui: FullPlayerUiState,
    val hero: @Composable (FullPlayerHeroModel, FullPlayerHeroBindings) -> Unit,
) {
    fun bindings(isCompact: Boolean) = FullPlayerHeroBindings(flows.position, dependencies.playbackRepository, display, actions, ui, isCompact)
}

@Composable
private fun FullPlayerScrollableContent(
    model: FullPlayerBodyModel,
    parts: FullPlayerBodyParts,
    resources: FullPlayerScrollResources,
    scrollState: ScrollState,
) {
    val display = parts.display
    val ui = parts.ui
    Column(
        modifier =
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(resources.layout.topSpacing))
        parts.hero(
            FullPlayerHeroModel(
                state = model.state,
                episode = model.episode,
                podcast = model.podcast,
                nextEpisode = model.nextEpisode,
                isVideo = model.isVideo,
                dimensions = resources.layout.dimensions,
            ),
            parts.bindings(resources.layout.isCompact),
        )
        val (metadataTopSpacing, metadataBottomSpacing) =
            PlayerMetadataStylingLogic.resolveMetadataSpacing(
                isTranscriptMode = ui.showInlineTranscript,
                isCompact = resources.layout.isCompact,
            )
        Spacer(modifier = Modifier.height(metadataTopSpacing))
        PlayerMetadata(
            episode = model.episode,
            podcast = model.podcast,
            colorScheme = display.colorScheme,
            actions = parts.actions,
            isTranscriptMode = ui.showInlineTranscript,
        )
        Spacer(modifier = Modifier.height(metadataBottomSpacing))
        FullPlayerControls(
            model =
            FullPlayerControlModel(
                state = model.state,
                episode = model.episode,
                podcast = model.podcast,
                colorScheme = display.colorScheme,
                isDownloaded = model.download.isDownloaded,
                isDownloading = model.download.isDownloading,
                isCompact = resources.layout.isCompact,
            ),
            dependencies = parts.dependencies,
            flows = parts.flows,
            ui = ui,
            scope = resources.scope,
        )
        Spacer(modifier = Modifier.height(if (resources.layout.isCompact) 14.dp else 20.dp))
        FullPlayerSupportingContent(
            state = model.state,
            episode = model.episode,
            nextEpisode = model.nextEpisode,
            colorScheme = display.colorScheme,
            playbackRepository = parts.dependencies.playbackRepository,
            actions = parts.actions,
            ui = ui,
        )
        Spacer(modifier = Modifier.height(24.dp))
    }
}

/**
 * Sideways phones: cover, title and show on the left; seekbar, play controls, quick actions, Up next
 * and notes on the right. The same pieces as the upright player, so the tray, notes, seekbar label,
 * Cast toggle and inline transcript carry over when the phone turns. [tight] phones (less than about
 * 400dp under the system bars) use a smaller play row and gaps so the quick actions still fit.
 */
@Composable
private fun FullPlayerSidewaysContent(
    model: FullPlayerBodyModel,
    parts: FullPlayerBodyParts,
    resources: FullPlayerScrollResources,
    scrollState: ScrollState,
    startScroll: ScrollState,
    tight: Boolean,
) {
    val display = parts.display
    val ui = parts.ui
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        val columnWidth = ((maxWidth - SIDEWAYS_GAP) / 2).coerceAtMost(SIDEWAYS_COLUMN_MAX)
        val heroSize = sidewaysHeroSize(columnWidth, maxHeight)
        val heroDimensions = if (model.isVideo) HeroDimensions(columnWidth - 16.dp, (columnWidth - 16.dp) * (9f / 16f)) else HeroDimensions(heroSize, heroSize)
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(SIDEWAYS_GAP, Alignment.CenterHorizontally),
        ) {
            Column(
                Modifier.width(columnWidth).fillMaxHeight().verticalScroll(startScroll).testTag("player_sideways_start"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                parts.hero(FullPlayerHeroModel(model.state, model.episode, model.podcast, model.nextEpisode, model.isVideo, heroDimensions), parts.bindings(isCompact = true))
                Spacer(Modifier.height(12.dp))
                PlayerMetadata(model.episode, model.podcast, display.colorScheme, parts.actions, isTranscriptMode = ui.showInlineTranscript)
            }
            Column(
                Modifier.width(columnWidth).fillMaxHeight().verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!tight) Spacer(Modifier.height(8.dp))
                FullPlayerControls(
                    model = FullPlayerControlModel(model.state, model.episode, model.podcast, display.colorScheme, model.download.isDownloaded, model.download.isDownloading, isCompact = true),
                    dependencies = parts.dependencies,
                    flows = parts.flows,
                    ui = ui,
                    scope = resources.scope,
                    primaryControlHeight = if (tight) 64.dp else 80.dp,
                    controlGap = if (tight) 6.dp else 14.dp,
                )
                Spacer(Modifier.height(14.dp))
                FullPlayerSupportingContent(model.state, model.episode, model.nextEpisode, display.colorScheme, parts.dependencies.playbackRepository, parts.actions, ui)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private val SIDEWAYS_GAP = 24.dp
private val SIDEWAYS_COLUMN_MAX = 480.dp

internal data class FullPlayerHeroModel(
    val state: PlayerState,
    val episode: Episode,
    val podcast: Podcast,
    val nextEpisode: Episode?,
    val isVideo: Boolean,
    val dimensions: HeroDimensions,
)

internal data class FullPlayerFlows(
    val position: Flow<Long>,
    val bufferedPosition: Flow<Long>,
)

internal data class FullPlayerControlModel(
    val state: PlayerState,
    val episode: Episode,
    val podcast: Podcast,
    val colorScheme: ColorScheme,
    val isDownloaded: Boolean,
    val isDownloading: Boolean,
    val isCompact: Boolean,
)

@Composable
internal fun FullPlayerHeroSection(
    model: FullPlayerHeroModel,
    positionFlow: Flow<Long>,
    playbackRepository: PlaybackRepository,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    ui: FullPlayerUiState,
    isCompact: Boolean,
) = FullPlayerHeroSection(model, FullPlayerHeroBindings(positionFlow, playbackRepository, display, actions, ui, isCompact))

@Composable
private fun FullPlayerHeroSection(model: FullPlayerHeroModel, bindings: FullPlayerHeroBindings) {
    val isRemote = model.state.playbackRoute.isRemote
    val ui = bindings.ui
    val display = bindings.display
    val actions = bindings.actions
    val castPicker = LocalCastPicker.current
    LaunchedEffect(ui, isRemote) {
        if (ui.followCastRoute(isRemote) && isRemote) actions.onFullscreenVideoChange(false)
    }
    val showCastControls = ui.showCastControls || (isRemote && !ui.castRouteRemote)
    val heroMode =
        resolveCastHeroDisplayMode(
            isRemote = isRemote,
            showInlineTranscript = ui.showInlineTranscript,
            showCastControls = showCastControls,
        )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = heroMode,
            transitionSpec = {
                (fadeIn(tween(240)) + scaleIn(tween(280), initialScale = 0.96f)) togetherWith
                    (fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.96f))
            },
            contentAlignment = Alignment.Center,
            label = "playerHeroMode",
            modifier = Modifier.fillMaxWidth(),
        ) { mode ->
            FullPlayerHeroModeContent(
                mode = mode,
                model = model,
                bindings = bindings,
                onChangeCastDevice = { castPicker?.onCastClick?.invoke() },
            )
        }
        CastHeroModeToggle(
            visible = isRemote && heroMode != CastHeroDisplayMode.TRANSCRIPT,
            showCastControls = showCastControls,
            colorScheme = display.colorScheme,
            onToggle = { ui.showCastControls = !showCastControls },
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
    RemoteAwareVideoModeButtons(
        visible = shouldShowVideoModeButtons(model.isVideo, heroMode),
        bindings = bindings,
    )
}

internal data class FullPlayerHeroBindings(
    val positionFlow: Flow<Long>,
    val playbackRepository: PlaybackRepository,
    val display: FullPlayerDisplay,
    val actions: FullPlayerActions,
    val ui: FullPlayerUiState,
    val isCompact: Boolean,
)

@Composable
private fun FullPlayerHeroModeContent(
    mode: CastHeroDisplayMode,
    model: FullPlayerHeroModel,
    bindings: FullPlayerHeroBindings,
    onChangeCastDevice: () -> Unit,
) {
    when (mode) {
        CastHeroDisplayMode.TRANSCRIPT ->
            InlineTranscriptHero(
                content =
                InlineTranscriptContent(
                    transcript = model.state.currentTranscript,
                    positionFlow = bindings.positionFlow,
                    transcriptUrl = model.episode.transcriptUrl,
                    artworkUrl =
                    model.episode.imageUrl?.takeIf { it.isNotBlank() }
                        ?: model.podcast.imageUrl,
                ),
                colorScheme = bindings.display.colorScheme,
                isSyncEnabled = bindings.ui.isSyncEnabled,
                actions =
                InlineTranscriptActions(
                    onSyncEnabledChange = { bindings.ui.isSyncEnabled = it },
                    onSeek = { seekPosition ->
                        cx.aswin.boxlore.core.analytics.AnalyticsHelper
                            .setSeekSource("transcript_tap")
                        bindings.playbackRepository.seekTo(seekPosition)
                    },
                    onShowArtwork = { bindings.ui.showInlineTranscript = false },
                    onFullscreen = { bindings.ui.showFullscreenTranscript = true },
                ),
                modifier =
                Modifier
                    .fillMaxWidth()
                    .height(maxOf(model.dimensions.height, if (bindings.isCompact) 220.dp else 250.dp)),
            )

        CastHeroDisplayMode.CAST_CONTROLS ->
            FullPlayerCastHero(
                model =
                FullPlayerCastHeroModel(
                    route = model.state.playbackRoute,
                    dimensions = castHeroDimensions(model.dimensions, boxloreConfigurationWindowSize().width, model.state.playbackRoute.canControlVolume),
                    canSkipNext = canSkipFromCastHero(model.nextEpisode?.id),
                    colorScheme = bindings.display.colorScheme,
                ),
                actions =
                FullPlayerCastHeroActions(
                    onVolumeChange = bindings.playbackRepository::setOutputVolume,
                    onChangeDevice = onChangeCastDevice,
                    onSkipNext = {
                        cx.aswin.boxlore.core.analytics.PlayerSessionAggregator
                            .logAction("skip_next_episode")
                        bindings.playbackRepository.skipToNextEpisode()
                    },
                    onStopCasting = bindings.playbackRepository::stopCasting,
                ),
            )

        CastHeroDisplayMode.ARTWORK ->
            ArtworkPlayerHero(
                model = model,
                positionFlow = bindings.positionFlow,
                playbackRepository = bindings.playbackRepository,
                display = bindings.display,
            )
    }
}

@Composable
private fun CastHeroModeToggle(
    visible: Boolean,
    showCastControls: Boolean,
    colorScheme: ColorScheme,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    Surface(
        modifier = modifier.offset(x = (-8).dp, y = 8.dp),
        shape = CircleShape,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        shadowElevation = 4.dp,
    ) {
        IconButton(
            onClick = onToggle,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = if (showCastControls) Icons.Rounded.Image else Icons.Rounded.CastConnected,
                contentDescription = stringResource(if (showCastControls) R.string.player_show_artwork else R.string.player_show_cast_controls),
            )
        }
    }
}

@Composable
private fun RemoteAwareVideoModeButtons(
    visible: Boolean,
    bindings: FullPlayerHeroBindings,
) {
    if (!visible) return
    VideoModeButtons(
        isAudioOnly = bindings.ui.isAudioOnly,
        colorScheme = bindings.display.colorScheme,
        onAudioOnlyChange = { bindings.ui.isAudioOnly = it },
        onFullscreenClick = { bindings.actions.onFullscreenVideoChange(true) },
    )
}

@Composable
private fun ArtworkPlayerHero(
    model: FullPlayerHeroModel,
    positionFlow: Flow<Long>,
    playbackRepository: PlaybackRepository,
    display: FullPlayerDisplay,
) {
    PlayerHero(
        artwork =
        PlayerHeroArtwork(
            episodeId = model.episode.id,
            fallbackArtworkUrls = listOf(model.episode.podcastImageUrl, model.podcast.imageUrl, model.podcast.fallbackImageUrl),
            nextFallbackArtworkUrls = listOf(model.nextEpisode?.podcastImageUrl),
            artworkUrl = model.episode.imageUrl?.takeIf { it.isNotBlank() } ?: model.podcast.imageUrl,
            nextArtworkUrl =
            model.nextEpisode?.imageUrl?.takeIf { it.isNotBlank() }
                ?: model.nextEpisode?.podcastImageUrl?.takeIf { it.isNotBlank() },
            nextEpisodeTitle = model.nextEpisode?.title,
            chapterArtFlow =
            remember(model.state.currentChapters, positionFlow) {
                chapterArtFlow(positionFlow, model.state.currentChapters)
            },
        ),
        playback =
        PlayerHeroPlayback(
            isPlaying = model.state.isPlaying,
            isVideo = model.isVideo,
            isFullscreenVideo = display.isFullscreenVideo,
            controller = playbackRepository.controller,
            isExpanded = display.isExpanded,
        ),
        dimensions = model.dimensions,
        colorScheme = display.colorScheme,
        onSkipNextEpisode = {
            cx.aswin.boxlore.core.analytics.PlayerSessionAggregator
                .logAction("skip_next_episode")
            playbackRepository.skipToNextEpisode()
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
