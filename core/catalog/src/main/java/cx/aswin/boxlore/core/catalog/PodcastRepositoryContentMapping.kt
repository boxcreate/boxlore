package cx.aswin.boxlore.core.catalog

import cx.aswin.boxlore.core.catalog.BuildConfig
import cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.ranking.RankingSurface

fun mapRegionForBriefing(region: String): String = cx.aswin.boxlore.core.model.ContentRegions.briefingMarket(region)

/** Normalize + expand prefs languages for discovery query params / recs bodies. */
internal fun resolveContentLanguagesForQuery(languages: List<String>?, country: String,): List<String> {
    // The listener's English choice holds: a list without English stays without it (D9).
    val normalized =
        cx.aswin.boxlore.core.model.ContentLanguageSelection.normalizeKeepingEnglishChoice(
            languages.orEmpty(),
            country,
        )
    return cx.aswin.boxlore.core.model.ContentRegions.expandLanguagesForQuery(normalized)
}

/** [failed] when `/search` couldn't be read, so callers never show the failure as no matches. */
data class SearchResult(val podcasts: List<cx.aswin.boxlore.core.model.Podcast>, val correctedQuery: String? = null, val failed: Boolean = false,)

/** Meili catalog + hybrid “Also found” groups for progressive show search. */
typealias GroupedShowSearch = cx.aswin.boxlore.core.catalog.logic.GroupedShowSearchResult

internal val semanticMarkupPattern = Regex("<[^>]+>")
internal val semanticUrlPattern = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
internal val semanticWhitespacePattern = Regex("\\s+")

internal fun String?.toSemanticFallback(): String? = this
    ?.replace(semanticMarkupPattern, " ")
    ?.replace(semanticUrlPattern, " ")
    ?.replace(semanticWhitespacePattern, " ")
    ?.trim()
    ?.take(800)
    ?.takeIf(String::isNotEmpty)

internal fun List<String>.toBoundedPositiveIds(maximum: Int = 250,): List<Long> = asSequence()
    .mapNotNull(String::toLongOrNull)
    .filter { it > 0L }
    .distinct()
    .take(maximum)
    .toList()

internal fun List<String>.toBoundedLanguageCodes(): List<String> = cx.aswin.boxlore.core.model.ContentLanguageSelection.normalizeKeepingEnglishChoice(this, "us")

internal fun cx.aswin.boxlore.core.network.model.ContentCatalogResponse.toContentCatalogSnapshot(
    fetchedAt: Long,
): cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot {
    val validDurationMillis = validForSeconds
        .coerceIn(60L, 7L * 24L * 60L * 60L)
        .times(1_000L)
    val mappedIntents = intents.mapNotNull { intent ->
        val surfaces = intent.surfaces.mapNotNull(String::toRankingSurface).toSet()
        val dayparts = intent.dayparts.mapNotNull(String::toContentDaypart).toSet()
        // A layout this build doesn't know falls back to the intent's fallbackLayout, else drops only this intent.
        val layout = listOfNotNull(intent.layout, intent.fallbackLayout)
            .firstNotNullOfOrNull { name -> name.toContentLayout() }
            ?: return@mapNotNull null
        // An intent naming only windows the app doesn't know stays: the catalog's windows place it.
        if (surfaces.isEmpty() || intent.dayparts.isEmpty()) return@mapNotNull null
        runCatching {
            cx.aswin.boxlore.core.catalog.content.ContentIntent(
                id = intent.id,
                objective = cx.aswin.boxlore.core.ranking.RankingObjective.DISCOVERY,
                eligibleSurfaces = surfaces,
                eligibleDayparts = dayparts,
                title = intent.titleFallback,
                subtitle = intent.subtitleFallback,
                titleKey = intent.titleKey,
                subtitleKey = intent.subtitleKey,
                icon = intent.icon,
                daypartIds = intent.dayparts,
                providerQueryRef = intent.providerQueryRef,
                layout = layout,
                fallbackLayout = intent.fallbackLayout?.toContentLayout(),
                refreshPolicy = intent.refreshPolicy.toContentRefreshPolicy()
                    ?: cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy.SESSION,
                minimumItems = intent.minCandidates,
                maximumItems = intent.maxCandidates,
                freshnessDays = intent.freshnessDays,
                durationRange = intent.durationMinutes?.let {
                    cx.aswin.boxlore.core.catalog.content.ContentDurationRange(
                        minimumMinutes = it.min,
                        maximumMinutes = it.max,
                    )
                },
                diversity = cx.aswin.boxlore.core.catalog.content.ContentDiversityConstraints(
                    maximumItemsPerShow = intent.diversity.maxPerShow,
                    minimumDistinctShows = intent.diversity.minDistinctShows,
                ),
                quality = cx.aswin.boxlore.core.catalog.content.ContentQualityConstraints(
                    minimumSemanticScore = intent.quality.minSemanticScore,
                    unseenShowReserve = intent.quality.unseenShowReserve,
                ),
                protected = layout == cx.aswin.boxlore.core.catalog.content.ContentLayout.PROTECTED_CARD,
            )
        }.getOrNull()
    }.distinctBy(cx.aswin.boxlore.core.catalog.content.ContentIntent::id)
    return cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot(
        schemaVersion = schemaVersion,
        catalogVersion = catalogVersion.toString(),
        validUntil = fetchedAt + validDurationMillis,
        intents = mappedIntents,
        dayparts = dayparts.mapNotNull { window ->
            runCatching {
                cx.aswin.boxlore.core.catalog.content.ContentDaypartWindow(window.id, window.startMinute, window.endMinute)
            }.getOrNull()
        },
    )
}

