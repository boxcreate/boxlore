package cx.aswin.boxlore.feature.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.EpisodeStatus
import cx.aswin.boxlore.core.model.Podcast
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
    /** The show's latest episode, always the first row. */
    val latestEpisodeId: String? = null,
    /** In a show heard in order, the episode to play next. */
    val nextEpisodeId: String? = null,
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

/** How a time-of-day row draws its shows; the built-in rows are all [EPISODE_RAIL]. */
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
    /** Stable row ID: the mood's ID for a built-in row, the server row's ID otherwise. Never shown. */
    val providerId: String,
    /** The English title: shown when the app has no translation ([titleRes]); analytics records it. */
    val title: String,
    val subtitle: String,
    val icon: HomeEditorialIcon,
    val podcasts: List<Podcast>,
    val layout: HomeEditorialRowLayout = HomeEditorialRowLayout.EPISODE_RAIL,
    /** The app's translated title, shown instead of [title]; null when the app has none. */
    @StringRes val titleRes: Int? = null,
    /** An outline sent by boxlore's server, drawn instead of [icon]. */
    val outline: ImageVector? = null,
    /** The collection the row's shows come from; analytics reports it. A mood row's is its ID. */
    val vibeId: String = providerId,
)

/**
 * The header of a time-of-day section from boxlore's server: the app's translated title
 * ([titleRes]) or the English [titleFallback], and what leads it ([leading]).
 */
@Immutable
data class HomeSectionHeaderUi(
    @StringRes val titleRes: Int?,
    /** The English title; analytics records it as `time_block_title` whatever the app language. */
    val titleFallback: String,
    val leading: HomeSectionLeading,
)

/** What leads a section header, in the 32dp spot of the animated daypart mark. */
@Immutable
sealed interface HomeSectionLeading {
    /** One of the four animated marks. */
    data class Mark(val daypart: ContentDaypart) : HomeSectionLeading

    /** A still icon: a built-in [icon], or the server's [outline] drawn instead of it. */
    data class Still(val icon: HomeEditorialIcon, val outline: ImageVector? = null) : HomeSectionLeading

    /** The mark of the phone's own time of day (a mark this build doesn't know, sent alone). */
    data object LocalDaypart : HomeSectionLeading
}

/**
 * Where Home's time-of-day section came from, as analytics records it (`section_source`): the
 * server, or the built-in section and why.
 */
enum class HomeSectionSource(val analyticsValue: String) {
    SERVER("server"),
    BUILT_IN_SWITCH_OFF("built_in_switch_off"),
    BUILT_IN_USE_BUILT_IN("built_in_use_built_in"),
    BUILT_IN_TIMEOUT("built_in_timeout"),
    BUILT_IN_ERROR("built_in_error"),
    BUILT_IN_REFUSED("built_in_refused"),
    BUILT_IN_TOO_FEW_ROWS("built_in_too_few_rows"),
    BUILT_IN_CLOCK_MISMATCH("built_in_clock_mismatch"),
    BUILT_IN_BACKOFF("built_in_backoff"),
}

/**
 * The section analytics reports with the time of day: the server's [sectionId] (null for the
 * built-in section, reported as `built_in_<daypart>`) and where it came from.
 */
@Immutable
data class HomeSectionAnalytics(val sectionId: String? = null, val source: HomeSectionSource = HomeSectionSource.BUILT_IN_SWITCH_OFF,) {
    /** `section_id`: the server's ID, or `built_in_<daypart>` for the built-in section shown at [daypart]. */
    fun sectionIdAt(daypart: ContentDaypart): String = sectionId ?: "built_in_${daypart.name.lowercase()}"
}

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
    /** The server section's header above [editorialRows]; null for the built-in greeting. */
    val sectionHeader: HomeSectionHeaderUi? = null,
    /** What analytics reports about the section; null while Home waits for the server's first answer. */
    val sectionAnalytics: HomeSectionAnalytics? = HomeSectionAnalytics(),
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
