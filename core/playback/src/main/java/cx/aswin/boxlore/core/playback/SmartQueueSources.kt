package cx.aswin.boxlore.core.playback

import android.content.Context
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.catalog.SubscriptionRepository
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.database.isDismissed
import cx.aswin.boxlore.core.domain.ports.HistoryRecommendationSource
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.withoutHiddenShowEpisodes
import cx.aswin.boxlore.core.model.withoutHiddenShows
import cx.aswin.boxlore.core.network.model.HistoryItem
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Data-access seam for [DefaultSmartQueueEngine].
 *
 * The engine only talks to this interface so the tier/ranking logic stays a pure
 * JVM component that can be unit-tested with hand-rolled fakes. Production code
 * uses [DefaultSmartQueueSources], which wraps the real repositories and DAOs.
 */
@Suppress("TooManyFunctions") // One read per kind of candidate the engine considers.
interface SmartQueueSources : HistoryRecommendationSource {
    suspend fun getEpisodes(podcastId: String): List<Episode>

    /** Same-show continuation around [aroundEpisodeId], bounded to ~200. */
    suspend fun getEpisodesAround(podcastId: String, aroundEpisodeId: String, preferredSort: String? = null,): List<Episode> = getEpisodes(podcastId)

    /**
     * Returns a bounded newest-first slice for cross-show queue fallback.
     *
     * Unlike same-show continuation, Tier 2 needs only one usable episode. Keeping
     * this separate prevents a large local RSS catalog from being materialized and
     * sorted during every queue refill.
     */
    suspend fun getQueueCandidates(podcastId: String, limit: Int,): List<Episode> = getEpisodes(podcastId).take(limit)

    suspend fun getPodcastDetails(podcastId: String): Podcast?

    suspend fun getSubscribedPodcasts(): List<Podcast>

    suspend fun getCompletedEpisodeIds(): Set<String>

    /** Archived IDs as projected; the queue never picks them. */
    suspend fun getDismissedEpisodeIds(): Set<String> = emptySet()

    suspend fun getRecentlyPlayedPodcastIds(sinceMs: Long): Set<String>

    suspend fun getResumeCandidates(): List<ListeningHistoryEntity>

    suspend fun getRecentHistory(limit: Int): List<ListeningHistoryEntity>

    /** Normalized user region code (e.g. "us", "in"), used for trending + recommendations. */
    suspend fun getRegion(): String

    /** Genres the user picked during onboarding. */
    suspend fun getInterests(): List<String>

    // getHistoryForRecommendations inherited from HistoryRecommendationSource

    suspend fun getPersonalizedRecommendations(
        history: List<HistoryItem>,
        interests: List<String>,
        country: String?,
        subscribedPodcastIds: List<String>,
        subscribedGenres: List<String>,
    ): List<Episode>

    suspend fun getSimilarEpisodes(
        episodeId: String,
        podcastId: String,
        title: String,
        description: String,
        podcastTitle: String,
        country: String?,
    ): List<Episode>

    suspend fun getTrendingPodcasts(country: String, category: String?,): List<Podcast>
}

