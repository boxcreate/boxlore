package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.layout.boxloreContentWidthDp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.designsystem.theme.rememberSectionHeaderFontFamily
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SelectedShowStatus
import cx.aswin.boxlore.feature.home.StableCompletedDownloadList
import cx.aswin.boxlore.feature.home.StableEpisodeList
import cx.aswin.boxlore.feature.home.StablePlaybackStateMap
import cx.aswin.boxlore.feature.home.StablePodcastList
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import cx.aswin.boxlore.feature.home.logic.HomeShowEpisodesLogic

val LocalLastSeenEpisodes = androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
fun YourShowsSection(
    subscribedPodcasts: StablePodcastList,
    latestEpisodes: StablePodcastList, // Enriched with latest episodes
    selectedPodcastId: String?,
    selectedPodcastEpisodes: StableEpisodeList,
    isSelectedPodcastLoading: Boolean,
    isSelectedRssRefreshing: Boolean,
    episodePlaybackState: StablePlaybackStateMap,
    selectedShowStatus: SelectedShowStatus = SelectedShowStatus(),
    onRetrySelectedShow: () -> Unit = {},
    softExpireProgressEpisodeIds: Set<String> = emptySet(),
    currentPlayingEpisodeId: String? = null,
    isPlaying: Boolean = false,
    onPodcastSelected: (String?) -> Unit,
    onPodcastClick: (Podcast) -> Unit,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayMix: (HomeMixMode) -> Unit,
    onMixModeChanged: (HomeMixMode) -> Unit,
    selectedMixMode: HomeMixMode,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
    onViewLibrary: () -> Unit,
    onViewDownloads: () -> Unit,
    downloadedEpisodeIds: Set<String> = emptySet(),
    completedDownloads: StableCompletedDownloadList = StableCompletedDownloadList(emptyList()),
    modifier: Modifier = Modifier,
    pinnedPodcastIds: Set<String> = emptySet(),
    onTogglePin: (String) -> Unit = {},
    wideWithoutBrief: Boolean = false,
) {
    if (subscribedPodcasts.list.isEmpty()) return
    val contentTarget = selectedPodcastId ?: subscribedPodcasts.list.singleOrNull()?.id
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    val sidebar = tablet && wideWithoutBrief && boxloreContentWidthDp() >= 672f
    val moduleModifier = if (sidebar) modifier.wrapContentWidth().widthIn(max = 1_200.dp) else modifier.boxloreCardWidth(BoxloreCardFamily.Utility)
    Column(modifier = moduleModifier) {
        YourShowsHeader(
            onHeadingClick = {
                if (selectedPodcastId != null) {
                    onPodcastSelected(null) // clear selection
                }
            },
            onViewLibrary = onViewLibrary,
        )

        // One surface persists across Mix, show filtering, loading and caught-up states.
        YourShowsModuleFrame(
            sidebar = sidebar,
            selectorCount = subscribedPodcasts.list.size + if (subscribedPodcasts.list.size > 1) 1 else 0,
            background = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(homeMixModuleColor()),
            selectors = {
                if (sidebar && subscribedPodcasts.list.size == 1) {
                    val onlyShow = subscribedPodcasts.list.single()
                    // Opening the only show also checks it for new episodes, like tapping its chip on a phone.
                    TabletSingleShowSpotlight(onlyShow, LocalLastSeenEpisodes.current[onlyShow.id], CoverPin(onlyShow.id in pinnedPodcastIds) { onTogglePin(onlyShow.id) }) {
                        onPodcastSelected(it.id)
                        onPodcastClick(it)
                    }
                } else {
            YourShowsSelectors(
                podcasts = subscribedPodcasts.list,
                selectedPodcastId = selectedPodcastId,
                lastSeenEpisodes = LocalLastSeenEpisodes.current,
                pinnedPodcastIds = pinnedPodcastIds,
                onPodcastSelected = onPodcastSelected,
                onTogglePin = onTogglePin,
                vertical = sidebar,
            )
                }
            },
            content = {
            AnimatedContent(
                targetState = contentTarget,
                transitionSpec = { yourShowsContentTransform(forward = targetState != null) },
                label = "shows_mode_transition",
                modifier = Modifier.fillMaxWidth(),
            ) { activeShowId ->
                if (activeShowId == null) {
                    HomeMixModule(
                        dailyPodcasts = latestEpisodes.list,
                        subscribedPodcastCount = subscribedPodcasts.list.size,
                        completedDownloads = completedDownloads,
                        selectedMode = selectedMixMode,
                        episodePlaybackState = episodePlaybackState,
                        softExpireProgressEpisodeIds = softExpireProgressEpisodeIds,
                        currentPlayingEpisodeId = currentPlayingEpisodeId,
                        isPlaying = isPlaying,
                        downloadedEpisodeIds = downloadedEpisodeIds,
                        onModeChanged = onMixModeChanged,
                        onPlayMix = onPlayMix,
                        onEpisodeClick = onEpisodeClick,
                        onPlayEpisode = onPlayEpisode,
                        onViewDownloads = onViewDownloads,
                    )
                } else {
                    val activeId = activeShowId
                    val frame = retainExitingShowsFrame(
                        active = activeId == contentTarget,
                        current =
                        SelectedShowPresentation(
                            selectedPodcastEpisodes,
                            isSelectedPodcastLoading,
                            isSelectedRssRefreshing,
                            selectedShowStatus,
                        ),
                    )
                    val selectedPodcast = subscribedPodcasts.list.find { it.id == activeId }

                    if (selectedPodcast == null) {
                        Text(
                            text = stringResource(R.string.home_shows_no_episodes),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        PickedShow(
                            podcast = selectedPodcast,
                            frame = frame,
                            playback = SelectedShowPlayback(episodePlaybackState, currentPlayingEpisodeId, isPlaying),
                            actions = SelectedShowActions(onPodcastClick, { onPodcastSelected(null) }, onEpisodeClick, onPlayEpisode, onRetrySelectedShow),
                            canClear = subscribedPodcasts.list.size > 1,
                            wide = sidebar,
                        )
                    }
                }
            }
                    },
        )
    }
}

@androidx.compose.runtime.Stable
private data class SelectedShowPlayback(
    val episodeState: StablePlaybackStateMap,
    val currentPlayingEpisodeId: String?,
    val isPlaying: Boolean,
)

@androidx.compose.runtime.Stable
private data class SelectedShowActions(
    val onPodcastClick: (Podcast) -> Unit,
    val onClear: () -> Unit,
    val onEpisodeClick: (Episode, Podcast, String) -> Unit,
    val onPlayEpisode: (Episode, Podcast, PlaybackEntryPoint) -> Unit,
    val onRetry: () -> Unit,
)

private fun pickedEpisode(episode: Episode, podcast: Podcast, status: SelectedShowStatus, playback: SelectedShowPlayback): PickedEpisodeUi {
    val saved = playback.episodeState.map[episode.id]
    return PickedEpisodeUi(
        episode = episode,
        state = episodeRowState(episode, podcast, DenseEpisodeRowPlayback(saved?.first, saved?.second, playback.currentPlayingEpisodeId, playback.isPlaying)),
        tag = when (episode.id) {
            status.latestEpisodeId -> PickedEpisodeTag.LATEST
            status.nextEpisodeId -> PickedEpisodeTag.NEXT
            else -> null
        },
    )
}

/** A picked show in Daily Mix's place: its name, then its episodes (or why there are none) and See all, joined. */
@Composable
private fun PickedShow(podcast: Podcast, frame: SelectedShowPresentation, playback: SelectedShowPlayback, actions: SelectedShowActions, canClear: Boolean, wide: Boolean) {
    val episodes = frame.episodes.list
    val loading = episodes.isEmpty() && (frame.loading || frame.refreshing)
    val refreshing = episodes.isNotEmpty() && podcast.isRss && frame.refreshing
    val header = JoinedShowUi(podcast, canClear)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(YourShowsMotion.spatial())
            .padding(horizontal = HomeMixLayout.ContentInset)
            .padding(top = LocalYourShowsRailLayout.current.topPadding, bottom = HomeMixLayout.BottomPadding),
        verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
    ) {
        JoinedShowHeader(
            ui = when {
                refreshing -> header.copy(subtitle = stringResource(R.string.home_shows_refreshing_rss), subtitleTag = "home_selected_show_refreshing_label")
                frame.status.caughtUp && episodes.isNotEmpty() -> header.copy(subtitle = stringResource(R.string.home_shows_caught_up), subtitleTag = "home_filtered_caught_up")
                else -> header
            },
            onOpenShow = { actions.onPodcastClick(podcast) },
            onClear = actions.onClear,
        )
        if (loading) {
            PickedEpisodeRowsSkeleton(HomeShowEpisodesLogic.VISIBLE_ROWS, wide)
            return@Column
        }
        if (refreshing) BoxLoreLoader.LinearWavy(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("home_selected_show_refreshing"))
        if (episodes.isEmpty()) {
            PickedShowMessage(failed = frame.status.loadFailed, onRetry = actions.onRetry)
        } else {
            PickedEpisodeRows(
                episodes = episodes.take(HomeShowEpisodesLogic.VISIBLE_ROWS).map { pickedEpisode(it, podcast, frame.status, playback) },
                wide = wide,
                onOpen = { actions.onEpisodeClick(it, podcast, "home_filtered_latest_episodes") },
                onPlay = { actions.onPlayEpisode(it, podcast, PlaybackEntryPoint.GENERIC) },
            )
        }
        SeeAllEpisodesRow(onClick = { actions.onPodcastClick(podcast) })
    }
}

