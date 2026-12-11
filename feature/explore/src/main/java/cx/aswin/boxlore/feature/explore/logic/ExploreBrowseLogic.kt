package cx.aswin.boxlore.feature.explore.logic

import androidx.annotation.StringRes
import cx.aswin.boxlore.core.catalog.content.CuratedMoods
import cx.aswin.boxlore.core.catalog.content.SectionRowStrings
import cx.aswin.boxlore.core.catalog.homesection.HomeSection
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast

/**
 * One For you chip: its collection ([vibeId]), the app's translated title ([titleRes]) or the
 * English one the server sent ([titleFallback]), and the icon name a server row carries.
 */
data class ExploreMoodChip(
    val vibeId: String,
    @StringRes val titleRes: Int?,
    val titleFallback: String,
    val iconName: String? = null,
)

/**
 * Pure Explore browse helpers extracted from [cx.aswin.boxlore.feature.explore.ExploreViewModel].
 */
object ExploreBrowseLogic {
    /**
     * For you's mood chips, one per collection. With Home's stored section from boxlore's server
     * ([section]), the rows Home draws lead, in Home's order, so Home's See all lands on chips that
     * match its rows; then the curated moods, the current time of day first, as Home's built-in
     * rows and Android Auto use them.
     */
    fun moodChips(hourOfDay: Int, section: HomeSection? = null): List<ExploreMoodChip> {
        val sectionChips =
            section?.drawableRows().orEmpty().map { row ->
                ExploreMoodChip(row.vibe, SectionRowStrings.forKey(row.titleKey), row.titleFallback, row.icon?.name)
            }
        val moodChips = CuratedMoods.forHourOfDay(hourOfDay).map { mood -> ExploreMoodChip(mood.id, mood.titleRes, mood.title) }
        return (sectionChips + moodChips).distinctBy(ExploreMoodChip::vibeId)
    }

    fun filterPodcastsBySubstring(query: String, podcasts: Collection<Podcast>): List<Podcast> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return podcasts.filter { podcast ->
            podcast.title.contains(trimmed, ignoreCase = true) ||
                podcast.artist.contains(trimmed, ignoreCase = true)
        }.sortedBy { it.title }
    }

    fun <T> mergeUniqueById(existing: List<T>, incoming: List<T>, idOf: (T) -> String): List<T> {
        val existingIds = existing.map(idOf).toSet()
        return existing + incoming.filter { idOf(it) !in existingIds }
    }

    fun projectDisplayList(podcasts: List<Podcast>): List<Podcast> =
        cx.aswin.boxlore.core.designsystem.list.LazyListKeyPolicy.deduplicateById(podcasts) { it.id }

    fun projectGridItems(
        displayList: List<Podcast>,
        isSearching: Boolean,
        hasCurrentVibe: Boolean,
    ): List<Podcast> =
        if (!isSearching && displayList.isNotEmpty() && !hasCurrentVibe) {
            displayList.drop(1)
        } else {
            displayList
        }

    fun filterAlsoFound(
        alsoFound: List<Podcast>,
        catalog: List<Podcast>,
    ): List<Podcast> {
        val catalogIds = catalog.mapNotNull { it.id.trim().takeIf(String::isNotEmpty) }.toSet()
        val filtered = alsoFound.filter { it.id.trim().takeIf(String::isNotEmpty) !in catalogIds }
        return cx.aswin.boxlore.core.designsystem.list.LazyListKeyPolicy.deduplicateById(filtered) { it.id }
    }

    fun episodeToSearchPodcast(episode: Episode): Podcast = Podcast(
        id = episode.podcastId.orEmpty(),
        title = episode.podcastTitle.orEmpty(),
        artist = episode.podcastArtist.orEmpty(),
        imageUrl = episode.podcastImageUrl ?: episode.imageUrl.orEmpty(),
        genre = episode.podcastGenre.orEmpty(),
        latestEpisode = episode,
    )
}
