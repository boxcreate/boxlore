package cx.aswin.boxlore.feature.briefing

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.briefing.BriefingEditorialTheme
import cx.aswin.boxlore.core.designsystem.briefing.BriefingNavigationBarColors
import cx.aswin.boxlore.core.designsystem.briefing.BriefingPageSystemBars
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRegionMenu
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRingWidth
import cx.aswin.boxlore.core.designsystem.briefing.BriefingRoundButton
import cx.aswin.boxlore.core.designsystem.briefing.BriefingSheetTheme
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowWidth
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreIsShortPane
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneOwnsStatusBar
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.QueueManager
import cx.aswin.boxlore.core.prefs.BriefingEdition
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import java.time.LocalDate

@Suppress("LongParameterList") // Stable app-shell callback wiring.
@Composable
fun BriefingRoute(
    podcastRepository: PodcastRepository,
    playbackRepository: PlaybackRepository,
    queueManager: QueueManager,
    onBackClick: () -> Unit,
    onEpisodeClick: (Episode) -> Unit,
    onFeedbackClick: () -> Unit,
    userPreferences: UserPreferencesRepository,
    modifier: Modifier = Modifier,
    initialRegion: String? = null,
    bottomContentPadding: Dp = 0.dp,
) {
    val application = LocalContext.current.applicationContext as Application
    val viewModel: BriefingViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = BriefingViewModel(
                application,
                podcastRepository,
                playbackRepository,
                queueManager,
                initialRegion,
                userPreferences,
            ) as T
        },
    )
    val state by viewModel.uiState.collectAsState()
    val defaultEdition by viewModel.defaultEdition.collectAsState(initial = BriefingEdition.FOLLOW_APP)
    BriefingScreen(
        uiState = state,
        onBackClick = onBackClick,
        onRegionSelect = viewModel::selectRegion,
        onPlayClick = viewModel::play,
        onSeekTo = viewModel::seekTo,
        onEpisodeClick = onEpisodeClick,
        onFeedbackClick = onFeedbackClick,
        initialRegion = initialRegion,
        bottomContentPadding = bottomContentPadding,
        modifier = modifier,
        defaultEdition = defaultEdition,
        onDefaultEditionSelect = viewModel::setDefaultEdition,
        onPauseClick = viewModel::pause,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList") // Public screen callbacks delegate to focused components.
@Composable
fun BriefingScreen(
    uiState: BriefingUiState,
    onBackClick: () -> Unit,
    onRegionSelect: (String) -> Unit,
    onPlayClick: (Briefing, Long?) -> Unit,
    onSeekTo: (Long) -> Unit,
    onEpisodeClick: (Episode) -> Unit,
    onFeedbackClick: () -> Unit,
    modifier: Modifier = Modifier,
    initialRegion: String? = null,
    bottomContentPadding: Dp = 0.dp,
    defaultEdition: String = BriefingEdition.FOLLOW_APP,
    onDefaultEditionSelect: (String) -> Unit = {},
    onPauseClick: () -> Unit = {},
) {
    TrackScreenView("daily_briefing", send = {}) // daily_briefing_action screen_viewed is its view
    val success = uiState as? BriefingUiState.Success
    // Held above the layouts, so the open story and the scrolls survive turning a tablet, unfolding or
    // resizing a window. Another edition starts again at its top.
    val edition = success?.briefing?.let { it.region to it.date }
    val stories = rememberSaveable(edition?.first, edition?.second, saver = BriefingStoriesState.Saver) { BriefingStoriesState() }
    val pageScroll = key(edition) { rememberScrollState() }
    // Its own scroll: the start pane is shorter than the page, and would cut the page's place short.
    val startScroll = key(edition) { rememberScrollState() }
    val storyScroll = key(edition) { rememberScrollState() }
    var showPreferences by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var headHeight by remember { mutableIntStateOf(0) }

    LaunchedEffect(success?.briefing?.region, success?.briefing?.date) {
        success?.briefing?.let {
            AnalyticsHelper.trackDailyBriefingScreenViewed(it.region, it.date, initialRegion?.let { "notification" } ?: "home_banner")
        }
    }
    BriefingEditorialTheme(uiState.region()) {
        BriefingPageSystemBars(spansWindow = boxlorePaneOwnsStatusBar())
        BriefingNavigationBarColors()
        val page by animateColorAsState(MaterialTheme.colorScheme.surface, label = "briefPage")
        Surface(modifier.fillMaxSize(), color = page) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val layout = rememberPageLayout(uiState, bottomContentPadding, BriefingPageScrolls(pageScroll, startScroll, storyScroll)) { headHeight = it }
                val split = layout.split
                val frame = if (split != null) Modifier.boxloreReadingColumn(BRIEFING_TWO_PANE_MAX_WIDTH_DP) else Modifier
                Box(frame.fillMaxSize().testTag("briefing_reading_frame")) {
                    val actions = BriefingPageActions(onRegionSelect, onPlayClick, onPauseClick, onSeekTo, onEpisodeClick, onFeedbackClick, onSources = { showSources = true })
                    AnimatedContent(uiState, contentKey = { it.presentationKey() }, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "briefingState") { shown ->
                        when (shown) {
                            is BriefingUiState.Loading -> BriefingLoadingContent(shown.selectedRegion, layout)
                            is BriefingUiState.Error -> BriefingErrorContent(shown, layout, onRegionSelect)
                            is BriefingUiState.Success -> BriefingEditionContent(shown, stories, layout, actions)
                        }
                    }
                    BriefingTopBar(layout, headHeight, onBackClick, onPreferences = { showPreferences = true }) { place ->
                        BriefingRegionMenu(uiState.chosenRegion(), onSelect = { choice ->
                            uiState.trackEditionChange(choice)
                            onRegionSelect(choice)
                        }, modifier = place)
                    }
                }
            }
        }
        BriefingSheetTheme(uiState.region()) {
            if (showPreferences) {
                BriefingPreferencesSheet(defaultEdition, onSelect = { onDefaultEditionSelect(it) }, onDismiss = { showPreferences = false })
            }
            if (showSources && success != null) {
                BriefingSourcesSheet(success.briefing, onDismiss = { showSources = false })
            }
        }
    }
}

