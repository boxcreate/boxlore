package cx.aswin.boxlore.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.component.adaptivePlayerOverlayOffset
import cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding
import cx.aswin.boxlore.core.designsystem.components.BoxloreSnackbarHost
import cx.aswin.boxlore.core.designsystem.components.DiscoveryTab
import cx.aswin.boxlore.core.designsystem.components.DiscoveryTabSwitcher
import cx.aswin.boxlore.core.designsystem.components.discoveryTabSwitcherHeight
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreMiniPlayerVisible
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardSpec
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafeInsetsDp
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreIsShortPane
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.designsystem.share.ShareManager
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.insights.HistoryHeader
import cx.aswin.boxlore.feature.history.insights.InsightsCallbacks
import cx.aswin.boxlore.feature.history.insights.InsightsItem
import cx.aswin.boxlore.feature.history.insights.InsightsLayout
import cx.aswin.boxlore.feature.history.insights.InsightsPlace
import cx.aswin.boxlore.feature.history.insights.InsightsStories
import cx.aswin.boxlore.feature.history.insights.InsightsTab
import cx.aswin.boxlore.feature.history.story.EarlierStories
import cx.aswin.boxlore.feature.history.story.EarlierStoriesSection
import cx.aswin.boxlore.feature.history.story.StoryDialog
import cx.aswin.boxlore.feature.history.story.StoryEntryCard
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette
import cx.aswin.boxlore.feature.history.story.shareLine
import cx.aswin.boxlore.feature.history.timeline.JumpToDaySheet
import cx.aswin.boxlore.feature.history.timeline.JumpToDayState
import cx.aswin.boxlore.feature.history.timeline.TimelineEpisodeActions
import cx.aswin.boxlore.feature.history.timeline.TimelineTab
import cx.aswin.boxlore.feature.history.timeline.TimelineTabCallbacks
import cx.aswin.boxlore.feature.history.timeline.currentLocale

/**
 * Listening history: an Insights tab, which it opens on, and a Timeline tab (search, Jump back in,
 * filters, each month by day or show). Tapping a row opens the episode; its cover's play disc resumes it.
 */
