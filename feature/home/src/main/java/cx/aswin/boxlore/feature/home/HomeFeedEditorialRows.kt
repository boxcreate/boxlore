package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.components.CuratedEpisodeCard
import cx.aswin.boxlore.core.designsystem.components.FeedMediaCardDensity
import cx.aswin.boxlore.core.designsystem.components.FeedMediaCardPresentation
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.components.DenseEpisodeRow
import cx.aswin.boxlore.feature.home.components.DenseEpisodeRowActions
import cx.aswin.boxlore.feature.home.components.DenseEpisodeRowPlayback
import cx.aswin.boxlore.feature.home.components.EditorialRowSkeleton
import cx.aswin.boxlore.feature.home.components.HomeChildHeaderTone
import cx.aswin.boxlore.feature.home.components.HomeChildSectionHeader
import cx.aswin.boxlore.feature.home.components.HomeDiscoveryRail
import cx.aswin.boxlore.feature.home.components.HomeFeedSpacing
import cx.aswin.boxlore.feature.home.components.HomeTimeBlock
import cx.aswin.boxlore.feature.home.components.PodcastCard
import cx.aswin.boxlore.feature.home.components.YourShowsEpisodeRows
import cx.aswin.boxlore.feature.home.components.yourShowsListShape
import cx.aswin.boxlore.feature.home.logic.editorialRowDefinitionsFor

internal fun LazyStaggeredGridScope.editorialFeedItems(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
) {
    if (loadingState.isEditorialRowsLoading && content.editorialRows.list.isEmpty()) {
        // While the server's first answer is awaited, or the built-in rows load: the built-in rows'
        // skeletons. With the default schedule the server's rows are the same collections.
        val definitions = editorialRowDefinitionsFor(feedState.discoveryGreeting.daypart)
        definitions.forEachIndexed { index, definition ->
            item(
                span = StaggeredGridItemSpan.FullLine,
                key = "editorial_${definition.providerId}",
                contentType = "editorial_row",
            ) {
                EditorialRowSkeleton(
                    title = stringResource(definition.titleRes),
                    icon = definition.icon.toHomeEditorialIcon(),
                    isLast = index == definitions.lastIndex,
                    tone = HomeChildHeaderTone.PRIMARY,
                )
            }
        }
    }
    val timeBlock = feedState.timeBlock
    content.editorialRows.list.forEachIndexed { index, row ->
        item(
            span = StaggeredGridItemSpan.FullLine,
            key = "editorial_${row.providerId}",
            contentType = "editorial_row",
        ) {
            val isLast = index == content.editorialRows.list.lastIndex
            // Only a compact list follows playback, so rails still skip when it changes.
            if (row.layout == HomeEditorialRowLayout.COMPACT_LIST) {
                EditorialListRow(row = row, isLast = isLast, playback = playback, callbacks = callbacks, timeBlock = timeBlock)
            } else {
                EditorialRow(row = row, isLast = isLast, tone = HomeChildHeaderTone.PRIMARY, callbacks = callbacks, timeBlock = timeBlock)
            }
        }
    }
}

@Composable
private fun EditorialRow(
    row: HomeEditorialRow,
    isLast: Boolean,
    tone: HomeChildHeaderTone,
    callbacks: HomeFeedCallbacks,
    timeBlock: HomeTimeBlock,
) {
    TrackEditorialImpression(row, timeBlock)
    EditorialRowFrame(row = row, tone = tone, isLast = isLast) {
        if (row.layout == HomeEditorialRowLayout.PODCAST_RAIL) EditorialPodcastRail(row, callbacks, timeBlock) else EditorialEpisodeRail(row, callbacks, timeBlock)
    }
}

@Composable
private fun EditorialListRow(
    row: HomeEditorialRow,
    isLast: Boolean,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
    timeBlock: HomeTimeBlock,
) {
    TrackEditorialImpression(row, timeBlock)
    EditorialRowFrame(row = row, tone = HomeChildHeaderTone.PRIMARY, isLast = isLast) {
        EditorialEpisodeList(row, playback, callbacks, timeBlock)
    }
}

/**
 * The time-of-day rows' impression event, once per row: its English title, its collection
 * ([HomeEditorialRow.vibeId]) and the section it came from.
 */
@Composable
private fun TrackEditorialImpression(row: HomeEditorialRow, timeBlock: HomeTimeBlock) {
    LaunchedEffect(row.providerId) {
        AnalyticsHelper.trackCuratedBlockImpression(
            blockTitle = row.title,
            vibeIds = listOf(row.vibeId),
            sectionId = timeBlock.sectionId,
            sectionSource = timeBlock.sectionSource,
        )
    }
}

