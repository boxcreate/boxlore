package cx.aswin.boxlore.tv.data

import cx.aswin.boxlore.core.network.model.EpisodeItem
import cx.aswin.boxlore.core.network.model.SearchFeed
import cx.aswin.boxlore.core.network.model.TrendingFeed
import cx.aswin.boxlore.core.network.model.V2PodcastResponse
import cx.aswin.boxlore.tv.model.TvSearchResult
import cx.aswin.boxlore.tv.model.TvShow
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class TvChartsTest {
    /** A catalog whose charts are two shows per genre, counting what is asked for. */
    private class Charts : TvCatalog {
        val asked = mutableListOf<String?>()

        override suspend fun search(query: String): List<SearchFeed>? = null

        override suspend fun searchEpisodes(query: String, country: String): List<EpisodeItem>? = null

        override suspend fun show(showId: Long): V2PodcastResponse? = null

        override suspend fun episodes(showId: Long): List<EpisodeItem>? = null

        override suspend fun trending(country: String, genre: String?): List<TrendingFeed> {
            asked += genre
            val base = if (genre == null) 10L else 20L
            return listOf(TrendingFeed(id = base, title = "Top ${genre ?: "all"}"), TrendingFeed(id = base + 1, title = "Next ${genre ?: "all"}"))
        }
    }

    @Test
    fun `a genre's chart loads once, the top chart loads at start, and followed shows are marked`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            store.update { it.subscribe(TvShow("21", "Next comedy", "", null)) }
            val catalog = Charts()
            val library = LiveTvLibrary(store, catalog, feeds = null, scope = work, country = { "us" })

            work.advanceUntilIdle()
            assertEquals(listOf("10", "11"), library.trending.value.map { it.id })

            library.chart("comedy").first()
            work.advanceUntilIdle()
            val comedy = library.chart("comedy").first()
            assertEquals(listOf("20", "21"), comedy.map { it.id })
            assertEquals(listOf(false, true), comedy.map { it.subscribed })
            assertEquals(listOf(null, "comedy"), catalog.asked)
        }

    @Test
    fun `a show page loads while the same show's Daily Mix read is still waiting`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            store.update { it.subscribe(TvShow("5", "Show", "", null)) }
            val mixRead = CompletableDeferred<List<TvFeedEpisode>?>()
            val episode = TvFeedEpisode(id = 1, title = "One", audioUrl = "https://example.com/1.mp3", imageUrl = null, durationSeconds = 60, publishedAtSeconds = 1, catalogKey = "k1")
            val feeds =
                TvFeedReader { _, _, limit ->
                    // The start-up Daily Mix read asks for a few and hangs; the page asks for a page.
                    if (limit < 10) mixRead.await() else listOf(episode)
                }
            val catalog = object : TvCatalog by Charts() {
                override suspend fun show(showId: Long) = V2PodcastResponse()
            }
            val library = LiveTvLibrary(store, catalog, feeds, scope = work, country = { "us" }, compute = StandardTestDispatcher(testScheduler))
            work.runCurrent()

            val page = work.async { library.episodes("5").first { it is ShowEpisodes.Loaded } }
            work.advanceUntilIdle()
            assertEquals(listOf("1"), (page.getCompleted() as ShowEpisodes.Loaded).episodes.map { it.id })
            mixRead.complete(null)
        }

    @Test
    fun `search finds episodes as well as shows, and a found episode can be opened`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            val countries = mutableListOf<String>()
            val catalog = object : TvCatalog by Charts() {
                override suspend fun search(query: String) = listOf(SearchFeed(id = 7, title = "Space Show"))

                override suspend fun searchEpisodes(query: String, country: String): List<EpisodeItem> {
                    countries += country
                    return listOf(
                        EpisodeItem(id = 70, title = "Mars", feedId = 7, feedTitle = "Space Show", enclosureUrl = "https://example.com/mars.mp3"),
                        EpisodeItem(id = 71, title = "No audio", feedId = 7),
                        EpisodeItem(id = 70, title = "Mars again", feedId = 7, enclosureUrl = "https://example.com/mars.mp3"),
                    )
                }
            }
            val library = LiveTvLibrary(store, catalog, feeds = null, scope = work, country = { "in" })

            val found = library.search("space") as TvSearchResult.Found
            assertEquals(listOf("7"), found.shows.map { it.id })
            assertEquals(listOf("70"), found.episodes.map { it.id }, "an episode with no audio is left out, and one listed twice shows once")
            assertEquals(listOf("in"), countries, "episodes are ranked for the TV's country")
            assertEquals("Mars", library.episode("70").first()?.title, "a found episode can be opened and played")
        }

    @Test
    fun `a found episode takes its show's name from the same search, even when the shows come back last`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            val catalog = object : TvCatalog by Charts() {
                override suspend fun search(query: String): List<SearchFeed> {
                    delay(500)
                    return listOf(SearchFeed(id = 9, title = "Deep Space"))
                }

                override suspend fun searchEpisodes(query: String, country: String) =
                    listOf(EpisodeItem(id = 90, title = "Comets", feedId = 9, enclosureUrl = "https://example.com/comets.mp3"))
            }
            val library = LiveTvLibrary(store, catalog, feeds = null, scope = work, country = { "us" })

            val found = library.search("comets") as TvSearchResult.Found
            // Regression: episodes were named while the show search was still out, so this one had no show name.
            assertEquals(listOf("Deep Space"), found.episodes.map { it.showTitle })
        }

    @Test
    fun `search still shows episodes when the show search fails`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            val catalog = object : TvCatalog by Charts() {
                override suspend fun searchEpisodes(query: String, country: String) =
                    listOf(EpisodeItem(id = 80, title = "Black holes", feedId = 8, enclosureUrl = "https://example.com/bh.mp3"))
            }
            val library = LiveTvLibrary(store, catalog, feeds = null, scope = work, country = { "us" })

            val found = library.search("black holes") as TvSearchResult.Found
            assertEquals(emptyList<String>(), found.shows.map { it.id })
            assertEquals(listOf("80"), found.episodes.map { it.id })
        }

    @Test
    fun `nothing asks the API before the TV is signed in, and followed shows are read once it is`(@TempDir folder: File) =
        runTest {
            val work = TestScope(StandardTestDispatcher(testScheduler))
            val store = TvLibraryStore(File(folder, "library.json"), work, StandardTestDispatcher(testScheduler))
            store.update { it.subscribe(TvShow("5", "Show", "", null)) }
            val charts = Charts()
            val looked = mutableListOf<Long>()
            val api = object : TvCatalog by charts {
                override suspend fun show(showId: Long): V2PodcastResponse? {
                    looked += showId
                    return null
                }
            }
            val signedIn = MutableStateFlow(false)
            val library = LiveTvLibrary(store, SignedInTvCatalog(api) { signedIn.value }, feeds = null, scope = work, country = { "us" }, signedIn = signedIn)

            work.advanceUntilIdle()
            library.chart("comedy").first()
            assertEquals(TvSearchResult.NoConnection("news"), library.search("news"))
            work.advanceUntilIdle()
            assertEquals(emptyList<String?>(), charts.asked, "no chart, search or Daily Mix read before sign-in")
            assertEquals(emptyList<Long>(), looked)

            signedIn.value = true
            work.advanceUntilIdle()
            assertEquals(listOf(5L), looked, "signing in reads the followed shows for Daily Mix")
            // Regression: the top chart asked for at start, signed out, stayed empty on Home and Search after signing in.
            assertEquals(listOf<String?>(null), charts.asked, "and loads the top chart, once")
            assertEquals(listOf("10", "11"), library.trending.value.map { it.id })
        }
}
