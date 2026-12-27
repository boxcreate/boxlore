package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.downloads.CompletedDownloadItem
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.feature.home.LocalHomeSectionsUiState
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.StableCompletedDownloadList
import cx.aswin.boxlore.feature.home.StablePlaybackStateMap
import cx.aswin.boxlore.feature.home.logic.HomeMixMode
import cx.aswin.boxlore.feature.home.logic.HomeMixModeLogic

/** How long ago [timestampSeconds] was ("Just now", "3h ago"), in the app language; blank when unknown. */
@Composable
internal fun formatRelativeDate(timestampSeconds: Long): String {
    if (timestampSeconds == 0L) return ""
    val nowMillis = System.currentTimeMillis()
    if (nowMillis - timestampSeconds * 1000L < 60_000L) return stringResource(R.string.home_relative_just_now)
    return LocaleFormats.compactAgo(timestampSeconds * 1000L, nowMillis, currentLocale())
}

@Composable
@Suppress("LongParameterList")
internal fun HomeMixModule(
    dailyPodcasts: List<Podcast>,
    subscribedPodcastCount: Int,
    completedDownloads: StableCompletedDownloadList,
    selectedMode: HomeMixMode,
    episodePlaybackState: StablePlaybackStateMap,
    softExpireProgressEpisodeIds: Set<String>,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    downloadedEpisodeIds: Set<String>,
    onModeChanged: (HomeMixMode) -> Unit,
    onPlayMix: (HomeMixMode) -> Unit,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
    onViewDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canOfferOffline =
        HomeMixModeLogic.canOfferOffline(
            subscriptionCount = subscribedPodcastCount,
            completedDownloadCount = completedDownloads.list.size,
        )
    val mode = HomeMixModeLogic.resolveMode(selectedMode, canOfferOffline)

    val visibleDownloads =
        remember(completedDownloads.list) {
            HomeMixModeLogic.visibleOfflineItems(completedDownloads.list)
        }
    val visibleItemCount =
        when (mode) {
            HomeMixMode.DAILY -> dailyPodcasts.count { it.latestEpisode != null }
            HomeMixMode.OFFLINE -> visibleDownloads.size
        }
    val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
    val caughtUp = mode == HomeMixMode.DAILY && visibleItemCount == 0
    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .animateContentSize(YourShowsMotion.spatial())
            .padding(top = LocalYourShowsRailLayout.current.topPadding, bottom = HomeMixLayout.BottomPadding),
    ) {
        JoinedMixHeader(
            ui = JoinedMixUi(
                mode = mode,
                subtitles = when {
                    caughtUp -> caughtUpSubtitles(tablet)
                    mode == HomeMixMode.DAILY -> dailyMixSubtitles(remember(dailyPodcasts) { dailyMixSummary(dailyPodcasts) })
                    else -> offlineMixSubtitles(completedDownloads.list.size)
                },
                canOfferOffline = canOfferOffline,
                alone = caughtUp && !tablet,
            ),
            onModeSelected = { selected -> if (selected != selectedMode) onModeChanged(selected) },
            onPlay = if (visibleItemCount > 0) ({ onPlayMix(mode) }) else null,
            modifier = Modifier.padding(horizontal = HomeMixLayout.ContentInset),
        )
        if (caughtUp) {
            if (tablet) {
                Spacer(modifier = Modifier.height(HomeMixLayout.BlockGap))
                HomeMixCaughtUpPanel()
            }
        } else {
            Spacer(modifier = Modifier.height(HomeMixLayout.BlockGap))
            HomeMixRail(
                mode = mode,
                dailyPodcasts = dailyPodcasts,
                visibleDownloads = visibleDownloads,
                episodePlaybackState = episodePlaybackState,
                softExpireProgressEpisodeIds = softExpireProgressEpisodeIds,
                currentPlayingEpisodeId = currentPlayingEpisodeId,
                isPlaying = isPlaying,
                downloadedEpisodeIds = downloadedEpisodeIds,
                onEpisodeClick = onEpisodeClick,
                onPlayEpisode = onPlayEpisode,
                onViewDownloads = onViewDownloads,
            )
        }
        // Started episodes left for a week sit at the foot of Daily Mix, caught up or not.
        val unfinished = LocalUnfinishedCard.current
        if (mode == HomeMixMode.DAILY && unfinished != null) {
            Spacer(modifier = Modifier.height(HomeMixLayout.CardGap))
            UnfinishedEpisodesCard(unfinished, Modifier.padding(horizontal = HomeMixLayout.ContentInset))
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun HomeMixRail(
    mode: HomeMixMode,
    dailyPodcasts: List<Podcast>,
    visibleDownloads: List<CompletedDownloadItem>,
    episodePlaybackState: StablePlaybackStateMap,
    softExpireProgressEpisodeIds: Set<String>,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    downloadedEpisodeIds: Set<String>,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
    onViewDownloads: () -> Unit,
) {
    // Home holds the rails' scroll above its grid, so they keep their place when the grid swaps items.
    val sections = LocalHomeSectionsUiState.current
    val dailyScrollState = sections?.dailyRail ?: rememberLazyListState()
    val offlineScrollState = sections?.offlineRail ?: rememberLazyListState()
    val railLayout = LocalYourShowsRailLayout.current
    AnimatedContent(
        targetState = mode,
        transitionSpec = { yourShowsContentTransform(forward = targetState == HomeMixMode.OFFLINE) },
        contentKey = { activeMode -> activeMode.name },
        label = "home_mix_mode_content",
        modifier =
        Modifier
            .fillMaxWidth()
            .height(if (railLayout.stacked) railLayout.height else homeMixCardHeight()),
    ) { activeMode ->
        when (activeMode) {
            HomeMixMode.DAILY ->
                DailyMixRail(
                    podcasts = dailyPodcasts,
                    scrollState = dailyScrollState,
                    episodePlaybackState = episodePlaybackState,
                    softExpireProgressEpisodeIds = softExpireProgressEpisodeIds,
                    currentPlayingEpisodeId = currentPlayingEpisodeId,
                    isPlaying = isPlaying,
                    downloadedEpisodeIds = downloadedEpisodeIds,
                    onEpisodeClick = onEpisodeClick,
                    onPlayEpisode = onPlayEpisode,
                )

            HomeMixMode.OFFLINE ->
                OfflineMixRail(
                    downloads = visibleDownloads,
                    scrollState = offlineScrollState,
                    episodePlaybackState = episodePlaybackState,
                    currentPlayingEpisodeId = currentPlayingEpisodeId,
                    isPlaying = isPlaying,
                    onEpisodeClick = onEpisodeClick,
                    onPlayEpisode = onPlayEpisode,
                    onViewDownloads = onViewDownloads,
                )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun DailyMixRail(
    podcasts: List<Podcast>,
    scrollState: androidx.compose.foundation.lazy.LazyListState,
    episodePlaybackState: StablePlaybackStateMap,
    softExpireProgressEpisodeIds: Set<String>,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    downloadedEpisodeIds: Set<String>,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
) {
    val withEpisode = remember(podcasts) { podcasts.filter { it.latestEpisode != null } }
    AdaptiveHomeMixRail(scrollState, count = withEpisode.size) { cardWidth, shape ->
        itemsIndexed(
            items = withEpisode,
            key = { _, podcast -> podcast.latestEpisode?.id ?: podcast.id },
        ) { index, podcast ->
            val episode = podcast.latestEpisode ?: return@itemsIndexed
            val playbackState = episodePlaybackState.map[episode.id]
            val softExpire = episode.id in softExpireProgressEpisodeIds
            MixtapeEpisodeCard(
                modifier = Modifier.width(cardWidth),
                shape = shape(index),
                episode = episode,
                podcast = podcast,
                onClick = { onEpisodeClick(episode, podcast, HOME_MIXTAPE_EPISODES_ENTRY_POINT) },
                onPlay = {
                    onPlayEpisode(
                        episode,
                        podcast,
                        cx.aswin.boxlore.core.model.PlaybackEntryPoint.HOME_MIXTAPE,
                    )
                },
                overrideStatus =
                if (softExpire) {
                    EpisodeStatus.UNPLAYED
                } else {
                    playbackState?.first
                },
                overrideProgress = if (softExpire) 0f else playbackState?.second,
                currentPlayingEpisodeId = currentPlayingEpisodeId,
                isPlaying = isPlaying,
                isDownloaded = episode.id in downloadedEpisodeIds,
            )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun OfflineMixRail(
    downloads: List<CompletedDownloadItem>,
    scrollState: androidx.compose.foundation.lazy.LazyListState,
    episodePlaybackState: StablePlaybackStateMap,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
    onViewDownloads: () -> Unit,
) {
    AdaptiveHomeMixRail(scrollState, count = downloads.size, trailing = HomeMixLayout.DownloadsCardWidth) { cardWidth, shape ->
        itemsIndexed(
            items = downloads,
            key = { _, item -> item.episode.id },
        ) { index, item ->
            OfflineMixEpisodeCard(
                modifier = Modifier.width(cardWidth),
                shape = shape(index),
                item = item,
                playbackState = episodePlaybackState.map[item.episode.id],
                currentPlayingEpisodeId = currentPlayingEpisodeId,
                isPlaying = isPlaying,
                onEpisodeClick = onEpisodeClick,
                onPlayEpisode = onPlayEpisode,
            )
        }
        item(key = "view_all_downloads") {
            ViewAllDownloadsCard(shape = shape(downloads.size), onClick = onViewDownloads)
        }
    }
}

/**
 * The mix's cards, joined to the header above: a sideways row, or a scrolling column beside a tall
 * picker. [content] gets the cards' width and each card's shape by its place; only the group's bottom
 * corners are round. [trailing] is the width of the card after the [count] episodes, if there is one.
 */
@Composable
private fun AdaptiveHomeMixRail(state: LazyListState, count: Int, trailing: Dp = 0.dp, content: LazyListScope.(Dp, (Int) -> Shape) -> Unit) {
    val stacked = LocalYourShowsRailLayout.current.stacked
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (stacked) {
            val width = maxWidth - HomeMixLayout.ContentInset * 2
            LazyColumn(
                state = state,
                verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
                // The column's own edge is rounded, so the group ends round wherever it is scrolled.
                modifier = Modifier.fillMaxSize().padding(horizontal = HomeMixLayout.ContentInset)
                    .clip(joinedShape(bottomStart = true, bottomEnd = true)).testTag("home_mix_stacked_rail"),
            ) { content(width) { joinedShape() } }
        } else {
            val width = HomeMixLayout.railCardWidth(maxWidth, count, trailing)
            val last = if (trailing > 0.dp) count else count - 1
            LazyRow(
                state = state,
                contentPadding = PaddingValues(horizontal = HomeMixLayout.ContentInset),
                horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
                verticalAlignment = Alignment.CenterVertically,
            ) { content(width) { index -> joinedShape(bottomStart = index == 0, bottomEnd = index == last) } }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun OfflineMixEpisodeCard(
    modifier: Modifier,
    shape: Shape,
    item: CompletedDownloadItem,
    playbackState: Pair<EpisodeStatus, Float>?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    onEpisodeClick: (Episode, Podcast, String) -> Unit,
    onPlayEpisode: (Episode, Podcast, cx.aswin.boxlore.core.model.PlaybackEntryPoint) -> Unit,
) {
    MixtapeEpisodeCard(
        modifier = modifier,
        shape = shape,
        episode = item.episode,
        podcast = item.podcast,
        onClick = { onEpisodeClick(item.episode, item.podcast, HOME_MIXTAPE_EPISODES_ENTRY_POINT) },
        onPlay = {
            onPlayEpisode(
                item.episode,
                item.podcast,
                cx.aswin.boxlore.core.model.PlaybackEntryPoint.HOME_MIXTAPE,
            )
        },
        overrideStatus = playbackState?.first,
        overrideProgress = playbackState?.second,
        currentPlayingEpisodeId = currentPlayingEpisodeId,
        isPlaying = isPlaying,
        isDownloaded = true,
    )
}

/**
 * A caught-up Daily Mix in the tablet module: the message centred in a block joined to the header, its
 * icon in a soft badge, instead of one heading in the corner of an empty panel.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeMixCaughtUpPanel() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = HomeMixLayout.ContentInset)
            .clip(joinedShape(bottomStart = true, bottomEnd = true)).background(homeMixRestingCardColor())
            .defaultMinSize(minHeight = maxOf(LocalYourShowsRailLayout.current.height, homeMixCardHeight())).padding(16.dp).testTag("home_mix_caught_up"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(28.dp))
        }
        Text(
            text = stringResource(R.string.home_mix_caught_up_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = GoogleSansWeight.bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.home_mix_caught_up_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ViewAllDownloadsCard(shape: Shape, onClick: () -> Unit) {
    val stacked = LocalYourShowsRailLayout.current.stacked
    Card(
        shape = shape,
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier =
        Modifier
            .then(if (stacked) Modifier.fillMaxWidth() else Modifier.width(HomeMixLayout.DownloadsCardWidth))
            .height(homeMixCardHeight())
            .expressiveClickable(
                shape = shape,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.DownloadDone,
                        contentDescription = null,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(9.dp))
            Text(
                text = stringResource(R.string.home_mix_view_all_downloads),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = GoogleSansWeight.bold,
                maxLines = 2,
            )
        }
    }
}

private const val HOME_MIXTAPE_EPISODES_ENTRY_POINT = "home_mixtape_episodes"

/** How many episodes and how long they take, then just the time, for where both don't fit. */
/** On tablets the caught-up message under the header says it; phones say it in the header. */
@Composable
private fun caughtUpSubtitles(tablet: Boolean): List<String> = if (tablet) emptyList() else listOf(stringResource(R.string.home_mix_caught_up_title))

@Composable
private fun dailyMixSubtitles(summary: DailyMixSummary): List<String> {
    if (summary.minutes <= 0) return listOf(pluralStringResource(R.plurals.home_mix_daily_count, summary.episodes, summary.episodes))
    val time = heroDurationText(summary.minutes)
    return listOf(pluralStringResource(R.plurals.home_mix_daily_summary, summary.episodes, summary.episodes, time), time)
}

@Composable
private fun offlineMixSubtitles(count: Int): List<String> =
    listOf(pluralStringResource(R.plurals.home_mix_offline_subtitle, count, count), pluralStringResource(R.plurals.home_mix_daily_count, count, count))
