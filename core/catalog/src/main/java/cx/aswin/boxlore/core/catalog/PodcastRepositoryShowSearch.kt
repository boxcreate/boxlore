package cx.aswin.boxlore.core.catalog

import cx.aswin.boxlore.core.model.Podcast
import kotlinx.coroutines.CancellationException
import retrofit2.Response

/*
 * Show search and chart pages that tell a failed read from an empty answer: null means the request
 * failed (an HTTP error such as 429 or 5xx, no body, or a network error; a failed `/v2` chart page
 * returns its last good copy first), so a caller never shows the failure as "no shows found" or as
 * the end of the chart. Cancellation propagates.
 */

private inline fun <T, R> bodyOrNull(call: () -> Response<T>, map: (T) -> R,): R? = try {
    val response = call()
    val body = response.body()
    if (response.isSuccessful && body != null) map(body) else null
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}

/**
 * Show search on `/v2/search` (catalog, Apple and Podcast Index results, the same shows as v1
 * `/search`), or null when it failed. `apple=1` keeps Apple-only shows (no show ID), which
 * [PodcastRepository.mapSearchFeedToPodcast] opens as `itunes:<id>`.
 */
internal fun PodcastRepository.hybridShowSearchOrNull(query: String): List<Podcast>? =
    bodyOrNull({ apiV2.search(showSearchQuery(query), SHOW_SEARCH_LIMIT, apple = 1).execute() }) { body -> body.feeds.mapNotNull(::mapSearchFeedToPodcast) }

/** Shows per search, as many as `/v2/search` gives (and v1 `/search` gave). */
internal const val SHOW_SEARCH_LIMIT = 50

/** The longest query `/v2/search` takes; a longer one (a pasted text, a long OPML title) is cut, not refused. */
internal const val SHOW_SEARCH_MAX_QUERY = 200

/** [query] trimmed and cut to [SHOW_SEARCH_MAX_QUERY] characters. */
internal fun showSearchQuery(query: String): String = query.trim().take(SHOW_SEARCH_MAX_QUERY)

/** Meili typeahead, or null when it failed. */
internal fun PodcastRepository.typeaheadShowSearchOrNull(query: String, limit: Int = 20,): List<Podcast>? =
    bodyOrNull({ api.searchTypeahead(publicKey, query, limit).execute() }) { body -> body.feeds.mapNotNull(::mapSearchFeedToPodcast) }

/** One chart page on `/v2`, or null when it failed; a failed page returns its last good copy when one exists. */
internal suspend fun PodcastRepository.trendingPodcastsOrNull(country: String, limit: Int, category: String?, offset: Int,): List<Podcast>? =
    v2TrendingPodcasts(country, limit, category, offset)