@Suppress("TooManyFunctions")
class DefaultSmartQueueSources(
    private val context: Context,
    private val database: BoxLoreDatabase,
    private val podcastRepository: PodcastRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : SmartQueueSources {
    override suspend fun getEpisodes(podcastId: String): List<Episode> = podcastRepository.getEpisodeWindow(podcastId)

    override suspend fun getEpisodesAround(podcastId: String, aroundEpisodeId: String, preferredSort: String?,): List<Episode> = podcastRepository.getEpisodeWindow(
        feedId = podcastId,
        aroundEpisodeId = aroundEpisodeId,
        sort = preferredSort ?: "newest",
    )

    override suspend fun getQueueCandidates(podcastId: String, limit: Int,): List<Episode> {
        val page =
            podcastRepository.getEpisodesPaginated(
                feedId = podcastId,
                limit = limit,
                offset = 0,
                sort = "newest",
            )
        return page.episodes.take(limit)
    }

    override suspend fun getPodcastDetails(podcastId: String): Podcast? = podcastRepository.getPodcastDetails(podcastId)

    override suspend fun getSubscribedPodcasts(): List<Podcast> = subscriptionRepository.subscribedPodcasts.first()

    /** Completed IDs as projected: an episode stored under several IDs is completed under all of them or none. */
    override suspend fun getCompletedEpisodeIds(): Set<String> {
        val completed = database.listeningHistoryDao().getCompletedEpisodeIds()
        return database.episodeListenerStore().projectCompletedIds(completed)
    }

    override suspend fun getDismissedEpisodeIds(): Set<String> = database.episodeListenerStore().dismissedIds()

    override suspend fun getRecentlyPlayedPodcastIds(sinceMs: Long): Set<String> = database.listeningHistoryDao().getRecentlyPlayedPodcasts(sinceMs).toSet()

    /** Resume candidates with each episode once and its projected state. */
    override suspend fun getResumeCandidates(): List<ListeningHistoryEntity> =
        database.episodeListenerStore().projectRows(database.listeningHistoryDao().getResumeItemsList()) { !it.isCompleted && it.progressMs > 0 && !it.isDismissed }

    /**
     * Recent history with each episode once and its projected state: the newest rows and the newest
     * real listening, so episodes only marked played can't push the listening out of ranking.
     */
    override suspend fun getRecentHistory(limit: Int): List<ListeningHistoryEntity> =
        database.episodeListenerStore().projectRows(database.listeningHistoryDao().getRecentHistoryWithListeningList(limit))

    override suspend fun getRegion(): String = try {
        userPreferencesRepository.regionStream.first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "us"
    }

    override suspend fun getInterests(): List<String> = try {
        BoxcastPrefs(context).getUserGenres().toList()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Same shaping as PlaybackRepository.getHistoryForRecommendations: recent meaningful
     * listens (>= 60s progress or naturally completed), excluding manual/bulk completions and
     * archived episodes.
     */
    override suspend fun getHistoryForRecommendations(limit: Int): List<HistoryItem> {
        val podcastDao = database.podcastDao()
        val rawHistory = database.episodeListenerStore().projectRows(database.listeningHistoryDao().getRecommendationHistoryList(limit * 3)) { !it.isDismissed }
        val filtered =
            rawHistory
                .filter { entity ->
                    !entity.isManualCompletion &&
                        !entity.isBulkCompletion &&
                        (entity.progressMs >= 60_000L || entity.isCompleted)
                }.take(limit)
        val genreByPodcastId =
            if (filtered.isEmpty()) {
                emptyMap()
            } else {
                podcastDao
                    .getPodcastsByIds(filtered.map { it.podcastId }.distinct())
                    .associate { it.podcastId to it.genre }
            }
        return filtered.map { entity ->
            HistoryItem(
                podcastTitle = entity.podcastName,
                episodeTitle = entity.episodeTitle,
                podcastId = entity.podcastId,
                episodeId = entity.episodeId,
                genre = genreByPodcastId[entity.podcastId],
                durationMs = entity.durationMs,
                progressMs = entity.progressMs,
                isCompleted = entity.isCompleted,
                isLiked = entity.isLiked,
                episodeDescription = entity.episodeDescription,
            )
        }
    }

    override suspend fun getPersonalizedRecommendations(
        history: List<HistoryItem>,
        interests: List<String>,
        country: String?,
        subscribedPodcastIds: List<String>,
        subscribedGenres: List<String>,
    ): List<Episode> {
        val languages =
            try {
                userPreferencesRepository.contentLanguagesStream.first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        return podcastRepository.getPersonalizedRecommendations(
            history = history,
            interests = interests,
            country = country,
            subscribedPodcastIds = subscribedPodcastIds,
            subscribedGenres = subscribedGenres,
            languages = languages,
        ).withoutHiddenShowEpisodes(hiddenShowIds())
    }

    override suspend fun getSimilarEpisodes(
        episodeId: String,
        podcastId: String,
        title: String,
        description: String,
        podcastTitle: String,
        country: String?,
    ): List<Episode> {
        val languages =
            try {
                userPreferencesRepository.contentLanguagesStream.first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        return podcastRepository.getSimilarEpisodes(
            cx.aswin.boxlore.core.catalog.SimilarEpisodesQuery(
                episodeId = episodeId,
                podcastId = podcastId,
                title = title,
                description = description,
                podcastTitle = podcastTitle,
                country = country,
                languages = languages,
            ),
        ).withoutHiddenShowEpisodes(hiddenShowIds())
    }

    override suspend fun getTrendingPodcasts(country: String, category: String?,): List<Podcast> =
        podcastRepository.getTrendingPodcasts(country = country, category = category).withoutHiddenShows(hiddenShowIds())

    /** The hidden shows, or none when they can't be read: Smart Queue never adds their episodes. */
    private suspend fun hiddenShowIds(): Set<String> = try {
        userPreferencesRepository.hiddenShows.matchIds()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptySet()
    }
}
