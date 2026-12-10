package cx.aswin.boxlore.core.network.model

import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import kotlinx.serialization.Serializable

@Serializable
data class SyncRequest(val ids: List<String>)

@Serializable
data class SyncResponse(val items: List<SyncItem> = emptyList(), val error: String? = null)

@Serializable
data class SyncItem(val id: String, val latestEpisode: EpisodeItem? = null)

@Serializable
data class FeedbackRequest(
    val category: String,
    val message: String,
    val appVersion: String,
    val email: String? = null,
    val diagnostics: String? = null,
    val logs: String? = null,
)

@Serializable
data class FeedbackResponse(val success: Boolean)

@Serializable
data class RecommendationsRequest(
    val history: List<HistoryItem> = emptyList(),
    val interests: List<String> = emptyList(),
    val country: String? = null,
    val subscribedPodcastIds: List<String> = emptyList(),
    val subscribedGenres: List<String> = emptyList()
)

@Serializable
data class RecommendationSemanticFallback(
    val episodeTitle: String? = null,
    val podcastTitle: String? = null,
    val genre: String? = null,
    val description: String? = null,
)

@Serializable
data class RecommendationSeedV2(val kind: String, val id: Long, val weight: Double, val fallback: RecommendationSemanticFallback? = null,)

/**
 * Body of `POST /recommendations/v2` and `POST /v2/recommendations`, and the recommendations part of
 * a `/v2/home/bootstrap` request ([V2BootstrapRequest]).
 *
 * [contractVersion] has no default: the client JSON never encodes defaults, and the API answers 400
 * when the field is missing. Pass [CONTRACT_VERSION].
 */
@Serializable
data class RecommendationsV2Request(
    val contractVersion: Int,
    val country: String,
    val languages: List<String> = emptyList(),
    val mode: String = "home",
    val limit: Int = 60,
    val seeds: List<RecommendationSeedV2> = emptyList(),
    val interests: List<String> = emptyList(),
    val subscribedPodcastIds: List<Long> = emptyList(),
    val excludedEpisodeIds: List<Long> = emptyList(),
    val excludedPodcastIds: List<Long> = emptyList(),
) {
    companion object {
        /** The only contract version the API accepts on this body. */
        const val CONTRACT_VERSION = 2
    }
}

@Serializable
data class RecommendationsV2Response(
    val status: String = "false",
    val contractVersion: Int? = null,
    val algorithmVersion: String? = null,
    val items: List<EpisodeItem> = emptyList(),
    val isFallback: Boolean = false,
    val candidateCount: Int = 0,
)

@Serializable
data class HistoryItem(
    val podcastTitle: String,
    val episodeTitle: String,
    val podcastId: String? = null,
    val episodeId: String? = null,
    val genre: String? = null,
    val durationMs: Long? = null,
    val progressMs: Long? = null,
    val isCompleted: Boolean? = null,
    val isLiked: Boolean? = null,
    val episodeDescription: String? = null
)

@Serializable
data class BootstrapRequest(
    val country: String,
    val vibeIds: List<String>,
    val deviceUuid: String? = null,
    val recommendationsRequest: RecommendationsRequest? = null,
    val contractVersion: Int? = null,
    val intentIds: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    /**
     * Parts of the reply the app uses, from the INCLUDE_ names. Null asks for every part, which is
     * what older app versions send.
     */
    val include: List<String>? = null,
) {
    companion object {
        const val INCLUDE_BRIEFING = "briefing"
        const val INCLUDE_TRENDING = "trending"
        const val INCLUDE_CURATED_VIBES = "curatedVibes"
        const val INCLUDE_RECOMMENDATIONS = "recommendations"
    }
}

@Serializable
data class BootstrapResponse(
    val briefing: Briefing? = null,
    val briefingChapters: List<Chapter> = emptyList(),
    val trending: List<TrendingFeed> = emptyList(),
    val curatedVibes: Map<String, List<TrendingFeed>> = emptyMap(),
    val recommendations: List<EpisodeItem> = emptyList(),
    val isRecommendationsFallback: Boolean? = null,
    val contractVersion: Int? = null,
    val catalogVersion: Int? = null,
    val intentCandidates: Map<String, List<TrendingFeed>> = emptyMap(),
    val recommendationAlgorithmVersion: String? = null,
)

@Serializable
data class ContentCatalogResponse(
    val schemaVersion: Int,
    val catalogVersion: Int,
    val validForSeconds: Long,
    val dayparts: List<ContentDaypartDto> = emptyList(),
    val safeLayouts: List<String> = emptyList(),
    val intents: List<ContentIntentDto> = emptyList(),
    val fallbackIntent: ContentFallbackIntentDto? = null,
)

@Serializable
data class ContentDaypartDto(val id: String, val startMinute: Int, val endMinute: Int,)

@Serializable
data class ContentIntentDto(
    val id: String,
    val titleKey: String,
    val titleFallback: String,
    val subtitleKey: String,
    val subtitleFallback: String,
    val icon: String,
    val surfaces: List<String>,
    val dayparts: List<String>,
    val providerQueryRef: String,
    val layout: String,
    /** A layout older builds know, used when they don't know [layout]; without one they skip the intent. */
    val fallbackLayout: String? = null,
    val refreshPolicy: String? = null,
    val minCandidates: Int,
    val maxCandidates: Int,
    val freshnessDays: Int,
    val durationMinutes: ContentDurationRangeDto? = null,
    val diversity: ContentDiversityDto,
    val quality: ContentQualityDto = ContentQualityDto(),
)

@Serializable
data class ContentDurationRangeDto(val min: Int, val max: Int,)

@Serializable
data class ContentDiversityDto(val maxPerShow: Int, val minDistinctShows: Int,)

@Serializable
data class ContentQualityDto(val minSemanticScore: Double = 0.0, val unseenShowReserve: Double = 0.0,)

@Serializable
data class ContentFallbackIntentDto(
    val id: String,
    val titleKey: String,
    val titleFallback: String,
    val subtitleKey: String,
    val subtitleFallback: String,
    val icon: String,
    val layout: String,
)

@Serializable
data class BecauseYouLikeRequest(
    val podcastTitle: String,
    val podcastDescription: String,
    val excludePodcastId: String? = null,
    val country: String? = null,
    /** The listener's languages (D9); `EnglishOffInterceptor` adds `englishOff` when they leave English out. */
    val languages: List<String>? = null,
)

@Serializable
data class BecauseYouLikeResponse(
    val status: String,
    val podcasts: List<TrendingFeed> = emptyList(),
    val episodes: List<EpisodeItem> = emptyList()
)
