package cx.aswin.boxlore.feature.home.logic

import cx.aswin.boxlore.core.catalog.content.ContentCatalogSnapshot
import cx.aswin.boxlore.core.catalog.content.ContentDaypart
import cx.aswin.boxlore.core.catalog.content.ContentIntent
import cx.aswin.boxlore.core.catalog.content.ContentLayout
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.ranking.RankingSurface
import cx.aswin.boxlore.feature.home.HomeEditorialIcon
import cx.aswin.boxlore.feature.home.HomeEditorialRow
import cx.aswin.boxlore.feature.home.HomeEditorialRowLayout

/** One row from boxlore's content catalog: what it shows and the catalog's rules for its shows. */
internal data class HomeServerRowDefinition(
    val definition: HomeEditorialRowDefinition,
    val minimumItems: Int,
    val maximumItems: Int,
    val freshnessDays: Int?,
    val minimumDistinctShows: Int,
)

/**
 * What Home's time-of-day rows load for one request: the catalog's rows ([serverRows], in the
 * catalog's order) or, when null, the rows bundled with the app for [daypart].
 */
internal data class HomeEditorialRowsPlan(
    val daypart: ContentDaypart,
    val serverRows: List<HomeServerRowDefinition>? = null,
) {
    val definitions: List<HomeEditorialRowDefinition>
        get() = serverRows?.map(HomeServerRowDefinition::definition) ?: editorialRowDefinitionsFor(daypart)

    /** The collections to read, each once, in row order. */
    val queryIds: List<String>
        get() = definitions.map(HomeEditorialRowDefinition::queryId).distinct()

    /** The server rows as skeletons while they load; null for the bundled rows. */
    val skeletons: List<HomeEditorialRow>?
        get() = serverRows?.map { row ->
            with(row.definition) {
                HomeEditorialRow(
                    providerId = providerId,
                    title = title,
                    subtitle = subtitle,
                    icon = icon,
                    podcasts = emptyList(),
                    layout = layout,
                    listRows = HomeServerRows.listCap(row),
                )
            }
        }

    /** The bundled rows for the same time of day. */
    fun bundled(): HomeEditorialRowsPlan = HomeEditorialRowsPlan(daypart)

    /**
     * The rows built from [podcastsByQuery]. Null when the server's rows came out fewer than
     * [HomeServerRows.MINIMUM_ROWS], so Home shows [bundled] instead.
     */
    fun rows(podcastsByQuery: Map<String, List<Podcast>>, nowMs: Long,): List<HomeEditorialRow>? = if (serverRows == null) {
        buildHomeEditorialRows(daypart = daypart, podcastsByProvider = podcastsByQuery)
    } else {
        HomeServerRows
            .buildRows(serverRows, podcastsByQuery, nowMs)
            .takeIf { it.size >= HomeServerRows.MINIMUM_ROWS }
    }
}

/**
 * Home's time-of-day rows from boxlore's content catalog (`home_server_rows`). A row whose layout
 * Home can't draw uses its fallback layout; one Home can draw in neither, or can't fill, is left out
 * on its own. Fewer than [MINIMUM_ROWS] rows, or no usable catalog, means the bundled rows.
 */
internal object HomeServerRows {
    const val MINIMUM_ROWS = 2

    /** A compact list stays short: at most this many episodes. */
    const val COMPACT_LIST_ROWS = 4

    private const val SECONDS_PER_DAY = 24L * 60L * 60L

    /** Catalog icon keys mapped to Home's icons; any other key keeps the bundled row's icon. */
    private val serverIcons: Map<String, HomeEditorialIcon> =
        mapOf(
            "news" to HomeEditorialIcon.HEADLINES,
            "bolt" to HomeEditorialIcon.UPLIFTING,
            "commute" to HomeEditorialIcon.COMMUTE,
            "devices" to HomeEditorialIcon.TECHNOLOGY,
            "neurology" to HomeEditorialIcon.LEARNING,
            "science" to HomeEditorialIcon.SCIENCE,
            "sentiment_very_satisfied" to HomeEditorialIcon.COMEDY,
            "sports" to HomeEditorialIcon.SPORTS,
            "history_edu" to HomeEditorialIcon.HISTORY,
            "record_voice_over" to HomeEditorialIcon.CONVERSATION,
            "movie" to HomeEditorialIcon.SCREEN,
            // The bundled rows draw MYSTERY as a moon and TRUE_CRIME as a magnifier.
            "moon" to HomeEditorialIcon.MYSTERY,
            "mystery" to HomeEditorialIcon.TRUE_CRIME,
            "explore" to HomeEditorialIcon.EXPLORE,
        )

    /**
     * The catalog's Home intents at [minuteOfDay], in catalog order, using the catalog's own daypart
     * windows and the app's [daypart] when none holds the minute. Null without a usable catalog
     * (missing, expired or of an unsupported schema).
     */
    fun intentsFor(catalog: ContentCatalogSnapshot?, nowMs: Long, minuteOfDay: Int, daypart: ContentDaypart,): List<ContentIntent>? = catalog
        ?.takeIf { it.isSupported(nowMs) }
        ?.intentsAt(RankingSurface.HOME, minuteOfDay, daypart)

    /**
     * The plan for [serverIntents] (null without a usable catalog): the rows Home can draw, or the
     * bundled rows for [daypart] when fewer than [MINIMUM_ROWS] remain. [stringForKey] answers the
     * app's own wording for a catalog string key, if it has one.
     */
    fun plan(serverIntents: List<ContentIntent>?, daypart: ContentDaypart, stringForKey: (String) -> String?,): HomeEditorialRowsPlan {
        val rows = serverIntents?.mapNotNull { intent -> rowFor(intent, stringForKey) }
        return HomeEditorialRowsPlan(daypart = daypart, serverRows = rows?.takeIf { it.size >= MINIMUM_ROWS })
    }