/** A row's heading above its content, spaced like every time-of-day row. */
@Composable
private fun EditorialRowFrame(
    row: HomeEditorialRow,
    tone: HomeChildHeaderTone,
    isLast: Boolean,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .testTag("home_editorial_row_${row.providerId}")
            .padding(bottom = if (isLast) 0.dp else HomeFeedSpacing.RelatedRailGap - HomeFeedSpacing.GridGap),
        verticalArrangement = Arrangement.spacedBy(HomeFeedSpacing.HeaderContentGap),
    ) {
        HomeChildSectionHeader(
            title = row.titleRes?.let { stringResource(it) } ?: row.title,
            icon = row.outline ?: row.icon.toHomeEditorialIcon(),
            tone = tone,
        )
        content()
    }
}

@Composable
private fun EditorialEpisodeRail(row: HomeEditorialRow, callbacks: HomeFeedCallbacks, timeBlock: HomeTimeBlock) {
    HomeDiscoveryRail { cardWidth ->
        itemsIndexed(
            items = row.podcasts,
            key = { _, podcast ->
                "${row.providerId}:${podcast.id}:${podcast.latestEpisode?.id.orEmpty()}"
            },
        ) { position, podcast ->
            val episode = podcast.latestEpisode ?: return@itemsIndexed
            CuratedEpisodeCard(
                podcast = podcast,
                episode = episode,
                onClick = { openEditorialEpisode(row, podcast, episode, position, callbacks, timeBlock) },
                showSubtitle = false,
                modifier = Modifier.width(cardWidth),
                presentation = FeedMediaCardPresentation.ExpressivePoster,
            )
        }
    }
}

@Composable
private fun EditorialPodcastRail(row: HomeEditorialRow, callbacks: HomeFeedCallbacks, timeBlock: HomeTimeBlock) {
    HomeDiscoveryRail { cardWidth ->
        itemsIndexed(
            items = row.podcasts,
            key = { _, podcast -> "${row.providerId}:${podcast.id}" },
        ) { position, podcast ->
            PodcastCard(
                podcast = podcast,
                onClick = {
                    trackEditorialTap(row, podcast, position, timeBlock)
                    callbacks.onPodcastClick(podcast, "home_editorial_${row.providerId}", null, position)
                },
                showSubtitle = false,
                density = FeedMediaCardDensity.Rail,
                modifier = Modifier.width(cardWidth),
                presentation = FeedMediaCardPresentation.ExpressivePoster,
            )
        }
    }
}

/** A compact list: one connected list on phones, two columns of rows in wide windows. */
@Composable
private fun EditorialEpisodeList(row: HomeEditorialRow, playback: PodcastFeedPlayback, callbacks: HomeFeedCallbacks, timeBlock: HomeTimeBlock) {
    val episodes = row.podcasts.mapNotNull { podcast -> podcast.latestEpisode?.let { podcast to it } }
    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_editorial_list_${row.providerId}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        YourShowsEpisodeRows(episodes.size, allowGrid = LocalBoxloreWindowLayout.current.usesTabletLayout) { index, columns ->
            val (podcast, episode) = episodes[index]
            val state = playback.episodePlaybackState.map[episode.id]
            DenseEpisodeRow(
                episode = episode,
                podcast = podcast,
                actions =
                DenseEpisodeRowActions(
                    onClick = { openEditorialEpisode(row, podcast, episode, index, callbacks, timeBlock) },
                    onPlay = {
                        trackEditorialTap(row, podcast, index, timeBlock)
                        callbacks.onPlayEpisode(episode, podcast, PlaybackEntryPoint.GENERIC)
                    },
                ),
                shape = if (columns > 1) RoundedCornerShape(16.dp) else yourShowsListShape(index, episodes.size),
                playback =
                DenseEpisodeRowPlayback(
                    overrideStatus = state?.first,
                    overrideProgress = state?.second,
                    currentPlayingEpisodeId = playback.player.currentPlayingEpisodeId,
                    isPlaying = playback.player.isPlaying,
                ),
                isEligibleForNewTag = false,
            )
        }
    }
}

private fun openEditorialEpisode(
    row: HomeEditorialRow,
    podcast: Podcast,
    episode: Episode,
    position: Int,
    callbacks: HomeFeedCallbacks,
    timeBlock: HomeTimeBlock,
) {
    trackEditorialTap(row, podcast, position, timeBlock)
    callbacks.onEpisodeClick?.invoke(
        episode,
        podcast,
        "home_editorial_${row.providerId}",
    ) ?: callbacks.onPodcastClick(
        podcast,
        "home_editorial_${row.providerId}",
        null,
        position,
    )
}

/** A time-of-day row's tap: the row's collection ([HomeEditorialRow.vibeId]) and the section it came from. */
private fun trackEditorialTap(row: HomeEditorialRow, podcast: Podcast, position: Int, timeBlock: HomeTimeBlock) {
    AnalyticsHelper.trackCuratedCardTapped(
        podcastId = podcast.id,
        podcastName = podcast.title,
        vibeId = row.vibeId,
        positionIndex = position,
        sectionId = timeBlock.sectionId,
        sectionSource = timeBlock.sectionSource,
    )
}
