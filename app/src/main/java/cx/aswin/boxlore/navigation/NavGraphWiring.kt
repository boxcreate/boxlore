package cx.aswin.boxlore.navigation

import android.annotation.SuppressLint
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.ui.libraryimport.OpmlImportState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// PixelPlayer-inspired transition specs (same values as MainActivity)
private const val TRANSITION_DURATION = 350
private val TRANSITION_EASING = FastOutSlowInEasing

// ---------------------------------------------------------------------------
// Navigation route constants
// ---------------------------------------------------------------------------

/** Nav graph route pattern for the Explore tab root; a link's `query` opens it searching ([applyExploreLinkQuery]). */
internal const val ExploreTabRoutePattern =
    "explore?category={category}&entryPoint={entryPoint}&tab={tab}&query={query}"

/** Concrete explore navigation target used by the bottom-nav tab. */
internal const val ExploreBottomNavRoute = "explore?entryPoint=bottom_nav"

/** File-local navigation path constants (exact string targets / prefixes). */
internal object NavRoutes {
    const val LIBRARY_DOWNLOADS = "library/downloads"
    const val LIBRARY_SUBSCRIPTIONS = "library/subscriptions"
    const val LIBRARY_DOWNLOADS_SETTINGS = "library/downloads/settings"
    const val LIBRARY_PLAYLISTS = "library/playlists"
    const val LIBRARY_PLAYLIST = "library/playlists/{playlistId}"

    fun libraryPlaylist(playlistId: String) = "library/playlists/${android.net.Uri.encode(playlistId)}"
}

internal fun bottomNavTabRoutePattern(tab: String): String? = when (tab) {
    "home" -> "home"
    "learn" -> "learn"
    "explore" -> ExploreTabRoutePattern
    "library" -> "library"
    else -> null
}

/**
 * Snapshot of the nav back stack for bottom-tab highlighting on overlay routes.
 * Uses the library-group API because Navigation Compose exposes no public full-stack accessor.
 */
@SuppressLint("RestrictedApi")
internal fun snapshotNavBackStack(navController: NavController): List<androidx.navigation.NavBackStackEntry> = navController.currentBackStack.value

/**
 * Resolves which bottom-nav tab owns the current screen.
 * Overlays like settings/debug/podcast detail inherit the tab beneath them.
 */
internal fun resolveBottomNavTab(currentRoute: String?, backStack: List<androidx.navigation.NavBackStackEntry>,): String {
    val route = currentRoute ?: return "home"
    return ownerBottomNavTab(route) ?: when {
        route.startsWith("settings") ||
            route.startsWith("debug") ||
            route.startsWith("podcast") ||
            route.startsWith("episode") ||
            route.startsWith(CAMPAIGN_ROUTE_PREFIX) ||
            route.startsWith("briefing") -> resolveBottomNavTabFromBackStack(backStack)
        else -> "home"
    }
}

/** Overlay screens inherit the tab of the nearest bottom-nav entry beneath them. */
internal fun resolveBottomNavTabFromBackStack(backStack: List<androidx.navigation.NavBackStackEntry>,): String {
    for (i in backStack.size - 2 downTo 0) {
        val prior = backStack.getOrNull(i)?.destination?.route ?: continue
        ownerBottomNavTab(prior)?.let { return it }
    }
    return "home"
}

/** The tab whose own pages include [route], its first page or one inside it; null for a screen that opens over any tab. */
internal fun ownerBottomNavTab(route: String): String? = when {
    route == "home" -> "home"
    route.startsWith("learn") -> "learn"
    route.startsWith("explore") -> "explore"
    route.startsWith("library") -> "library"
    else -> null
}

/**
 * Resolves whether the bottom navigation bar should be visible.
 *
 * Rules:
 * - Hidden if onboarding is not completed.
 * - Hidden while on the player or a full-window route ([isFullWindowRoute]).
 * - Hidden if the current destination was opened from onboarding (e.g. account setup).
 */
