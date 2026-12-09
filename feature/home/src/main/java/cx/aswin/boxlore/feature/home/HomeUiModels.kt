package cx.aswin.boxlore.feature.home

import androidx.compose.runtime.Immutable
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.logic.HomeServerRows
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class SmartHeroItem(
    val type: HeroType,
    val podcast: Podcast,
    val label: String,
    val description: String? = null,
    val gridItems: List<Podcast> = emptyList(), // For RESUME_GRID
)

enum class HeroType { RESUME, RESUME_GRID, JUMP_BACK_IN, NEW_EPISODES_GRID, SPOTLIGHT }

/** How the selected show's episode list on Home stands, beside its episodes. */
@Immutable
data class SelectedShowStatus(
    /** Nothing is left to hear, so the list holds the show's latest episodes. */
    val caughtUp: Boolean = false,
    /** The last load failed with nothing to show. */
    val loadFailed: Boolean = false,
    /** The show's two newest episodes, the only ones that can carry the NEW tag. */
    val newestEpisodeIds: Set<String> = emptySet(),
)

enum class HomeEditorialIcon {
    HEADLINES,
    UPLIFTING,
    BUSINESS,
    SCIENCE,
    TECHNOLOGY,
    CREATIVITY,
    COMEDY,
    SCREEN,
    SPORTS,
    TRUE_CRIME,
    HISTORY,
    MYSTERY,
    COMMUTE,
    LEARNING,
    CONVERSATION,
    EXPLORE,
}

/** How a time-of-day row draws its shows; the bundled rows are all [EPISODE_RAIL]. */
enum class HomeEditorialRowLayout {
    /** A rail of episode cards, one per show's latest episode. */
    EPISODE_RAIL,

    /** A rail of show cards. */
    PODCAST_RAIL,

    /** A short list of episode rows. */
    COMPACT_LIST,
}

@Immutable
data class HomeEditorialRow(
    /**
     * Stable row ID: the bundled mood's provider ID, or the catalog intent's ID for a row from
     * boxlore's server. Analytics report it; never shown in listener-facing copy.
     */
    val providerId: String,
    val title: String,
    val subtitle: String,
    val icon: HomeEditorialIcon,
    val podcasts: List<Podcast>,
    val layout: HomeEditorialRowLayout = HomeEditorialRowLayout.EPISODE_RAIL,
    /** How many rows a compact list's skeleton holds while it loads: the most the list can show. */
    val listRows: Int = HomeServerRows.COMPACT_LIST_ROWS,
)

@Immutable
data class HomeUiState(
    val heroItems: List<SmartHeroItem>,
    val latestEpisodes: List<Podcast> = emptyList(), // "Latest" Section (Smart: Unplayed → In Progress → Completed)
    val unplayedEpisodeCount: Int = 0, // Badge count for "New Episodes" header
    val completedEpisodeCount: Int = 0,
    val subscribedPodcasts: List<Podcast> = emptyList(), // "Your Shows" Section
    val selectedCategory: String? = null, // Null = "For You"
    val discoveryGreeting: DiscoveryGreeting = discoveryGreetingFor(ContentDaypart.MORNING),
    val discoverPodcasts: List<Podcast>,
    val recommendations: List<Episode> = emptyList(), // Personalized recommendations from Qdrant
    val isLoading: Boolean = false, // Initial full-screen loader
    val isFilterLoading: Boolean = false, // Inline loader when switching genres
    val isError: Boolean = false,
    val selectedPodcastId: String? = null,
    val selectedPodcastEpisodes: List<Episode> = emptyList(),
    val selectedShowStatus: SelectedShowStatus = SelectedShowStatus(),
    val isSelectedPodcastLoading: Boolean = false,
    val isSelectedRssRefreshing: Boolean = false,
    val episodePlaybackState: Map<String, Pair<EpisodeStatus, Float>> = emptyMap(),
    val softExpireProgressEpisodeIds: Set<String> = emptySet(),
    val showImportBanner: Boolean = false,
    val briefing: Briefing? = null,
    val briefingChapters: List<cx.aswin.boxlore.core.model.Chapter> = emptyList(),
    val isRecommendationsLoading: Boolean = true,
    val seemsToLikePodcast: Podcast? = null,
    val becauseYouLikeRecommendations: List<Episode> = emptyList(),
    val becauseYouLikePodcasts: List<Podcast> = emptyList(),
    val isBecauseYouLikeLoading: Boolean = false,
    val isRecommendationsFallback: Boolean = true,
    val editorialRows: List<HomeEditorialRow> = emptyList(),
    val isEditorialRowsLoading: Boolean = true,
    val pinnedPodcastIds: Set<String> = emptySet(),
    /**
     * The rows boxlore's server planned, shown as skeletons while they load (their shows are
     * empty); null for the bundled rows, whose skeletons follow the time of day.
     */
    val editorialRowSkeletons: List<HomeEditorialRow>? = null,
)

/**
 * Shared switching state observable from any composable.
 * Used by MainActivity to hide the mini player during mode switch animation.
 */
object ModeSwitchState {
    private val _isSwitching = MutableStateFlow(false)
    val isSwitching: StateFlow<Boolean> = _isSwitching.asStateFlow()

    fun start() {
        _isSwitching.value = true
    }

    fun finish() {
        _isSwitching.value = false
    }
}
