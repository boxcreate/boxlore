package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast

internal data class SelectedPodcastSignal(
    val podcastId: String,
    /** Shows listened to in order: the listener's place (history ID); null for newest-first shows. */
    val placeHistoryId: String?,
    val sort: String,
    val rssRefreshVersion: Long,
    val latestEpisodeId: String? = null,
    val rssHasNewEpisodes: Boolean = false,
    /** Bumped by Try again after a failed load. */
    val retryVersion: Long = 0L,
) {
    val inOrder: Boolean get() = sort == "oldest"
}

data class HomeDataWrapper(
    val trending: List<Podcast>,
    val resume: List<cx.aswin.boxlore.core.playback.PlaybackSession>,
    val subs: List<Podcast>,
    val history: List<HomeListeningHistoryItem>,
    val resolvedSerial: Map<String, Episode>,
    val recommendations: List<Episode> = emptyList(),
    val completedEpisodeIds: Set<String> = emptySet(),
    /** Archived episodes: no Home list offers them. */
    val dismissedEpisodeIds: Set<String> = emptySet(),
    val isTrendingLoaded: Boolean = false,
    val isRecommendationsLoaded: Boolean = false,
    val hasDismissedImportBanner: Boolean = false,
    val staleRestartEnabled: Boolean = true,
    val briefing: Briefing? = null,
    val briefingChapters: List<cx.aswin.boxlore.core.model.Chapter> = emptyList(),
    val briefingDismissedDate: String = "",
    val briefingDismissedForever: Boolean = false,
    val seemsToLikePodcast: Podcast? = null,
    val becauseYouLikeRecommendations: List<Episode> = emptyList(),
    val becauseYouLikePodcasts: List<Podcast> = emptyList(),
    val isBecauseYouLikeLoading: Boolean = false,
    val isRecommendationsFallback: Boolean = true,
    val editorialRows: List<HomeEditorialRow> = emptyList(),
    val isEditorialRowsLoading: Boolean = true,
    val sectionHeader: HomeSectionHeaderUi? = null,
    /** Null while Home waits for the server's first answer. */
    val sectionAnalytics: HomeSectionAnalytics? = null,
    val pinnedPodcastIds: List<String> = emptyList(),
    /** Every ID of the shows hidden everywhere; Home leaves them out after ranking. */
    val hiddenShowIds: Set<String> = emptySet(),
    val showsOrderRefreshGeneration: Long = 0L,
    val scoringHistory: List<ListeningHistoryEntity> = emptyList(),
    /** Every started episode, for Daily Mix resume picks; [history] holds them too. Never ranking. */
    val inProgressHistory: List<ListeningHistoryEntity> = emptyList(),
    /** Every ID of each episode stored under several IDs, for lookups by the ID a row lists. */
    val episodeAliases: Map<String, Set<String>> = emptyMap(),
)

internal data class HomeCoreSlice(
    val trending: List<Podcast>,
    val resume: List<cx.aswin.boxlore.core.playback.PlaybackSession>,
    val subs: List<Podcast>,
    /** Recent history plus every started episode: status only (in progress, finished, the place). */
    val history: List<HomeListeningHistoryItem>,
    val resolvedSerial: Map<String, Episode>,
    /** Recent history alone: what ranking reads. */
    val scoringHistory: List<ListeningHistoryEntity>,
    val inProgressHistory: List<ListeningHistoryEntity> = emptyList(),
    /** Every ID of each episode stored under several IDs (`PlaybackRepository.episodeAliasGroups`). */
    val episodeAliases: Map<String, Set<String>> = emptyMap(),
)

internal data class HomeRecsSlice(
    val recommendations: List<Episode>,
    val completedEpisodeIds: Set<String>,
    val isTrendingLoaded: Boolean,
    val isRecommendationsLoaded: Boolean,
    val hasDismissedImportBanner: Boolean,
    val staleRestartEnabled: Boolean = true,
    val dismissedEpisodeIds: Set<String> = emptySet(),
)

internal data class HomeBriefingSlice(
    val briefing: Briefing?,
    val briefingDismissedDate: String,
    val briefingChapters: List<cx.aswin.boxlore.core.model.Chapter>,
    val briefingDismissedForever: Boolean,
)

internal data class HomeBecauseYouLikeSlice(
    val seemsToLikePodcast: Podcast?,
    val becauseYouLikeRecommendations: List<Episode>,
    val becauseYouLikePodcasts: List<Podcast>,
    val isBecauseYouLikeLoading: Boolean,
    val isRecommendationsFallback: Boolean,
)

internal data class HomeClockContext(
    val daypart: ContentDaypart,
    val date: java.time.LocalDate,
    /** The phone's time zone ID; a change (travel) asks for Home's section again. */
    val zone: String = java.time.ZoneId.systemDefault().id,
    /** The zone's UTC offset now, in minutes; it moves at a DST change, which asks again too. */
    val offsetMinutes: Int = 0,
)