internal fun shouldShowBottomNav(
    onboardingCompleted: Boolean,
    currentRoute: String?,
    isFromOnboarding: Boolean,
): Boolean {
    val route = currentRoute ?: return false
    return onboardingCompleted &&
        !route.startsWith("player") &&
        !isFullWindowRoute(route) &&
        !isFromOnboarding
}

/**
 * A route that takes the whole window (the welcome screen and the rest of setup, or a campaign page):
 * no navigation bar, rail or player chrome over it, also while an episode is loaded.
 */
internal fun isFullWindowRoute(route: String?): Boolean = route == ECHO_ROUTE || route.isCampaignRoute()

/** Restored playback may become available during sign-in; account UI still owns the viewport. */
internal fun shouldShowPlayerChrome(isAccountActive: Boolean, isFromOnboarding: Boolean, isSupportActive: Boolean, isModeSwitching: Boolean): Boolean =
    !isAccountActive && !isFromOnboarding && !isSupportActive && !isModeSwitching

/**
 * Resolves whether an import or settings navigation originated from onboarding.
 * False if onboarding was already completed or if triggered from the Home banner.
 */
internal fun resolveIsFromOnboarding(
    onboardingCompleted: Boolean,
    opmlImportSource: String?,
): Boolean = !onboardingCompleted && opmlImportSource != "home_import_banner"

// ---------------------------------------------------------------------------
// Settings state grouping (reduces parameter count on BoxLoreNavHost)
// ---------------------------------------------------------------------------

/** Read-only snapshot of user-preference values needed by the settings route. */
data class NavSettingsState(
    val currentRegion: String,
    val contentLanguages: List<String>,
    val contentEnglishOff: Boolean = false,
    val themeConfig: String,
    val useDynamicColor: Boolean,
    val themeBrand: String,
    val surfaceStyle: String,
    val fontRoundness: String,
    val navigationStyle: String,
    val openAppTo: String,
    val skipBehavior: String,
    val skipBeginningMs: Long,
    val skipEndingMs: Long,
    val seekBackwardMs: Long,
    val seekForwardMs: Long,
    val hideCompletedInHome: Boolean,
    val hideCompletedInSubs: Boolean,
    val hideCompletedInShowDetails: Boolean,
    val restartForgottenEpisodes: Boolean,
    val sameShowQueueOnly: Boolean,
    val homeShortcutsInLibrary: Boolean,
    val widgetAppearance: String,
    val widgetShowsArtwork: String,
    val exploreDefaultTab: String,
    val subscriptionsDefaultTab: String,
    val subscriptionsTabStyle: String = cx.aswin.boxlore.core.prefs.SubscriptionsTabStyle.TOP,
    val miniPlayerSeekButtonsEnabled: Boolean = false,
    val artworkColorsEnabled: Boolean = true,
    val navigationBlurLevel: String = cx.aswin.boxlore.core.prefs.NavigationBlurLevel.DEFAULT,
    val heroCardStyle: String = cx.aswin.boxlore.core.prefs.HeroCardStyle.DEFAULT,
    val heroCoverShade: String = cx.aswin.boxlore.core.prefs.HeroCoverShade.UNSET,
    val heroTideProgress: String = cx.aswin.boxlore.core.prefs.HeroTideProgress.DEFAULT,
    val savedCustomTheme: cx.aswin.boxlore.core.prefs.ThemeSelection? = null,
    val fullPlayerStyle: String = cx.aswin.boxlore.core.prefs.FullPlayerStyle.STANDARD,
    val discoverySections: cx.aswin.boxlore.core.prefs.DiscoverySections = cx.aswin.boxlore.core.prefs.DiscoverySections(),
)

/** Callbacks for OPML import state owned by MainActivity. */
data class NavOpmlCallbacks(
    val importState: OpmlImportState,
    val onImportStateChange: (OpmlImportState) -> Unit,
    val triggerKey: Long,
    val onTriggerKeyChange: (Long) -> Unit,
    val onSourceChange: (String) -> Unit,
    val performJsonImport: (android.net.Uri) -> Unit,
)