/**
 * Your shows' heading row, shared with its loading placeholder so nothing moves when Home loads: the
 * [lead] (icon and title) at the start and the 48dp [action], centred on the title line, at the end.
 */
@Composable
internal fun YourShowsHeaderRow(modifier: Modifier = Modifier, lead: @Composable () -> Unit, action: @Composable () -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        lead()
        // The 48dp button is taller than the title, so it is centred on the title line without
        // setting the row height; otherwise it adds empty space between the hero and this title.
        Box(Modifier.centredWithoutHeight()) { action() }
    }
}

/** The heading's type, for the title and its placeholder. */
@Composable
internal fun yourShowsHeadingStyle(): TextStyle = MaterialTheme.typography.headlineMedium.copy(
    fontFamily = rememberSectionHeaderFontFamily(),
    fontWeight = GoogleSansWeight.semiBold,
    letterSpacing = (-0.5).sp,
)

@Composable
internal fun YourShowsHeader(onHeadingClick: () -> Unit, onViewLibrary: () -> Unit) {
    YourShowsHeaderRow(
        modifier = Modifier.testTag("home_your_shows_header"),
        lead = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.expressiveClickable(onClick = onHeadingClick)) {
                Icon(
                    imageVector = Icons.Outlined.Bookmarks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_your_shows_heading),
                    style = yourShowsHeadingStyle(),
                    // Explicit, so an artwork-coloured shell cannot leak its foreground into Home.
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        action = {
            HomeChapterBrowseButton(
                chapter = HomeDiscoveryChapter.LIBRARY,
                description = stringResource(R.string.home_view_library),
                onClick = onViewLibrary,
                icon = Icons.Rounded.ChevronRight,
            )
        },
    )
}

/** Reports no height, so the row keeps its text height; the content is centred on the row and overflows evenly. */
private fun Modifier.centredWithoutHeight(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placeable.width, 0) { placeable.place(0, -placeable.height / 2) }
}
