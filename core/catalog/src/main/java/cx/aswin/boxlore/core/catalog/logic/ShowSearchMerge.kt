package cx.aswin.boxlore.core.catalog.logic

import cx.aswin.boxlore.core.model.Podcast

/** Where a show search hit came from for grouped UI. */
enum class ShowSearchGroup {
    /** Meili catalog typeahead (episodeCount≥4 index). */
    CATALOG,

    /** Hybrid PodIndex / iTunes / Turso — coverage for shows missing from Meili. */
    ALSO_FOUND,
}

/** [failed] when both searches couldn't be read; one failed search still gives the other's results. */
data class GroupedShowSearchResult(val catalog: List<Podcast>, val alsoFound: List<Podcast>, val correctedQuery: String? = null, val failed: Boolean = false,) {
    val all: List<Podcast>
        get() = catalog + alsoFound
}

/**
 * Merge Meili typeahead + hybrid `/v2/search` into catalog / also-found groups.
 * Prefer catalog (Meili) when the same show appears in both (matched by id, itunes:, or feed URL).
 * Fill missing catalog genres from unambiguous hybrid matches without changing identity or order.
 */
fun mergeShowSearchResults(typeahead: List<Podcast>, hybrid: List<Podcast>,): GroupedShowSearchResult {
    val seenKeys = mutableSetOf<String>()
    val catalog = mutableListOf<Podcast>()
    val alsoFound = mutableListOf<Podcast>()

    fun tryAdd(target: MutableList<Podcast>, podcast: Podcast,) {
        val keys = podcastIdentityKeys(podcast)
        if (keys.any { it in seenKeys }) {
            // Still absorb alternate identity keys so chained collisions stay deduped.
            seenKeys.addAll(keys)
            return
        }
        seenKeys.addAll(keys)
        target.add(podcast)
    }

    for (p in typeahead) tryAdd(catalog, p.withSearchGenreFrom(hybrid))
    for (p in hybrid) tryAdd(alsoFound, p)
    return GroupedShowSearchResult(catalog = catalog, alsoFound = alsoFound)
}

/** [mergeShowSearchResults] of two searches where null is a search that failed; failed only when both did. */
fun groupShowSearch(typeahead: List<Podcast>?, hybrid: List<Podcast>?,): GroupedShowSearchResult =
    mergeShowSearchResults(typeahead.orEmpty(), hybrid.orEmpty()).copy(failed = typeahead == null && hybrid == null)

private fun Podcast.withSearchGenreFrom(hybrid: List<Podcast>): Podcast {
    if (genre.isUsefulSearchGenre()) return this
    val keys = podcastIdentityKeys(this).filterNot { it.startsWith("title:") }.toSet()
    if (keys.isEmpty()) return this
    val genres = hybrid
        .filter { candidate -> candidate.genre.isUsefulSearchGenre() && podcastIdentityKeys(candidate).any { it in keys } }
        .map { it.genre.trim() }
        .distinctBy { it.lowercase(java.util.Locale.ROOT) }
    return if (genres.size == 1) copy(genre = genres.single()) else this
}

private fun String.isUsefulSearchGenre(): Boolean = trim().let {
    it.isNotEmpty() && !it.equals("Podcast", ignoreCase = true) && !it.equals("Podcasts", ignoreCase = true)
}

/** Identity keys used to dedupe across Meili pid, itunes:, and feed URL. */
fun podcastIdentityKeys(podcast: Podcast): Set<String> {
    val keys = linkedSetOf<String>()
    val id = podcast.id.trim().lowercase()
    if (id.isNotEmpty() && id != "0") {
        keys.add("id:$id")
        if (id.startsWith("itunes:")) {
            val itunes = id.removePrefix("itunes:")
            if (itunes.isNotEmpty()) keys.add("itunes:$itunes")
        }
    }
    val feed = podcast.feedUrl?.trim()?.lowercase().orEmpty()
    if (feed.isNotEmpty()) keys.add("url:$feed")
    if (keys.isEmpty()) {
        keys.add(
            "title:${podcast.title.trim().lowercase()}|${podcast.artist.trim().lowercase()}",
        )
    }
    return keys
}

fun podcastDedupeKey(podcast: Podcast): String = podcastIdentityKeys(podcast).firstOrNull() ?: "unknown"