/** Activity-owned session flags and objects needed by multiple destinations. */
data class NavHostSession(
    val onboardingCompleted: Boolean,
    val onOnboardingCompleted: () -> Unit,
    val onInitialHomeContentReady: () -> Unit,
    val onboardingViewModel: cx.aswin.boxlore.feature.onboarding.OnboardingViewModel,
    val hasDeepLink: Boolean,
    /**
     * True when cold start opened Subscriptions or Downloads via the open-app-to pref.
     * Cleared after Back navigates to Home.
     */
    val openedToLandingOnLaunch: androidx.compose.runtime.MutableState<Boolean>,
    val currentEpisode: Episode?,
    val miniPlayerPadding: androidx.compose.ui.unit.Dp,
    val hasSeenMarkPlayedTip: Boolean,
    val appInstanceId: String?,
)

/** Activity-owned action callbacks used across nav destinations. */
data class NavHostActions(
    val onLoreQueueConflictEpisode: (Episode) -> Unit,
    val queueLoreEpisode: (Episode) -> Unit,
    val onShowFeedbackSheet: () -> Unit,
    val onSubmitFeedback: suspend (String, String, String, String) -> Boolean,
    val onSupportPageVisibilityChanged: (Boolean) -> Unit = {},
    val onAccountPageVisibilityChanged: (Boolean) -> Unit = {},
)

/** Internal wiring bag shared by NavGraphBuilder destination helpers. */
@Suppress("LongParameterList")
internal class NavGraphWiring(
    val navController: NavHostController,
    val application: BoxLoreApplication,
    val session: NavHostSession,
    val actions: NavHostActions,
    val opmlCallbacks: NavOpmlCallbacks,
    val settingsState: NavSettingsState,
    val scope: kotlinx.coroutines.CoroutineScope,
    val context: android.content.Context,
    val isOnline: Boolean,
    val isSyncingSmartDownloads: androidx.compose.runtime.MutableState<Boolean>,
    val tabletNavigation: TabletDetailNavigation? = null,
) {
    fun navigate(route: String, options: androidx.navigation.NavOptionsBuilder.() -> Unit = {}) {
        tabletNavigation?.navigate(navController, route, options) ?: navController.navigate(route, options)
    }
    val container get() = application.container
    val database get() = container.database
    val podcastRepository get() = container.podcastRepository
    val playbackRepository get() = container.playbackRepository
    val downloadRepository get() = container.downloadRepository
    val subscriptionRepository get() = container.subscriptionRepository
    val userPrefs get() = container.userPreferencesRepository
    val queueManager get() = container.queueManager
    val smartDownloadManager get() = container.smartDownloadManager
    val folderRepository get() = container.folderRepository
    val playlistRepository get() = container.playlistRepository
}

// ---------------------------------------------------------------------------
// Route-index + transition helpers
// ---------------------------------------------------------------------------

internal fun getRouteIndex(route: String?): Int {
    if (route == null) return 0
    if (route == "home") return 0
    if (route.startsWith("explore")) return 1
    if (route == "library" || route.startsWith(NavRoutes.LIBRARY_SUBSCRIPTIONS)) return 2
    if (route.startsWith("learn")) return 3
    // Above every tab and below the screens a campaign page opens, so both directions slide as details.
    if (route.startsWith(CAMPAIGN_ROUTE_PREFIX)) return 9
    if (route.startsWith("podcast/")) return 10
    if (route.startsWith("episode/")) return 11
    if (route.startsWith("briefing")) return 11
    if (route.startsWith("library/")) return 12
    return 0
}

internal fun isTabToTab(fromRoute: String?, toRoute: String?): Boolean {
    if (fromRoute.isCampaignRoute() || toRoute.isCampaignRoute()) return false
    val fromIndex = getRouteIndex(fromRoute)
    val toIndex = getRouteIndex(toRoute)
    return fromIndex < 10 && toIndex < 10
}

/** The campaign page route (`campaign/…`): a full-screen detail, never a tab. */
internal const val CAMPAIGN_ROUTE_PREFIX = "campaign/"

private fun String?.isCampaignRoute(): Boolean = this?.startsWith(CAMPAIGN_ROUTE_PREFIX) == true

