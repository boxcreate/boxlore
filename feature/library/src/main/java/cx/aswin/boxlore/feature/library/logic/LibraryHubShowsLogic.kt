package cx.aswin.boxlore.feature.library.logic

import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.HomePinnedShows
import cx.aswin.boxlore.core.prefs.LibraryShowOrder

/** The listener's choice for Subscriptions' covers: a [LibraryShowOrder], after the shows pinned to Home. */
data class LibraryHubOrder(val showOrder: String = LibraryShowOrder.DEFAULT, val pinnedIds: List<String> = emptyList())

/** One of Subscriptions' covers. */
internal data class LibraryHubShow(val id: String, val title: String, val imageUrl: String, val pinned: Boolean)

/** Picks the shows whose covers lead the Library page. The sort on the Subscriptions page plays no part. */
internal object LibraryHubShowsLogic {
    /** Up to [limit] shows with artwork: pinned ones in their pin order, then the rest by [order]. */
    fun pick(podcasts: List<Podcast>, smartOrderIds: List<String>, order: LibraryHubOrder, limit: Int): List<LibraryHubShow> {
        val byId = podcasts.associateBy { it.id }
        val pins = HomePinnedShows.sanitize(order.pinnedIds).mapNotNull(byId::get)
        val rest = when (order.showOrder) {
            LibraryShowOrder.LATEST -> podcasts.sortedByDescending { it.latestEpisode?.publishedDate ?: 0L }
            else -> smartOrderIds.mapNotNull(byId::get) + podcasts
        }
        val pinnedIds = pins.mapTo(mutableSetOf()) { it.id }
        return (pins + rest).asSequence()
            .filter { it.imageUrl.isNotBlank() }
            .distinctBy { it.id }
            // Feeds of one network can share a cover; twice the same picture reads as a mistake.
            .distinctBy { it.imageUrl }
            .take(limit)
            .map { LibraryHubShow(it.id, it.title, it.imageUrl, it.id in pinnedIds) }
            .toList()
    }
}
