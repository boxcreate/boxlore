package cx.aswin.boxlore.feature.library.logic

import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.prefs.LibraryShowOrder
import cx.aswin.boxlore.core.testing.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LibraryHubShowsLogicTest {
    private fun show(id: String, published: Long = 0L, image: String = "$id.png"): Podcast =
        TestFixtures.podcast(id = id, title = id).copy(imageUrl = image, latestEpisode = TestFixtures.episode(id = "$id-ep").copy(publishedDate = published))

    private val shows = listOf(show("a", published = 10), show("b", published = 30), show("c", published = 20))
    private val smart = listOf("c", "a", "b")

    private fun pick(order: LibraryHubOrder, podcasts: List<Podcast> = shows, limit: Int = 9) =
        LibraryHubShowsLogic.pick(podcasts, smart, order, limit).map { it.id + if (it.pinned) "*" else "" }

    @Test
    fun `smart follows listening and latest follows the newest episodes`() {
        assertEquals(listOf("c", "a", "b"), pick(LibraryHubOrder()))
        assertEquals(listOf("b", "c", "a"), pick(LibraryHubOrder(LibraryShowOrder.LATEST)))
    }

    @Test
    fun `pinned shows come first in pin order, whichever order follows them`() {
        assertEquals(listOf("b*", "a*", "c"), pick(LibraryHubOrder(pinnedIds = listOf("b", "a"))))
        assertEquals(listOf("a*", "b", "c"), pick(LibraryHubOrder(LibraryShowOrder.LATEST, pinnedIds = listOf("a"))))
        // A pin on a show that is no longer followed is skipped.
        assertEquals(listOf("a*", "c", "b"), pick(LibraryHubOrder(pinnedIds = listOf("gone", "a"))))
    }

    @Test
    fun `only shows with artwork count, each picture once, up to the limit`() {
        val more = shows + show("d", image = "") + show("e", image = "a.png")
        assertEquals(listOf("c", "a", "b"), pick(LibraryHubOrder(), more))
        assertEquals(listOf("c", "a"), pick(LibraryHubOrder(), more, limit = 2))
        // A show the smart order hasn't scored yet still appears, after the scored ones.
        assertEquals(listOf("c", "a", "b", "new"), pick(LibraryHubOrder(), shows + show("new")))
    }
}