internal fun navEnterTransition(fromRoute: String?, toRoute: String?,): androidx.compose.animation.EnterTransition {
    val fromIndex = getRouteIndex(fromRoute)
    val toIndex = getRouteIndex(toRoute)
    return if (toIndex > fromIndex) {
        slideInHorizontally(
            animationSpec = tween(TRANSITION_DURATION, easing = TRANSITION_EASING),
            initialOffsetX = { it },
        )
    } else {
        slideInHorizontally(
            animationSpec = tween(TRANSITION_DURATION, easing = TRANSITION_EASING),
            initialOffsetX = { -it },
        )
    }
}

internal fun navExitTransition(fromRoute: String?, toRoute: String?,): androidx.compose.animation.ExitTransition {
    val fromIndex = getRouteIndex(fromRoute)
    val toIndex = getRouteIndex(toRoute)
    return if (isTabToTab(fromRoute, toRoute)) {
        if (toIndex > fromIndex) {
            slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it }
        } else {
            slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it }
        }
    } else if (toIndex > fromIndex) {
        slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it / 3 } +
            fadeOut(tween(TRANSITION_DURATION, easing = TRANSITION_EASING))
    } else {
        slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it / 3 } +
            fadeOut(tween(TRANSITION_DURATION, easing = TRANSITION_EASING))
    }
}

internal fun navPopEnterTransition(fromRoute: String?, toRoute: String?,): androidx.compose.animation.EnterTransition {
    val fromIndex = getRouteIndex(fromRoute)
    val toIndex = getRouteIndex(toRoute)
    return if (isTabToTab(fromRoute, toRoute)) {
        if (toIndex > fromIndex) {
            slideInHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it }
        } else {
            slideInHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it }
        }
    } else if (toIndex > fromIndex) {
        slideInHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it } +
            fadeIn(tween(TRANSITION_DURATION / 2, easing = TRANSITION_EASING))
    } else {
        slideInHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it / 3 } +
            fadeIn(tween(TRANSITION_DURATION / 2, easing = TRANSITION_EASING))
    }
}

internal fun navPopExitTransition(fromRoute: String?, toRoute: String?,): androidx.compose.animation.ExitTransition {
    val fromIndex = getRouteIndex(fromRoute)
    val toIndex = getRouteIndex(toRoute)
    return if (isTabToTab(fromRoute, toRoute)) {
        if (toIndex > fromIndex) {
            slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it }
        } else {
            slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it }
        }
    } else if (toIndex > fromIndex) {
        slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { -it } +
            fadeOut(tween(TRANSITION_DURATION / 2, easing = TRANSITION_EASING))
    } else {
        slideOutHorizontally(tween(TRANSITION_DURATION, easing = TRANSITION_EASING)) { it } +
            fadeOut(tween(TRANSITION_DURATION / 2, easing = TRANSITION_EASING))
    }
}

// ---------------------------------------------------------------------------
// Navigation argument / route helpers (keeps destination methods under Sonar S3776)
// ---------------------------------------------------------------------------

/**
 * Navigation parses the literal string "null" as a null argument, which crashes non-nullable
 * string arguments ("Wrong argument type ... string expected"), so it becomes the placeholder too.
 */
internal fun encodeNavArg(s: String?): String =
    android.net.Uri.encode(s?.takeUnless { it.isBlank() || it == NAV_NULL_LITERAL } ?: "_")

private const val NAV_NULL_LITERAL = "null"

internal fun decodeNavArg(s: String?): String = try {
    if (s.isNullOrBlank() || s.trim() == "_") {
        ""
    } else {
        val decoded = android.net.Uri.decode(s)
        if (decoded.isBlank() || decoded.trim() == "_") "" else decoded
    }
} catch (_: Exception) {
    s?.takeUnless { it.isBlank() || it.trim() == "_" } ?: ""
}

