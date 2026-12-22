package cx.aswin.boxlore.feature.explore

import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.network.model.DailyCuriosityDto

data class LearnCuriosityCard(
    val episodeId: String,
    val question: String,
    val explanation: String?,
    val curiosityScore: Int,
    val episodeTitle: String,
    val podcastTitle: String?,
    val imageUrl: String?,
    val feedImage: String?,
    val podcastId: String?,
    val audioUrl: String?,
    val duration: Int,
    val description: String?,
)

fun DailyCuriosityDto.toLearnCuriosityCard(): LearnCuriosityCard {
    val episode = episode
    return LearnCuriosityCard(
        episodeId = episode.id.toString(),
        question = question,
        explanation = explanation,
        curiosityScore = curiosityScore ?: 0,
        episodeTitle = episode.title,
        podcastTitle = episode.feedTitle,
        imageUrl = episode.image,
        feedImage = episode.feedImage,
        podcastId = episode.feedId?.toString(),
        audioUrl = episode.enclosureUrl,
        duration = episode.duration ?: 0,
        description = episode.description,
    )
}

fun LearnHistoryEntry.toLearnCuriosityCard(): LearnCuriosityCard = LearnCuriosityCard(
    episodeId = episodeId,
    question = question,
    explanation = explanation,
    curiosityScore = curiosityScore,
    episodeTitle = episodeTitle,
    podcastTitle = podcastTitle,
    imageUrl = imageUrl,
    feedImage = feedImage,
    podcastId = podcastId,
    audioUrl = audioUrl,
    duration = duration,
    description = description,
)

fun LearnCuriosityCard.toEpisode(): Episode = Episode(
    id = episodeId,
    title = episodeTitle,
    description = description.orEmpty(),
    audioUrl = audioUrl.orEmpty(),
    imageUrl = artworkSources.firstOrNull(),
    podcastImageUrl = loreArtworkSources(feedImage, imageUrl).firstOrNull(),
    podcastTitle = podcastTitle,
    podcastId = podcastId,
    duration = duration,
)

internal fun loreArtworkSources(imageUrl: String?, feedImage: String?): List<String> =
    listOfNotNull(imageUrl, feedImage).map(String::trim).filter(String::isNotEmpty).distinct()

internal val LearnCuriosityCard.artworkSources: List<String>
    get() = loreArtworkSources(imageUrl, feedImage)

/** An episode's length in whole minutes, rounded up (never 0), or null when it isn't known. */
internal fun loreDurationMinutes(durationSeconds: Int): Int? =
    if (durationSeconds <= 0) null else (durationSeconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE

private const val SECONDS_PER_MINUTE = 60