/** Choosing another edition after one failed to load is a retry, not counted as a change. */
private fun BriefingUiState.trackEditionChange(choice: String) {
    if (this is BriefingUiState.Error) return
    val date = (this as? BriefingUiState.Success)?.briefing?.date ?: LocalDate.now().toString()
    AnalyticsHelper.trackDailyBriefingRegionChanged(chosenRegion(), choice, date)
}

/** The scrolls of the one-column page, and of the two panes. */
private class BriefingPageScrolls(val page: ScrollState, val start: ScrollState, val stories: ScrollState)

/** The page's layout for the pane it is in. */
@Composable
private fun BoxWithConstraintsScope.rememberPageLayout(
    uiState: BriefingUiState,
    bottomContentPadding: Dp,
    scrolls: BriefingPageScrolls,
    onHeadMeasured: (Int) -> Unit,
): BriefingPageLayout {
    val short = boxloreIsShortPane()
    val mode = BriefingLayoutMode.of(maxWidth.value, maxHeight.value, short)
    val split = if (mode == BriefingLayoutMode.TwoPane && uiState !is BriefingUiState.Error) {
        val frameWidth = minOf(BRIEFING_TWO_PANE_MAX_WIDTH_DP, maxWidth.value)
        val paneLeft = LocalBoxlorePaneBounds.current?.left ?: 0f
        val sideways = short || !LocalBoxloreWindowLayout.current.usesTabletLayout
        briefingTwoPaneSplit(LocalBoxloreWindowLayout.current, paneLeft + (maxWidth.value - frameWidth) / 2f, frameWidth, LocalLayoutDirection.current == LayoutDirection.Rtl, sideways)
    } else {
        null
    }
    val belowWindowTop = (LocalBoxlorePaneBounds.current?.top ?: 0f) > 1f
    val top = if (belowWindowTop) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The page scrolls its end clear of the app's bottom bars and of a 3-button navigation bar.
    val bottom = bottomContentPadding + 24.dp + WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    return BriefingPageLayout(
        mode = mode,
        split = split,
        short = short,
        footerAtStart = maxHeight >= FOOTER_AT_START_MIN_HEIGHT,
        pageScroll = if (mode == BriefingLayoutMode.TwoPane) scrolls.start else scrolls.page,
        storyScroll = scrolls.stories,
        padding = PaddingValues(top = top, bottom = bottom),
        bleeds = mode == BriefingLayoutMode.Column && !short && BoxloreWindowLayout(maxWidth.value, maxHeight.value).widthClass == BoxloreWindowWidth.Compact,
        onHeadMeasured = onHeadMeasured,
    )
}