internal fun episodeFullPathRoute(
    episodeId: String,
    title: String?,
    description: String?,
    imageUrl: String?,
    audioUrl: String?,
    duration: Int,
    podcastId: String?,
    podcastTitle: String?,
    querySuffix: String = "",
): String = "episode/$episodeId/${encodeNavArg(title)}/" +
    "${encodeNavArg(description?.take(500))}/" +
    "${encodeNavArg(imageUrl)}/" +
    "${encodeNavArg(audioUrl)}/" +
    "$duration/${encodeNavArg(podcastId)}/" +
    "${encodeNavArg(podcastTitle)}" +
    querySuffix

internal fun podcastDetailRoute(podcastId: String, entryPoint: String, genre: String? = null, depth: Int? = null,): String {
    val params = buildList {
        add("entryPoint=$entryPoint")
        if (genre != null) add("genre=$genre")
        if (depth != null) add("depth=$depth")
    }
    return "podcast/$podcastId?" + params.joinToString("&")
}

internal fun exploreRoute(category: String?, entryPoint: String, tab: String?): String {
    val catQuery = if (category != null) "category=$category&" else ""
    val tabQuery = if (tab != null) "tab=$tab&" else ""
    return "explore?${catQuery}${tabQuery}entryPoint=$entryPoint"
}

internal fun entryPointBundle(entryPoint: String?, vibeId: String = "", carouselPosition: Int = -1,): android.os.Bundle? {
    if (entryPoint == null) return null
    return android.os.Bundle().apply {
        putString("entry_point", entryPoint)
        if (vibeId.isNotEmpty()) putString("curated_vibe_id", vibeId)
        if (carouselPosition >= 0) putInt("curated_carousel_position", carouselPosition)
    }
}

@androidx.compose.runtime.Composable
internal fun miniPlayerBottomPadding(isPlayerVisible: Boolean): androidx.compose.ui.unit.Dp = appBottomChromeContentPadding(isMiniPlayerVisible = isPlayerVisible)

/** [miniPlayerBottomPadding] for a page outside the tabs, which asks [playbackRepository] itself whether an episode is loaded. */
@androidx.compose.runtime.Composable
internal fun miniPlayerBottomPadding(playbackRepository: cx.aswin.boxlore.core.playback.PlaybackRepository): androidx.compose.ui.unit.Dp {
    val isPlayerVisible by remember(playbackRepository) {
        playbackRepository.playerState.map { it.currentEpisode != null }.distinctUntilChanged()
    }.collectAsState(initial = false)
    return miniPlayerBottomPadding(isPlayerVisible)
}

internal fun launchInAppReview(context: android.content.Context) {
    val activity = context as? androidx.activity.ComponentActivity ?: return
    val reviewManager = com.google.android.play.core.review.ReviewManagerFactory.create(activity)
    reviewManager.requestReviewFlow().addOnCompleteListener { task ->
        if (task.isSuccessful) {
            // Play can still skip showing the sheet (its quota), so this means boxlore launched the flow.
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackStoreReviewOpened(method = "in_app_review", source = "review_prompt")
            reviewManager.launchReviewFlow(activity, task.result)
        }
    }
}

internal fun navigateHomePodcast(
    navController: NavHostController,
    podcast: cx.aswin.boxlore.core.model.Podcast,
    entryPointStr: String,
    genreStr: String?,
    depthVal: Int?,
    navigate: (String) -> Unit = { navController.navigate(it) },
) {
    navigate(podcastDetailRoute(podcast.id, entryPointStr, genreStr, depthVal))
}

internal fun navigateHomeHeroArrow(
    navController: NavHostController,
    heroItem: cx.aswin.boxlore.feature.home.SmartHeroItem,
    carouselPos: Int,
    navigate: (String) -> Unit = { navController.navigate(it) },
) {
    if (heroItem.type == cx.aswin.boxlore.feature.home.HeroType.SPOTLIGHT) {
        navigate(podcastDetailRoute(android.net.Uri.encode(heroItem.podcast.id), "home_hero_spotlight"))
        return
    }
    val ep = heroItem.podcast.latestEpisode
    if (ep == null) {
        navigate("podcast/${android.net.Uri.encode(heroItem.podcast.id)}")
        return
    }
    val entryPointStr = "home_hero_${heroItem.type.name.lowercase()}"
    navigate(
        episodeFullPathRoute(
            episodeId = ep.id,
            title = ep.title,
            description = ep.description,
            imageUrl = ep.imageUrl,
            audioUrl = ep.audioUrl,
            duration = ep.duration,
            podcastId = heroItem.podcast.id,
            podcastTitle = heroItem.podcast.title,
            querySuffix = "?entryPoint=$entryPointStr&carouselPosition=$carouselPos",
        ),
    )
}