internal fun String.toRankingSurface(): cx.aswin.boxlore.core.ranking.RankingSurface? = when (lowercase()) {
    "home" -> cx.aswin.boxlore.core.ranking.RankingSurface.HOME
    "explore" -> cx.aswin.boxlore.core.ranking.RankingSurface.EXPLORE
    "auto" -> cx.aswin.boxlore.core.ranking.RankingSurface.ANDROID_AUTO
    else -> null
}

internal fun String.toContentDaypart(): cx.aswin.boxlore.core.catalog.content.ContentDaypart? = when (lowercase()) {
    "early_morning", "morning", "commute" ->
        cx.aswin.boxlore.core.catalog.content.ContentDaypart.MORNING
    "afternoon" -> cx.aswin.boxlore.core.catalog.content.ContentDaypart.AFTERNOON
    "evening" -> cx.aswin.boxlore.core.catalog.content.ContentDaypart.EVENING
    "late_night" -> cx.aswin.boxlore.core.catalog.content.ContentDaypart.LATE_NIGHT
    else -> null
}

internal fun String.toContentLayout(): cx.aswin.boxlore.core.catalog.content.ContentLayout? = when (lowercase()) {
    "hero_carousel" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.HERO_CAROUSEL
    "episode_rail" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.EPISODE_RAIL
    "podcast_rail" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.PODCAST_RAIL
    "mixed_masonry" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.MIXED_MASONRY
    "compact_list" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.COMPACT_LIST
    "protected_card" -> cx.aswin.boxlore.core.catalog.content.ContentLayout.PROTECTED_CARD
    else -> null
}

internal fun String?.toContentRefreshPolicy(): cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy? = when (this?.lowercase()) {
    "session" -> cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy.SESSION
    "manual" -> cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy.MANUAL
    "daypart" -> cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy.DAYPART
    "daily" -> cx.aswin.boxlore.core.catalog.content.ContentRefreshPolicy.DAILY
    else -> null
}

data class HomeBootstrapData(
    val briefing: cx.aswin.boxlore.core.model.Briefing?,
    val briefingChapters: List<cx.aswin.boxlore.core.model.Chapter>,
    val trending: List<Podcast>,
    val curatedVibes: Map<String, List<Podcast>>,
    val recommendations: List<Episode>,
    val isRecommendationsFallback: Boolean = true,
    /**
     * True when the request failed and there was no last good answer, so the lists are empty for
     * that reason, not because there is nothing: Home keeps the trending it shows. Set on the `/v2`
     * path only (P4 PR 12, own-IDs plan section 9).
     */
    val failed: Boolean = false,
)

/**
 * Personal picks from the bootstrap request; [isFallback] marks popular-in-region picks. [failed]
 * is true when the request failed and there were no last good picks: Home and Explore keep the
 * picks they show and don't save the empty list. [fromLastGood] is true when the request brought no
 * picks and these are the last good ones kept for the country (`/v2` only, P4 PR 12, own-IDs plan
 * section 9): they can be shown, but they are not a fresh answer. [needsCheck] goes with [failed]
 * when the request was refused until this phone passes the quick check.
 */
data class HomeRecommendations(
    val items: List<Episode> = emptyList(),
    val isFallback: Boolean = true,
    val failed: Boolean = false,
    val fromLastGood: Boolean = false,
    val needsCheck: Boolean = false,
)

/**
 * One collection's shows, or null [podcasts] when they couldn't be read (with no last good copy);
 * [needsCheck] when the read was refused until this phone passes the quick check.
 */
data class CuratedPodcastsRead(val podcasts: List<Podcast>?, val needsCheck: Boolean = false)

data class BecauseYouLikeData(val podcasts: List<Podcast> = emptyList(), val episodes: List<Episode> = emptyList())
