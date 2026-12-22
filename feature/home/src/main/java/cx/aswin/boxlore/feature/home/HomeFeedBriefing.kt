package cx.aswin.boxlore.feature.home

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.catalog.BriefingLinks
import cx.aswin.boxlore.core.designsystem.briefing.briefingShowPodcast
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.components.DailyBriefingActions
import cx.aswin.boxlore.feature.home.components.DailyBriefingCard
import cx.aswin.boxlore.feature.home.components.DailyBriefingPlayback
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

internal fun LazyStaggeredGridScope.dailyBriefingItem(
    feedState: PodcastFeedUiState,
    playback: PodcastFeedPlayback,
    callbacks: HomeFeedCallbacks,
    context: Context,
) {
    if (feedState.briefing == null) return
    item(span = StaggeredGridItemSpan.FullLine, key = "briefing", contentType = "briefing") {
        DailyBriefingFeedCard(feedState, playback, callbacks, context)
    }
}

@Composable
internal fun DailyBriefingFeedCard(feedState: PodcastFeedUiState, playback: PodcastFeedPlayback, callbacks: HomeFeedCallbacks, context: Context) {
    val briefing = feedState.briefing ?: return
    PinnedGridItemContent {
        val briefingId = briefingEpisodeId(briefing.region, briefing.date)
        val saved = playback.episodePlaybackState.map[briefingId]
        val current = playback.player.currentPlayingEpisodeId == briefingId
        LaunchedEffect(briefing.region, briefing.date) {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackDailyBriefingCardImpression(
                region = briefing.region,
                date = briefing.date,
                playbackStatus = saved?.first?.name ?: "NOT_STARTED",
            )
        }
        val place = LocalBriefPlace.current?.collectAsStateWithLifecycle()
        val playFrom = { positionMs: Long? ->
            val show = briefingShowPodcast(context, briefing.region)
            val description = context.getString(R.string.home_briefing_episode_description, briefing.region.uppercase(Locale.ROOT))
            callbacks.onPlayBriefing(dailyBriefingEpisode(briefing, briefingId, show, description), show, positionMs)
        }
        DailyBriefingCard(
            briefing = briefing,
            chapters = feedState.briefingChapters,
            playback = DailyBriefingPlayback(
                isPlaying = playback.player.isPlaying && current,
                isBuffering = playback.player.isPlayerLoading && current,
                isCurrent = current,
                status = saved?.first,
                progress = saved?.second,
                place = { place?.value?.takeIf { it.episodeId == briefingId } },
            ),
            actions = DailyBriefingActions(
                onPlay = { positionMs ->
                    trackDailyBriefingPlayPause(briefing, isCurrentPlaying = false)
                    playFrom(positionMs)
                },
                onPause = {
                    trackDailyBriefingPlayPause(briefing, isCurrentPlaying = true)
                    callbacks.onPauseBriefing()
                },
                onPlayFrom = playFrom,
                onOpen = {
                    cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackDailyBriefingBannerTapped(
                        region = briefing.region,
                        date = briefing.date,
                    )
                    callbacks.onBriefingClick(briefing.region)
                },
                onDismiss = callbacks.onDismissBriefing,
                onDismissForever = callbacks.onDismissBriefingForever,
                onFeedback = callbacks.onFeedbackClick,
            ),
            modifier = Modifier.padding(bottom = if (LocalBoxloreWindowLayout.current.usesTabletLayout) 0.dp else 12.dp),
        )
    }
}

private fun trackDailyBriefingPlayPause(
    briefing: Briefing,
    isCurrentPlaying: Boolean,
) {
    if (isCurrentPlaying) {
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackDailyBriefingPauseClicked(
            region = briefing.region,
            date = briefing.date,
            source = "home_banner",
        )
    } else {
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackDailyBriefingPlayClicked(
            region = briefing.region,
            date = briefing.date,
            source = "home_banner",
        )
    }
}

private fun dailyBriefingEpisode(
    briefing: Briefing,
    briefingId: String,
    show: Podcast,
    description: String,
): Episode {
    val version = dailyBriefingVersion(briefing.audioUrl)
    return Episode(
        id = briefingId,
        title = briefing.title,
        description = description,
        audioUrl = briefing.audioUrl,
        imageUrl = show.imageUrl,
        podcastId = show.id,
        podcastTitle = show.title,
        podcastImageUrl = show.imageUrl,
        podcastArtist = show.artist,
        duration = 180,
        publishedDate = dailyBriefingPublishedDate(briefing.date),
        transcriptUrl =
        briefing.transcriptUrl
            ?: BriefingLinks.transcriptUrl(briefing.region, briefing.date, version),
        chaptersUrl =
        briefing.chaptersUrl
            ?: BriefingLinks.chaptersUrl(briefing.region, briefing.date, version),
    )
}

private fun dailyBriefingPublishedDate(date: String): Long = try {
    LocalDate
        .parse(date)
        .atStartOfDay(ZoneOffset.UTC)
        .toEpochSecond()
} catch (e: Exception) {
    System.currentTimeMillis() / 1000
}

private fun dailyBriefingVersion(audioUrl: String): String? = Uri.parse(audioUrl).getQueryParameter("v")