internal fun navigateHomeEpisode(
    navController: NavHostController,
    episode: Episode,
    podcast: cx.aswin.boxlore.core.model.Podcast,
    entryPointStr: String?,
    navigate: (String) -> Unit = { navController.navigate(it) },
) {
    val entryPointQuery = if (entryPointStr != null) "?entryPoint=$entryPointStr" else ""
    navigate(
        episodeFullPathRoute(
            episodeId = encodeNavArg(episode.id),
            title = episode.title,
            description = episode.description,
            imageUrl = episode.imageUrl,
            audioUrl = episode.audioUrl,
            duration = episode.duration,
            podcastId = podcast.id,
            podcastTitle = podcast.title,
            querySuffix = entryPointQuery,
        ),
    )
}

internal fun navigateHomeExplore(navController: NavHostController, category: String?, entryPoint: String, tab: String?,) {
    navController.navigate(exploreRoute(category, entryPoint, tab)) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

internal fun podcastIdFromInfoUiState(state: cx.aswin.boxlore.feature.info.PodcastInfoUiState, fallback: String,): String = (state as? cx.aswin.boxlore.feature.info.PodcastInfoUiState.Success)?.podcast?.id ?: fallback

/**
 * Stands in for a show's name in an episode route until the episode page loads the show. It is the
 * episode page's fixed marker, never translated: the page swaps it for the real name, or shows its
 * own translated stand-in.
 */
internal val NavGraphWiring.podcastTitleFallback: String
    get() = cx.aswin.boxlore.feature.info.logic.EpisodeShowTitle.PLACEHOLDER

internal fun podcastTitleFromInfoUiState(state: cx.aswin.boxlore.feature.info.PodcastInfoUiState, fallback: String,): String = (state as? cx.aswin.boxlore.feature.info.PodcastInfoUiState.Success)?.podcast?.title ?: fallback

internal fun navigatePodcastInfoEpisode(
    navController: NavHostController,
    episode: Episode,
    entryPointStr: String,
    index: Int?,
    podcastId: String,
    podcastTitle: String,
    navigate: (String) -> Unit = { navController.navigate(it) },
) {
    var route = episodeFullPathRoute(
        episodeId = episode.id,
        title = episode.title,
        description = episode.description,
        imageUrl = episode.imageUrl,
        audioUrl = episode.audioUrl,
        duration = episode.duration,
        podcastId = podcastId,
        podcastTitle = podcastTitle,
        querySuffix = "?entryPoint=$entryPointStr",
    )
    if (index != null) route += "&carouselPosition=$index"
    navigate(route)
}

internal fun navigateRelatedEpisode(
    navController: NavHostController,
    ep: Episode,
    fallbackPodcastId: String,
    fallbackPodcastTitle: String,
    navigate: (String) -> Unit = { navController.navigate(it) },
) {
    val targetPodcastId = ep.podcastId?.takeIf { it.isNotEmpty() } ?: fallbackPodcastId
    val targetPodcastTitle = ep.podcastTitle?.takeIf { it.isNotEmpty() } ?: fallbackPodcastTitle
    navigate(
        episodeFullPathRoute(
            episodeId = ep.id,
            title = ep.title,
            description = ep.description,
            imageUrl = ep.imageUrl,
            audioUrl = ep.audioUrl,
            duration = ep.duration,
            podcastId = targetPodcastId,
            podcastTitle = targetPodcastTitle,
            querySuffix = "?entryPoint=episode_related_episodes",
        ),
    )
}

internal fun briefingRegionFromPodcastId(podcastId: String): String? {
    if (!podcastId.startsWith("briefing_")) return null
    return podcastId.removePrefix("briefing_")
}

internal fun briefingRegionFromEpisodeId(episodeId: String): String? {
    if (!episodeId.startsWith("briefing_")) return null
    return episodeId.removePrefix("briefing_").substringBefore("_")
}

internal suspend fun resolveLocalOrFallbackPodcast(
    localCatalog: cx.aswin.boxlore.core.domain.ports.LocalCatalogPort,
    podcastId: String,
    podcastTitle: String,
    fallbackImageUrl: String,
): cx.aswin.boxlore.core.model.Podcast {
    val local = localCatalog.getLocalPodcast(podcastId)
    return local?.let {
        cx.aswin.boxlore.core.model.Podcast(
            id = it.id,
            title = it.title,
            artist = it.artist,
            imageUrl = it.imageUrl,
        )
    } ?: cx.aswin.boxlore.core.model.Podcast(
        id = podcastId,
        title = podcastTitle,
        artist = "",
        imageUrl = fallbackImageUrl,
    )
}

@Suppress("LongParameterList") // The link's arguments, the page's state and the players it starts.
internal suspend fun autoplayDeepLinkEpisodeIfNeeded(
    playbackRepository: cx.aswin.boxlore.core.playback.PlaybackRepository,
    queueManager: cx.aswin.boxlore.core.playback.QueueManager,
    localCatalog: cx.aswin.boxlore.core.domain.ports.LocalCatalogPort,
    episodeId: String,
    autoplay: String,
    t: Long?,
    start: Long?,
    success: cx.aswin.boxlore.feature.info.EpisodeInfoUiState.Success,
    entryPoint: String? = null,
) {
    val plan = deepLinkAutoplayPlan(
        episodeId = episodeId,
        autoplay = autoplay,
        t = t,
        start = start,
        success = success,
        currentEpisodeId = playbackRepository.playerState.value.currentEpisode?.id,
        entryPoint = entryPoint,
    ) ?: return
    if (plan.startEpisode) {
        val podcast = resolveLocalOrFallbackPodcast(
            localCatalog = localCatalog,
            podcastId = success.podcastId,
            podcastTitle = success.podcastTitle,
            fallbackImageUrl = success.episode.podcastImageUrl ?: "",
        )
        queueManager.playEpisode(success.episode, podcast, entryPointContext = entryPointBundle(plan.playEntryPoint))
    }
    plan.seekToMs?.let { playbackRepository.seekTo(it, play = plan.playAfterSeek) }
}

/**
 * What a deep link's `autoplay`, `t` and `start` do once its episode page has loaded: start the
 * page's episode unless the player already has it, then seek. [playEntryPoint] is the entry point
 * the play is logged with (`campaign` from a campaign page), or null for the player's own.
 */
internal data class DeepLinkAutoplayPlan(val startEpisode: Boolean, val seekToMs: Long?, val playAfterSeek: Boolean, val playEntryPoint: String? = null)

/**
 * The [DeepLinkAutoplayPlan] for the link to [episodeId], or null when [success] belongs to another
 * request. The page may show the episode under the phone's own ID when the link named another of its
 * IDs, so the player is compared with the page's episode, not the link's ID (P4 PR 13).
 */
internal fun deepLinkAutoplayPlan(
    episodeId: String,
    autoplay: String,
    t: Long?,
    start: Long?,
    success: cx.aswin.boxlore.feature.info.EpisodeInfoUiState.Success,
    currentEpisodeId: String?,
    entryPoint: String? = null,
): DeepLinkAutoplayPlan? {
    if (success.requestedEpisodeId != episodeId) return null
    val play = autoplay == "true"
    val seekToMs = when {
        t != null && t > 0L -> t * 1000L
        start != null && start > 0L -> start * 1000L
        else -> null
    }
    // Plays started from a campaign page say so; other links keep the entry point the player gives them.
    val playEntryPoint = entryPoint?.takeIf { it == cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks.ENTRY_POINT }
    return DeepLinkAutoplayPlan(startEpisode = play && currentEpisodeId != success.episode.id, seekToMs = seekToMs, playAfterSeek = play, playEntryPoint = playEntryPoint)
}
