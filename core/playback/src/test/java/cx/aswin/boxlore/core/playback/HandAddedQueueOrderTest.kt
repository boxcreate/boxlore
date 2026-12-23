package cx.aswin.boxlore.core.playback

import android.content.Context
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.PodcastRepository
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.network.model.HistoryItem
import cx.aswin.boxlore.core.playback.service.SmartQueueRefillCoordinator
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.core.ranking.RankingFeedbackRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyList
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A serial show whose stories run over several episodes, played through the real autoplay refill and
 * the real queue: what order a listener hears it in, alone and after adding episodes by hand.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HandAddedQueueOrderTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val originalMainDispatcher = PlaybackThreadPolicy.mainDispatcher
    private val show = Podcast("show", "Stories", "Host", "https://example.com/art.jpg", type = "serial")

    /** The show's episodes in the order they came out, one a week. */
    private val feed = listOf(
        "Band 1", "Band 2", "Band 3", "Dancing 1", "Dancing 2", "League 1", "League 2",
        "Lip 1", "Lip 2", "Thumb 1", "Thumb 2", "Plans 1", "Plans 2", "Plans 3", "Blaze 1", "Blaze 2",
        "Ritual 1", "Ritual 2", "Bohemia 1", "Bonus", "Bohemia 2", "Greek 1", "Greek 2",
        "Milverton 1", "Milverton 2", "Treaty 1", "Treaty 2", "Treaty 3", "Grange 1", "Grange 2", "Stain 1", "Stain 2",
    ).mapIndexed { index, title ->
        Episode("${index + 1}", title, "", "https://example.com/${index + 1}.mp3", podcastId = "show", publishedDate = 1_000L + index)
    }
    private val finished = setOf("Band 1", "Band 2", "Band 3", "Dancing 1", "Dancing 2", "League 1", "League 2")

    private lateinit var database: BoxLoreDatabase
    private lateinit var queueRepository: QueueRepository
    private lateinit var queue: PlaybackQueueCoordinator
    private lateinit var refill: SmartQueueRefillCoordinator
    private val state = MutableStateFlow(PlayerState())
    private val items = mutableListOf<MediaItem>()
    private var index = 0
    private val player: MediaController = mock(MediaController::class.java)

    @Before
    fun setUp() {
        PlaybackThreadPolicy.mainDispatcher = dispatcher
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, BoxLoreDatabase::class.java).allowMainThreadQueries().build()
        val catalog = mock(PodcastRepository::class.java)
        queueRepository = QueueRepository(database, catalog)
        stubPlayer()
        queue = PlaybackQueueCoordinator(
            scope = TestScope(dispatcher),
            playerStateFlow = state,
            mediaHandle = PlaybackMediaControllerHandle().also { it.controller = player },
            queueRepository = queueRepository,
            rankingFeedbackRepository = RankingFeedbackRepository.create(null),
            queueSkipMemory = QueueSkipMemory.fromContext(context),
            prefs = context.getSharedPreferences("test_queue_prefs", Context.MODE_PRIVATE),
            playerDismissedKey = "player_dismissed",
            queueMaxSize = PlaybackRepository.QUEUE_LIMIT,
            checkSavedProgress = { _, _, _, _ -> Pair(0L, false) },
            onPlaybackStarted = {},
            storePendingEntryPoint = {},
            ensureCurrentHistoryRow = {},
            stopProgressTicker = {},
            onQueueStarted = {},
        )
        val prefs = mock(UserPreferencesRepository::class.java)
        `when`(prefs.regionStream).thenReturn(MutableStateFlow("us"))
        refill = SmartQueueRefillCoordinator(
            database,
            catalog,
            queueRepository,
            DefaultSmartQueueEngine(ShowSources()),
            prefs,
            dispatcher,
            dispatcher,
            { "show" },
            PlaybackRepository.QUEUE_LIMIT,
            SmartQueueRefillPolicy::stripQueuePrefixes,
        )
        runTest(dispatcher) { `when`(catalog.getPodcastDetails("show")).thenReturn(show) }
    }

    @After
    fun tearDown() {
        PlaybackThreadPolicy.mainDispatcher = originalMainDispatcher
        database.close()
    }

    @Test
    fun `autoplay alone plays a serial show in the order it came out`() = runTest(dispatcher) {
        startPlaying("Milverton 1")

        assertEquals(
            listOf("Milverton 1", "Milverton 2", "Treaty 1", "Treaty 2", "Treaty 3", "Grange 1", "Grange 2"),
            hear(7),
        )
    }

    /**
     * Regression (4 December 2026): playing a finished "Band 1" again, autoplay queued 20 unfinished
     * episodes that end at "Treaty 2". "Band 2" and "Band 3", added by hand, went behind all of them
     * and so between "Treaty 2" and "Treaty 3".
     */
    @Test
    fun `episodes added by hand play before autoplay's and never split its stories`() = runTest(dispatcher) {
        startPlaying("Band 1")
        queue.addToQueue(episode("Band 2"), show)
        queue.addToQueue(episode("Band 3"), show)
        feed.map { it.title }.let { titles -> titles.subList(titles.indexOf("Lip 1"), titles.indexOf("Milverton 1")) }
            .forEach { queue.removeFromQueue(episode(it).id) }

        assertEquals(
            listOf("Band 1", "Band 2", "Band 3", "Milverton 1", "Milverton 2", "Treaty 1", "Treaty 2", "Treaty 3", "Grange 1", "Grange 2"),
            hear(10),
        )
    }

    private fun episode(title: String) = feed.first { it.title == title }

    /** A play from the show's page: the queue is that episode, then autoplay fills it. */
    private suspend fun startPlaying(title: String) {
        val first = episode(title).copy(contextSourceId = "podcast_detail")
        queueRepository.replaceQueue(listOf(first))
        items += queue.buildMediaItems(listOf(first), show, null)
        state.value = PlayerState(currentEpisode = first, currentPodcast = show, queue = listOf(first))
        refillWhenLow()
    }

    /** Lets [count] episodes play one after another, refilling after each as the service does. */
    private suspend fun hear(count: Int): List<String> = buildList {
        repeat(count) { step ->
            if (step > 0) {
                index++
                followPlayer()
                refillWhenLow()
            }
            add(feed.first { it.id == items[index].mediaId }.title)
        }
    }

    private suspend fun refillWhenLow() {
        val low = SmartQueueRefillPolicy.shouldRefill(
            remainingUpcoming = items.size - index - 1,
            isRefilling = false,
            mediaItemCount = items.size,
            isLearnEpisode = false,
            sleepingAtEndOfEpisode = false,
        )
        if (low) refill.refillQueue(player)
        followPlayer()
    }

    private suspend fun followPlayer() {
        val upcoming = items.drop(index).map { it.mediaId }
        state.value = state.value.copy(currentEpisode = feed.first { it.id == upcoming.first() })
        queue.reconcileQueueSnapshot(upcoming)
    }

    private fun stubPlayer() {
        `when`(player.currentMediaItem).thenAnswer { items.getOrNull(index) }
        `when`(player.currentMediaItemIndex).thenAnswer { index }
        `when`(player.mediaItemCount).thenAnswer { items.size }
        `when`(player.deviceInfo).thenReturn(DeviceInfo.UNKNOWN)
        `when`(player.getMediaItemAt(anyInt())).thenAnswer { items[it.getArgument(0)] }
        val placeholder = MediaItem.EMPTY
        doAnswer { items.add(it.getArgument(0)) }.`when`(player).addMediaItem(anyItem(placeholder))
        doAnswer { items.add(it.getArgument(0), it.getArgument(1)) }.`when`(player).addMediaItem(anyInt(), anyItem(placeholder))
        doAnswer { items.addAll(it.getArgument<List<MediaItem>>(0)) }.`when`(player as Player).addMediaItems(anyList())
        doAnswer { items.removeAt(it.getArgument<Int>(0)) }.`when`(player).removeMediaItem(anyInt())
    }

    private fun anyItem(placeholder: MediaItem): MediaItem = org.mockito.ArgumentMatchers.any(MediaItem::class.java) ?: placeholder

    /** The show's feed and what the listener has finished; autoplay needs nothing else for a serial show. */
    private inner class ShowSources : SmartQueueSources {
        override suspend fun getEpisodes(podcastId: String): List<Episode> = feed.reversed()
        override suspend fun getCompletedEpisodeIds(): Set<String> = feed.filter { it.title in finished }.mapTo(HashSet()) { it.id }
        override suspend fun getPodcastDetails(podcastId: String): Podcast = show
        override suspend fun getSubscribedPodcasts(): List<Podcast> = emptyList()
        override suspend fun getRecentlyPlayedPodcastIds(sinceMs: Long): Set<String> = emptySet()
        override suspend fun getResumeCandidates(): List<ListeningHistoryEntity> = emptyList()
        override suspend fun getRecentHistory(limit: Int): List<ListeningHistoryEntity> = emptyList()
        override suspend fun getRegion(): String = "us"
        override suspend fun getInterests(): List<String> = emptyList()
        override suspend fun getHistoryForRecommendations(limit: Int): List<HistoryItem> = emptyList()
        override suspend fun getPersonalizedRecommendations(history: List<HistoryItem>, interests: List<String>, country: String?, subscribedPodcastIds: List<String>, subscribedGenres: List<String>): List<Episode> = emptyList()
        override suspend fun getSimilarEpisodes(episodeId: String, podcastId: String, title: String, description: String, podcastTitle: String, country: String?): List<Episode> = emptyList()
        override suspend fun getTrendingPodcasts(country: String, category: String?): List<Podcast> = emptyList()
    }
}