    /** The most episodes a compact list for [row] shows, which its skeleton holds while it loads. */
    fun listCap(row: HomeServerRowDefinition): Int = minOf(row.maximumItems, COMPACT_LIST_ROWS)

    /** Home's row component for a catalog layout; null for a layout Home can't draw. */
    fun layoutFor(layout: ContentLayout): HomeEditorialRowLayout? = when (layout) {
        ContentLayout.EPISODE_RAIL -> HomeEditorialRowLayout.EPISODE_RAIL
        ContentLayout.PODCAST_RAIL -> HomeEditorialRowLayout.PODCAST_RAIL
        ContentLayout.COMPACT_LIST -> HomeEditorialRowLayout.COMPACT_LIST
        ContentLayout.HERO_CAROUSEL, ContentLayout.MIXED_MASONRY, ContentLayout.PROTECTED_CARD -> null
    }

    /** The catalog's [iconKey] as a Home icon, else the icon the bundled row for [queryId] uses. */
    fun iconFor(iconKey: String?, queryId: String,): HomeEditorialIcon = serverIcons[iconKey?.lowercase()] ?: homeEditorialIconForMood(queryId)

    /**
     * Rows in plan order. Each keeps playable, fresh shows not already in an earlier row, up to its
     * maximum, and is left out when fewer than its minimum (items or distinct shows) remain.
     */
    fun buildRows(rows: List<HomeServerRowDefinition>, podcastsByQuery: Map<String, List<Podcast>>, nowMs: Long,): List<HomeEditorialRow> {
        val shown = ShownShows()
        return rows.mapNotNull { row ->
            val definition = row.definition
            val cap = if (definition.layout == HomeEditorialRowLayout.COMPACT_LIST) listCap(row) else row.maximumItems
            if (cap <= 0) return@mapNotNull null
            val picked = pickShows(podcastsByQuery[definition.queryId].orEmpty(), row.freshnessDays, cap, shown, nowMs)
            val needed = maxOf(row.minimumItems, row.minimumDistinctShows, 1)
            if (picked.podcasts.size < needed) return@mapNotNull null
            picked.podcasts.forEach(shown::add)
            HomeEditorialRow(
                providerId = definition.providerId,
                title = definition.title,
                subtitle = definition.subtitle,
                icon = definition.icon,
                podcasts = picked.podcasts.toList(),
                layout = definition.layout,
            )
        }
    }

    /** Up to [cap] playable, fresh shows from [candidates] that no earlier row ([shown]) already holds. */
    private fun pickShows(candidates: List<Podcast>, freshnessDays: Int?, cap: Int, shown: ShownShows, nowMs: Long,): ShownShows {
        val picked = ShownShows()
        for (podcast in candidates) {
            if (picked.podcasts.size >= cap) break
            val eligible = podcast.isPlayable() && podcast.isFresh(freshnessDays, nowMs)
            if (eligible && !shown.has(podcast) && !picked.has(podcast)) picked.add(podcast)
        }
        return picked
    }

    private fun rowFor(intent: ContentIntent, stringForKey: (String) -> String?,): HomeServerRowDefinition? {
        val layout = listOfNotNull(intent.layout, intent.fallbackLayout).firstNotNullOfOrNull(::layoutFor) ?: return null
        val queryId = intent.providerQueryRef?.takeIf(String::isNotBlank) ?: return null
        val title = intent.titleKey?.let(stringForKey)?.takeIf(String::isNotBlank) ?: intent.title
        val subtitle = intent.subtitleKey?.let(stringForKey)?.takeIf(String::isNotBlank) ?: intent.subtitle.orEmpty()
        return HomeServerRowDefinition(
            definition =
            HomeEditorialRowDefinition(
                providerId = intent.id,
                title = title,
                subtitle = subtitle,
                icon = iconFor(intent.icon, queryId),
                queryId = queryId,
                layout = layout,
            ),
            minimumItems = intent.minimumItems,
            maximumItems = intent.maximumItems,
            freshnessDays = intent.freshnessDays,
            minimumDistinctShows = intent.diversity.minimumDistinctShows,
        )
    }

    private fun Podcast.isPlayable(): Boolean {
        val episode = latestEpisode ?: return false
        return id.isNotBlank() && episode.id.isNotBlank() && episode.audioUrl.isNotBlank()
    }

    /** Within [freshnessDays] of [nowMs]; an episode without a date can't show it is. */
    private fun Podcast.isFresh(freshnessDays: Int?, nowMs: Long,): Boolean {
        if (freshnessDays == null) return true
        val publishedAt = latestEpisode?.publishedDate ?: return false
        return publishedAt > 0L && publishedAt >= nowMs / 1_000L - freshnessDays * SECONDS_PER_DAY
    }
}

/** Shows already placed, by show and by episode, so no show or episode appears twice on Home. */
private class ShownShows {
    val podcasts = mutableListOf<Podcast>()
    private val podcastIds = mutableSetOf<String>()
    private val episodeIds = mutableSetOf<String>()

    fun has(podcast: Podcast): Boolean = podcast.id in podcastIds || podcast.latestEpisode?.id in episodeIds

    fun add(podcast: Podcast) {
        podcasts += podcast
        podcastIds += podcast.id
        podcast.latestEpisode?.id?.let(episodeIds::add)
    }
}
