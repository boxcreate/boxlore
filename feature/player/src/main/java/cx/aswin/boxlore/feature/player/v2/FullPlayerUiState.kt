package cx.aswin.boxlore.feature.player.v2

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import cx.aswin.boxlore.feature.player.ListPlace
import cx.aswin.boxlore.feature.player.ListSpot
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import cx.aswin.boxlore.feature.player.v2.styles.StackQueuePlace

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
internal class CastToggleHandOff {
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
