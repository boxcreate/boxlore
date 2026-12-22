package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.feature.home.campaign.HomePill
import cx.aswin.boxlore.feature.home.campaign.HomePillSlot
import cx.aswin.boxlore.feature.home.campaign.LocalHomePills
import cx.aswin.boxlore.feature.home.campaign.PillGap
import cx.aswin.boxlore.feature.home.components.HomeLoadingReveal
import cx.aswin.boxlore.feature.home.components.YourShowsSection
import cx.aswin.boxlore.feature.home.components.YourShowsSkeleton

internal fun LazyStaggeredGridScope.yourShowsItem(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
    derivedState: PodcastFeedDerivedState,
    pills: List<HomePill> = emptyList(),
) {
    if (!shouldShowYourShows(content, feedState, loadingState)) {
        campaignPillItem(pills, derivedState)
        return
    }
    item(span = StaggeredGridItemSpan.FullLine, key = "your_shows", contentType = "your_shows") {
        YourShowsWithPill(content, feedState, loadingState, playback, callbacks, derivedState)
    }
}

/**
 * The campaign pills on their own, where Your shows would be, for a listener with no shows and no import
 * banner. With either, they sit inside Your shows' section ([YourShowsFeedSection]).
 */
internal fun LazyStaggeredGridScope.campaignPillItem(pills: List<HomePill>, derivedState: PodcastFeedDerivedState) {
    if (pills.isEmpty() || !derivedState.yourShowsReady) return
    item(span = StaggeredGridItemSpan.FullLine, key = "campaign_pill", contentType = "campaign_pill") {
        HomePillSlot(pills, Modifier.padding(bottom = if (LocalBoxloreWindowLayout.current.usesTabletLayout) 0.dp else 12.dp), top = 0.dp)
    }
}

@Composable
internal fun YourShowsFeedSection(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
    derivedState: PodcastFeedDerivedState,
) {
    PinnedGridItemContent {
        // Freeze the placeholder geometry for this loading session, including
        // the unknown-count two-row case, until local content can be revealed.
        val skeletonLayoutCount = remember { content.subscribedItems.list.size }
        HomeLoadingReveal(
            ready = derivedState.yourShowsReady,
            modifier = Modifier.padding(bottom = if (LocalBoxloreWindowLayout.current.usesTabletLayout) 0.dp else 12.dp),
            placeholder = { YourShowsSkeleton(subscribedCount = skeletonLayoutCount) },
        ) {
            YourShowsFeedContent(
                content = content,
                feedState = feedState,
                loadingState = loadingState,
                playback = playback,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Your shows' section with the campaign pills right below it (below the import banner for a listener
 * with no shows), in the same item, so it sits under the Your shows card on two-column tablets too.
 * The pill waits for the section's own content: it never shows over a skeleton.
 */
@Composable
internal fun YourShowsWithPill(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
    derivedState: PodcastFeedDerivedState,
) {
    val pills = LocalHomePills.current.takeIf { derivedState.yourShowsReady }.orEmpty()
    Column {
        YourShowsFeedSection(content, feedState, loadingState, playback, callbacks, derivedState)
        val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
        // On phones Your shows leaves 12dp under its card, and the import banner 28dp; the pill sits
        // 16dp under the card or banner and leaves the same 12dp under itself.
        val below = when {
            tablet -> 0.dp
            content.subscribedItems.list.isNotEmpty() -> 12.dp
            else -> 28.dp
        }
        HomePillSlot(pills, Modifier.padding(bottom = if (tablet) 0.dp else 12.dp), top = PillGap - below)
    }
}

internal fun shouldShowYourShows(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
): Boolean = loadingState.isLoading || content.subscribedItems.list.isNotEmpty() || feedState.showImportBanner

@Composable
private fun YourShowsFeedContent(
    content: PodcastFeedContent,
    feedState: PodcastFeedUiState,
    loadingState: PodcastFeedLoadingState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
) {
    when {
        content.subscribedItems.list.isNotEmpty() ->
            YourShowsSection(
                subscribedPodcasts = content.subscribedItems,
                latestEpisodes = content.latestItems,
                selectedPodcastId = feedState.selectedPodcastId,
                selectedPodcastEpisodes = content.selectedPodcastEpisodes,
                isSelectedPodcastLoading = loadingState.isSelectedPodcastLoading,
                isSelectedRssRefreshing = loadingState.isSelectedRssRefreshing,
                episodePlaybackState = playback.episodePlaybackState,
                selectedShowStatus = content.selectedShowStatus,
                onRetrySelectedShow = callbacks.onRetrySelectedShow,
                softExpireProgressEpisodeIds = playback.softExpireProgressEpisodeIds,
                currentPlayingEpisodeId = playback.player.currentPlayingEpisodeId,
                isPlaying = playback.player.isPlaying,
                onPodcastSelected = callbacks.onPodcastSelected,
                onPodcastClick = { callbacks.onPodcastClick(it, "home_your_shows", null, null) },
                onEpisodeClick = { episode, podcast, entryPoint ->
                    callbacks.onEpisodeClick?.invoke(episode, podcast, entryPoint)
                },
                onPlayMix = callbacks.onPlayMix,
                onMixModeChanged = callbacks.onMixModeChanged,
                selectedMixMode = playback.player.homeMixMode,
                onPlayEpisode = callbacks.onPlayEpisode,
                downloadedEpisodeIds = playback.player.downloadedEpisodeIds,
                completedDownloads = playback.player.completedDownloads,
                onViewLibrary = { callbacks.onNavigateToLibrary?.invoke() },
                onViewDownloads = { callbacks.onNavigateToDownloads?.invoke() },
                pinnedPodcastIds = feedState.pinnedPodcastIds,
                onTogglePin = callbacks.onToggleHomePin,
                wideWithoutBrief = feedState.briefing == null,
            )
        feedState.showImportBanner -> HomeImportBannerContent(callbacks)
    }
}

@Composable
private fun HomeImportBannerContent(callbacks: HomeFeedCallbacks) {
    LaunchedEffect(Unit) {
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackHomeImportBannerImpression()
    }
    HomeImportBanner(
        onAiOnboardingClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackHomeImportBannerClicked("ai")
            callbacks.onAiOnboardingClick()
        },
        onSearchClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackHomeImportBannerClicked("search")
            callbacks.onNavigateToExplore?.invoke(null, "home_banner", null)
        },
        onImportClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackHomeImportBannerClicked("import")
            callbacks.onImportClick()
        },
        onDismiss = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackHomeImportBannerDismissed()
            callbacks.onDismissImportBanner()
        },
        modifier = Modifier.padding(bottom = if (LocalBoxloreWindowLayout.current.usesTabletLayout) 0.dp else 8.dp),
    )
}