/**
 * Back and the edition at the start and Preferences at the end, on the picture, clear of a sideways
 * phone's cutout and side buttons. They stay while the page scrolls; once the head has scrolled away,
 * text passes under a band of page colour, not under bare buttons.
 */
@Composable
private fun BoxScope.BriefingTopBar(layout: BriefingPageLayout, headHeight: Int, onBack: () -> Unit, onPreferences: () -> Unit, edition: @Composable (Modifier) -> Unit) {
    val bandPx = with(LocalDensity.current) { layout.bandHeight.roundToPx() }
    val covered by remember(layout.pageScroll, headHeight, bandPx) { derivedStateOf { headHeight > 0 && layout.pageScroll.value >= headHeight - bandPx } }
    val split = layout.split
    val pane = Modifier.boxloreHorizontalSafePadding().then(if (split != null) Modifier.width(split.start) else Modifier.boxloreReadingColumn())
    AnimatedVisibility(covered, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
        val width = if (split != null) Modifier.boxloreHorizontalSafePadding().width(split.start) else Modifier.fillMaxWidth()
        Box(width.height(layout.bandHeight).background(MaterialTheme.colorScheme.surface).testTag(BRIEFING_TOP_BAND_TAG))
    }
    val side = if (layout.bleeds) 11.dp else FRAME_MARGIN + BUTTON_INSET
    Row(pane.padding(start = side, top = layout.barTop, end = side), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        BriefingRoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.briefing_back), onBack, Modifier.testTag("briefingBack"), ringed = true)
        // A long name keeps clear of Preferences.
        Box(Modifier.weight(1f)) { edition(Modifier.background(MaterialTheme.colorScheme.surface, CircleShape).padding(BriefingRingWidth)) }
        BriefingRoundButton(Icons.Rounded.Tune, stringResource(R.string.briefing_preferences), onPreferences, ringed = true)
    }
}

/** From this height the footer fits under the edition's buttons in two panes; below it follows the stories. */
private val FOOTER_AT_START_MIN_HEIGHT = 720.dp

/** The band's test tag. */
internal const val BRIEFING_TOP_BAND_TAG = "briefing_top_band"

private fun BriefingUiState.region(): String = when (this) {
    is BriefingUiState.Loading -> selectedRegion
    is BriefingUiState.Error -> selectedRegion
    is BriefingUiState.Success -> briefing.region
}

/** The edition the listener chose, also when another one came. */
private fun BriefingUiState.chosenRegion(): String = if (this is BriefingUiState.Success) selectedRegion else region()

private fun BriefingUiState.presentationKey(): String = when (this) {
    is BriefingUiState.Loading -> "loading"
    is BriefingUiState.Error -> "error"
    is BriefingUiState.Success -> "success"
}
