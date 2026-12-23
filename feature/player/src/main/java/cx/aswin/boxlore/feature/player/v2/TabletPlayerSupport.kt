package cx.aswin.boxlore.feature.player.v2

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.components.DiscoveryTab
import cx.aswin.boxlore.core.designsystem.components.DiscoveryTabSwitcher
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.model.AutoTranscriptState
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.playback.addSameShowContinuationEpisodes
import cx.aswin.boxlore.core.playback.dismissSameShowContinuation
import cx.aswin.boxlore.feature.player.ChaptersSheetContent
import cx.aswin.boxlore.feature.player.QueueSheetContent
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.TranscriptView
import cx.aswin.boxlore.feature.player.isOffered
import cx.aswin.boxlore.feature.player.rememberPlacedListState
import kotlinx.coroutines.launch

internal enum class PlayerSupportingTab(val label: Int, val icon: ImageVector) {
    UpNext(R.string.minimal_up_next, Icons.AutoMirrored.Outlined.QueueMusic),
    Chapters(R.string.player_chapters_tab, Icons.AutoMirrored.Outlined.FormatListBulleted),
    Transcript(R.string.player_transcript_tab, Icons.Outlined.Subtitles),
    Notes(R.string.player_notes_tab, Icons.Outlined.Info),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabletPlayerSupport(
    model: FullPlayerBodyModel,
    dependencies: FullPlayerDependencies,
    display: FullPlayerDisplay,
    actions: FullPlayerActions,
    flows: FullPlayerFlows,
    ui: FullPlayerUiState,
    resources: PlayerBodyResources,
) {
    val colors = display.colorScheme
    Surface(
        modifier = Modifier.nestedScroll(display.sheetNestedScrollConnection).boxloreCardWidth(BoxloreCardFamily.Reading)
            .fillMaxSize().testTag("tablet_player_support"),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.fillMaxSize()) {
            val tabs = PlayerSupportingTab.entries.map { DiscoveryTab(stringResource(it.label), it.icon) }
            MaterialTheme(colorScheme = colors) {
                // boxlore's rounded tab switcher in the player's colours; long names drop icons, then shrink.
                DiscoveryTabSwitcher(
                    tabs = tabs,
                    selectedIndex = ui.supportingTab.ordinal,
                    onTabSelected = { index ->
                        val tab = PlayerSupportingTab.entries[index]
                        if (ui.supportingTab != tab) {
                            val event = when (tab) {
                                PlayerSupportingTab.UpNext -> "queue"
                                PlayerSupportingTab.Chapters -> "chapters_sheet"
                                PlayerSupportingTab.Transcript -> cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.TRANSCRIPT_OPENED
                                PlayerSupportingTab.Notes -> null
                            }
                            event?.let { cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction(it) }
                            ui.selectSupportingTab(tab)
                        }
                    },
                    floating = false,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Crossfade(ui.supportingTab, animationSpec = ExpressiveMotion.QuickSpring, label = "playerSupportingContent") { tab ->
                when (tab) {
                    PlayerSupportingTab.UpNext -> TabletQueueContent(model, dependencies, colors, actions, ui, resources)
                    PlayerSupportingTab.Chapters -> ChaptersSheetContent(
                        chapters = model.state.currentChapters,
                        positionFlow = flows.position,
                        colorScheme = colors,
                        onSeek = {
                            AnalyticsHelper.setSeekSource("chapters_list")
                            dependencies.playbackRepository.seekTo(it)
                        },
                        onClose = {},
                        chaptersUrl = model.episode.chaptersUrl,
                        isChaptersLoading = model.state.isChaptersLoading,
                        showHeader = false,
                    )
                    PlayerSupportingTab.Transcript -> TabletTranscriptContent(model, dependencies, display, flows, ui)
                    PlayerSupportingTab.Notes -> TabletNotesContent(model, colors, actions, ui)
                }
            }
        }
    }
}

/**
 * The Notes tab: the player's server cards at the top, calm, in the player's colours and as wide as
 * the notes, then the episode's notes (or that it has none).
 */
@Composable
private fun TabletNotesContent(model: FullPlayerBodyModel, colors: androidx.compose.material3.ColorScheme, actions: FullPlayerActions, ui: FullPlayerUiState) {
    val notesEmpty = remember(model.episode.description) {
        HtmlCompat.fromHtml(model.episode.description, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().isBlank()
    }
    val cards = @Composable { MaterialTheme(colorScheme = colors) { ServerCardSlot(ServerCardPlace.PLAYER, Modifier.padding(bottom = 12.dp)) } }
    if (notesEmpty) {
        Column(Modifier.fillMaxSize()) {
            // Long cards scroll in up to half the pane, so the message and every button stay reachable.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { cards() }
            Box(Modifier.weight(1f)) { TabletPlayerEmptyContent(stringResource(R.string.player_no_notes)) }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            cards()
            NotesPreviewCard(model.episode.description, colors, onOpenEpisodeInfo = {
                cx.aswin.boxlore.core.analytics.PlayerSessionAggregator.logAction("episode_info")
                actions.onCollapse()
                actions.onEpisodeInfoClick(model.episode)
            }, expandedState = ui.notesExpandedState)
        }
    }
}

@Composable
private fun TabletQueueContent(
    model: FullPlayerBodyModel,
    dependencies: FullPlayerDependencies,
    colors: androidx.compose.material3.ColorScheme,
    actions: FullPlayerActions,
    ui: FullPlayerUiState,
    resources: PlayerBodyResources,
) {
    val sameShowOnly by dependencies.userPrefs.sameShowQueueOnlyStream.collectAsStateWithLifecycle(initialValue = false)
    QueueSheetContent(
        queue = model.state.queue.drop(1),
        currentPodcast = model.podcast,
        colorScheme = colors,
        smartQueueEnabled = !sameShowOnly,
        sameShowContinuation = model.state.sameShowContinuation,
        showHeader = false,
        scrollContinuation = true,
        lazyListState = rememberPlacedListState(ui.queuePlace, above = if (model.state.sameShowContinuation.isOffered) 1 else 0),
        actions = queueSheetActions(
            dependencies.playbackRepository,
            model.podcast,
            resources.queue,
            ui,
            actions,
            PlayerQueueSheetCallbacks(
                onEnableSmartQueue = { resources.body.scope.launch { dependencies.userPrefs.setSameShowQueueOnly(false) } },
                onAddSameShowEpisodes = { resources.body.scope.launch { dependencies.playbackRepository.addSameShowContinuationEpisodes() } },
                onDismissSameShowBanner = { dependencies.playbackRepository.dismissSameShowContinuation() },
            ),
        ),
    )
}

@Composable
private fun TabletTranscriptContent(
    model: FullPlayerBodyModel,
    dependencies: FullPlayerDependencies,
    display: FullPlayerDisplay,
    flows: FullPlayerFlows,
    ui: FullPlayerUiState,
) {
    val fullscreenRequest = LocalPlayerFullscreenRequest.current
    if (model.state.currentTranscript.isNotEmpty()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = {
                    ui.showFullscreenTranscript = true
                    fullscreenRequest?.invoke(PlayerFullscreenOverlay.Transcript, true)
                }) {
                    Icon(Icons.Rounded.Fullscreen, stringResource(R.string.player_open_fullscreen_transcript), tint = display.colorScheme.onSurface)
                }
            }
        TranscriptView(
            transcript = model.state.currentTranscript,
            positionFlow = flows.position,
            colorScheme = display.colorScheme,
            onSeek = {
                AnalyticsHelper.setSeekSource("transcript_tap")
                dependencies.playbackRepository.seekTo(it)
            },
            isSyncEnabled = ui.isSyncEnabled,
            onSyncEnabledChange = { ui.isSyncEnabled = it },
            transcriptUrl = model.episode.transcriptUrl,
            modifier = Modifier.weight(1f),
        )
        }
    } else {
        val loading = model.state.autoTranscriptState in setOf(AutoTranscriptState.CHECKING, AutoTranscriptState.GENERATING)
        TabletPlayerEmptyContent(stringResource(if (loading) R.string.player_preparing_transcript else R.string.player_no_transcript), loading)
    }
}

@Composable
private fun TabletPlayerEmptyContent(message: String, loading: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) BoxLoreLoader.Expressive(size = 40.dp)
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