@Suppress("CyclomaticComplexMethod") // The two tabs, their sheets, dialogs and the story in one place.
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    onEpisodeClick: (ListeningHistoryItem) -> Unit,
    onExploreClick: () -> Unit,
    onPlayEpisode: (ListeningHistoryItem) -> Unit = {},
    onOpenShow: (podcastId: String) -> Unit = {},
    isMiniPlayerVisible: Boolean = true,
) {
    TrackScreenView("listening_history") { cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLibraryHistoryViewed("library_hub_card") }
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val timeline by viewModel.timelineState.collectAsStateWithLifecycle()
    val insights by viewModel.insightsState.collectAsStateWithLifecycle()
    val story by viewModel.storyState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val timelineListState = rememberLazyListState()
    // Insights keeps its place and its Earlier stories while Timeline is open, and through rotation and resizing.
    val insightsListState = rememberLazyStaggeredGridState()
    val insightsPlace = rememberSaveable(saver = InsightsPlace.Saver) { InsightsPlace() }
    var earlierExpanded by rememberSaveable { mutableStateOf(false) }
    val navigation = HistoryNavigation(onEpisodeClick, onExploreClick, onPlayEpisode, onOpenShow)
    HistoryScreenEffects(viewModel, snackbarHostState)

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val header = historyHeader(tab, timeline, insights, maxWidth)
        val density = LocalDensity.current
        val barPx = with(density) { header.barHeight.roundToPx() }
        val titlePx = with(density) { titleGone.roundToPx() }
        // An immersive list runs behind the bar, so what it scrolls to has to clear it.
        TimelineScrollEffect(viewModel, timelineListState, under = if (header.immersive) barPx else 0)
        val place by remember(tab, barPx, titlePx) {
            derivedStateOf { if (tab == HistoryTab.TIMELINE) timelineListState.barPlace(barPx, titlePx) else insightsListState.barPlace(barPx, titlePx) }
        }
        // On large tablets Insights spreads to two columns in a wider grid; Timeline stays a reading list.
        val (safeStart, safeEnd) = boxloreHorizontalSafeInsetsDp()
        val columns = InsightsLayout.columns((maxWidth - safeStart - safeEnd).value)
        val wide = tab == HistoryTab.INSIGHTS && columns > 1
        // As Explore's: the switcher floats 16dp above the navigation bar and mini player, and the lists scroll fully past it.
        val chrome = appBottomChromeContentPadding(isMiniPlayerVisible, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        val switcherBottom = chrome + 16.dp
        val bottom = switcherBottom + discoveryTabSwitcherHeight() + 16.dp
        // Rows, the fast scroller, the switcher and Undo clear a sideways phone's cutout and side buttons.
        BoxWithConstraints(Modifier.fillMaxSize().boxloreHorizontalSafePadding()) {
            val family = if (wide) BoxloreCardFamily.Grid else BoxloreCardFamily.Reading
            val pageWidth = minOf(maxWidth.value, boxloreCardSpec(LocalBoxloreWindowLayout.current, family).maximumWidthDp) - INSIGHTS_SIDE_PADDING_DP * 2
            val tilesPerRow = EarlierStories.tilesPerRow(if (wide) (pageWidth - INSIGHTS_SIDE_PADDING_DP) / columns else pageWidth)
            // A reading width on every window, sideways phones included.
            Column(modifier = Modifier.fillMaxSize().boxloreCardWidth(family).then(if (wide) Modifier else Modifier.boxloreReadingColumn())) {
                when (tab) {
                    HistoryTab.TIMELINE -> HistoryTimelineContent(timeline, viewModel, timelineListState, header, bottom, navigation) { showCalendar = true }
                    HistoryTab.INSIGHTS -> {
                        val earlier = EarlierShown(earlierExpanded, tilesPerRow) { earlierExpanded = it }
                        HistoryInsightsContent(insights, viewModel, InsightsLayout(columns, header, insightsListState, insightsPlace), bottom, navigation, earlier)
                    }
                }
            }
            HistoryTabs(
                tab,
                Modifier.align(Alignment.BottomCenter).adaptivePlayerOverlayOffset(isMiniPlayerVisible).padding(bottom = switcherBottom),
                viewModel::selectTab,
            )
            // Undo sits 8dp above the switcher, which already clears the bar and the mini player.
            CompositionLocalProvider(LocalBoxloreMiniPlayerVisible provides isMiniPlayerVisible) {
                BoxloreSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter), extraBottom = 16.dp + discoveryTabSwitcherHeight())
            }
        }
        val palette = rememberStoryPalette()
        val colors = MaterialTheme.colorScheme
        val insightsOpen = tab == HistoryTab.INSIGHTS
        HistoryTopBar(
            header = header,
            place = place,
            headerColors = if (insightsOpen) palette.dusk to palette.onContainer else colors.primaryContainer to colors.onPrimaryContainer,
            actions = historyBarActions(tab, timeline, insights, viewModel, HistoryBarCallbacks(onBack, onClearAll = { showClearDialog = true }), header.periodInBar),
        )
        // Insights' header is dark in both themes.
        HistoryStatusBar(dark = insightsOpen && header.immersive && place != BarPlace.PAGE)
    }

    val ready = timeline as? TimelineUiState.Ready
    if (showCalendar && ready != null) {
        JumpToDaySheet(
            state = JumpToDayState(ready.content.listenedByDay, ready.content.playedDays, ready.content.firstListenDate, ready.today),
            onJump = viewModel::jumpTo,
            onDismiss = { showCalendar = false },
        )
    }
    HistoryScreenDialogs(
        showClearDialog = showClearDialog,
        viewModel = viewModel,
        onDismissClearDialog = { showClearDialog = false },
    )
    (story as? StoryUiState.Open)?.let { open -> HistoryStory(open, viewModel, onPlayEpisode) }
}

/** The monthly story, over everything; Share sends its share card through the share sheet. */
@Composable
private fun HistoryStory(open: StoryUiState.Open, viewModel: HistoryViewModel, onPlayEpisode: (ListeningHistoryItem) -> Unit) {
    val context = LocalContext.current
    val month = StoryText.monthName(open.story.month, currentLocale())
    val text = stringResource(R.string.history_story_share_text, stringResource(R.string.history_story_share_my, month), open.story.lead.shareLine().text)
    val title = stringResource(R.string.history_story_share, month)
    StoryDialog(
        story = open.story,
        startAtShare = open.atShare,
        onClose = viewModel::closeStory,
        onPlay = { episode ->
            viewModel.closeStory()
            onPlayEpisode(episode)
        },
        onShare = { card ->
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackShareContent(contentType = "listening_story", surface = "listening_story")
            ShareManager.shareImage(context, card, text, title)
        },
    )
}

/**
 * The open tab's header: on phones held upright it fills the top of the window and holds the page's
 * title. Wider and short windows keep the bar's title and show the header as a card, and a page with
 * no history yet has no header.
 */
@Composable
private fun historyHeader(tab: HistoryTab, timeline: TimelineUiState, insights: InsightsUiState, width: Dp): HistoryHeader {
    val hasHeader = when (tab) {
        HistoryTab.TIMELINE -> (timeline as? TimelineUiState.Ready)?.content?.isHistoryEmpty != true
        HistoryTab.INSIGHTS -> (insights as? InsightsUiState.Ready)?.content?.isEmptyHistory != true
    }
    val (safeStart, safeEnd) = boxloreHorizontalSafeInsetsDp()
    val content = width - safeStart - safeEnd
    return HistoryHeader(
        immersive = hasHeader && content < IMMERSIVE_BELOW && !boxloreIsShortPane(),
        barHeight = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + HISTORY_BAR_HEIGHT,
        periodInBar = tab == HistoryTab.INSIGHTS && hasHeader && InsightsLayout.columns(content.value) > 1 && (insights as? InsightsUiState.Ready)?.content?.hasEnoughTiming != false,
    )
}

/** Compact windows. */
private val IMMERSIVE_BELOW = 600.dp

private class HistoryBarCallbacks(val onBack: () -> Unit, val onClearAll: () -> Unit)

/** Insights shares the latest story once there is one; Clear all is on the Timeline, and on Insights while it fills in. */
private fun historyBarActions(tab: HistoryTab, timeline: TimelineUiState, insights: InsightsUiState, viewModel: HistoryViewModel, callbacks: HistoryBarCallbacks, periodInBar: Boolean): HistoryBarActions {
    val ready = insights as? InsightsUiState.Ready
    val timed = tab == HistoryTab.INSIGHTS && ready?.content?.hasEnoughTiming == true
    val story = ready?.stories?.let { it.latest ?: it.earlier.firstOrNull() }
    // Each tab loads only while open: Insights knows the history has rows from its shows by episodes.
    val canClear = (timeline as? TimelineUiState.Ready)?.content?.isHistoryEmpty == false || ready?.content?.early?.showsByEpisodes?.isNotEmpty() == true
    return HistoryBarActions(
        onBack = callbacks.onBack,
        onShare = if (timed && story != null) ({ viewModel.openStory(story.month, atShare = true) }) else null,
        onClearAll = callbacks.onClearAll.takeIf { canClear && !timed },
        period = ready?.takeIf { timed && periodInBar }?.let { it.period to viewModel::setPeriod },
    )
}

/** Insights pads its cards this much on each side. */
private const val INSIGHTS_SIDE_PADDING_DP = 16f

/** The Insights | Timeline switcher's test tag. */
const val HISTORY_TABS_TAG = "history_tabs"

/** Insights | Timeline: the floating switcher Explore uses, centred at the foot of the page. */
@Composable
private fun HistoryTabs(tab: HistoryTab, modifier: Modifier, onSelect: (HistoryTab) -> Unit) {
    DiscoveryTabSwitcher(
        // In HistoryTab order: Insights first.
        tabs =
        HistoryTab.entries.map { entry ->
            when (entry) {
                HistoryTab.INSIGHTS -> DiscoveryTab(stringResource(R.string.history_tab_insights), Icons.Rounded.AutoAwesome)
                HistoryTab.TIMELINE -> DiscoveryTab(stringResource(R.string.history_tab_timeline), Icons.Rounded.History)
            }
        },
        selectedIndex = tab.ordinal,
        onTabSelected = { onSelect(HistoryTab.entries[it]) },
        modifier = modifier.testTag(HISTORY_TABS_TAG),
    )
}

/** Where Listening history leads: an episode's page, Explore, playback and a show's page. */
private data class HistoryNavigation(
    val onEpisodeClick: (ListeningHistoryItem) -> Unit,
    val onExploreClick: () -> Unit,
    val onPlayEpisode: (ListeningHistoryItem) -> Unit,
    val onOpenShow: (String) -> Unit,
)

@Suppress("LongParameterList") // The tab's state, its list and where it leads.
@Composable
private fun HistoryTimelineContent(
    state: TimelineUiState,
    viewModel: HistoryViewModel,
    listState: LazyListState,
    header: HistoryHeader,
    bottomPadding: Dp,
    navigation: HistoryNavigation,
    onOpenCalendar: () -> Unit,
) {
    TrackScreenView("history_timeline")
    when (state) {
        TimelineUiState.Loading -> HistoryTimelineLoading(header, bottomPadding)
        is TimelineUiState.Ready ->
            if (state.content.isHistoryEmpty) {
                HistoryEmptyState(onExploreClick = navigation.onExploreClick, contentPadding = PaddingValues(top = header.barHeight, bottom = bottomPadding))
            } else {
                TimelineTab(
                    state = state.tabState,
                    entries = state.entries,
                    callbacks =
                    TimelineTabCallbacks(
                        onQueryChange = viewModel::setQuery,
                        onFilterChange = viewModel::setFilter,
                        onGroupingChange = viewModel::setGrouping,
                        onOpenCalendar = onOpenCalendar,
                        onShowAllInProgress = viewModel::showAllInProgress,
                        onOpenShow = navigation.onOpenShow,
                        onToggleRun = viewModel::toggleRun,
                        episode = episodeActions(viewModel, navigation),
                    ),
                    listState = listState,
                    header = header,
                    bottomPadding = bottomPadding,
                )
            }
    }
}

private fun episodeActions(viewModel: HistoryViewModel, navigation: HistoryNavigation) = TimelineEpisodeActions(
    onOpen = {
        viewModel.visit.episodesOpened++
        navigation.onEpisodeClick(it.item)
    },
    onPlay = { navigation.onPlayEpisode(it.item) },
    onGoToShow = { navigation.onOpenShow(it.item.podcastId) },
    onRemove = { viewModel.removeHistoryItem(it.item.episodeId) },
)

/** How the earlier stories show: folded or all of them, and how many a row holds. */
private class EarlierShown(val expanded: Boolean, val tilesPerRow: Int, val onExpand: (Boolean) -> Unit)

/** The Insights tab: what the period's listening tells, or what history alone can say while timing fills in. */
@Composable
private fun HistoryInsightsContent(state: InsightsUiState, viewModel: HistoryViewModel, layout: InsightsLayout, bottomPadding: Dp, navigation: HistoryNavigation, earlier: EarlierShown) {
    when (state) {
        InsightsUiState.Loading -> HistoryInsightsLoading(layout.header, bottomPadding)
        is InsightsUiState.Ready -> {
            // One page view whether the tab shows its cards or the empty page, so clearing the history
            // (cards to empty page) is not counted as another visit.
            TrackScreenView("history_insights")
            if (state.content.isEmptyHistory) {
                HistoryEmptyState(onExploreClick = navigation.onExploreClick, contentPadding = PaddingValues(top = layout.header.barHeight, bottom = bottomPadding))
            } else {
                InsightsTab(
                    content = state.content,
                    period = state.period,
                    today = state.today,
                    callbacks =
                    InsightsCallbacks(
                        onPeriodChange = viewModel::setPeriod,
                        onOpenDay = { date ->
                            viewModel.selectTab(HistoryTab.TIMELINE)
                            viewModel.jumpTo(date)
                        },
                        onOpenShow = navigation.onOpenShow,
                        onReviewInProgress = viewModel::showAllInProgress,
                        episode = episodeActions(viewModel, navigation),
                    ),
                    stories = storyItems(state, viewModel, earlier),
                    layout = layout,
                    bottomPadding = bottomPadding,
                )
            }
        }
    }
}

/** Last month's story as a card near the top, and the months before it at the page's end. */
private fun storyItems(state: InsightsUiState.Ready, viewModel: HistoryViewModel, earlier: EarlierShown): InsightsStories {
    val shelf = state.stories
    return InsightsStories(
        latest = shelf.latest?.let { latest -> InsightsItem("story") { StoryEntryCard(latest, shelf.latestIsNew, onOpen = { viewModel.openStory(latest.month) }) } },
        earlier = if (shelf.earlier.isEmpty()) {
            emptyList()
        } else {
            listOf(InsightsItem("earlier_stories") { EarlierStoriesSection(shelf.earlier, state.today, earlier.expanded, earlier.tilesPerRow, earlier.onExpand, onOpen = { viewModel.openStory(it.month) }) })
        },
    )
}
