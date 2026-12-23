package cx.aswin.boxlore.core.playback

import android.content.Context
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.SettableFuture
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.ranking.RankingFeedbackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [QueueManager.playEpisode] with a start time, as a shared link gives one, plays the episode from
 * that time and not from its saved place, whatever the player holds when it is asked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EpisodeStartTimeTest {
    private val originalMainDispatcher = PlaybackThreadPolicy.mainDispatcher
    private val testDispatcher = StandardTestDispatcher()
    private val state = MutableStateFlow(PlayerState())
    private val mediaHandle = PlaybackMediaControllerHandle()
    private val show = Podcast("show-1", "Show", "Host", "")
    private val linked = episode("5")

    @Before fun setUp() {
        Dispatchers.setMain(testDispatcher)
        PlaybackThreadPolicy.mainDispatcher = testDispatcher
        PlaybackActivationRequest.clear()
    }

    @After fun tearDown() {
        PlaybackActivationRequest.clear()
        PlaybackThreadPolicy.mainDispatcher = originalMainDispatcher
        Dispatchers.resetMain()
    }

    @Test fun `another episode is playing`() = assertStartsAtLinkTime(shown = listOf(episode("1"), episode("2")), loaded = true)

    @Test fun `nothing is loaded or shown`() = assertStartsAtLinkTime(shown = emptyList(), loaded = false)

    @Test fun `the episode waits in the queue`() = assertStartsAtLinkTime(shown = listOf(episode("1"), linked), loaded = true)

    @Test fun `the episode is playing already`() = assertStartsAtLinkTime(shown = listOf(linked, episode("2")), loaded = true)

    @Test fun `the queue was restored but the player holds nothing yet`() = assertStartsAtLinkTime(shown = listOf(linked, episode("2")), loaded = false)

    @Test fun `the queue was restored and the player is still connecting, as when a link opens the app`() =
        assertStartsAtLinkTime(shown = listOf(episode("1"), linked), loaded = false, connected = false)

    @Test fun `a queue that changes while the player connects still starts the asked episode`() = runTest(testDispatcher) {
        val connection = SettableFuture.create<MediaController>()
        mediaHandle.future = connection
        state.value = listOf(episode("1"), linked).shownState()
        manager().playEpisode(linked, show, initialPositionMs = LINK_MS)
        advanceUntilIdle()

        // Another device's queue arrives.
        state.value = state.value.copy(queue = listOf(episode("1"), episode("2"), linked))
        val player = FakePlayer(emptyList())
        connection.set(player.controller)
        advanceUntilIdle()

        assertEquals("5" to LINK_MS, player.playing)
    }

    @Test fun `without a start time the episode still starts from its saved place`() = runTest(testDispatcher) {
        listOf(listOf(episode("1"), linked), listOf(episode("1"))).forEach { shown ->
            val player = FakePlayer(shown)
            mediaHandle.controller = player.controller
            state.value = shown.shownState()

            manager().playEpisode(linked, show)
            advanceUntilIdle()

            assertEquals("5" to SAVED_MS, player.playing)
            assertEquals(PlaybackActivationRequest.Position(SAVED_MS, applyIntroTrim = false, resumesSavedProgress = true), PlaybackActivationRequest.consume("5"))
        }
    }

    private fun assertStartsAtLinkTime(shown: List<Episode>, loaded: Boolean, connected: Boolean = true) = runTest(testDispatcher) {
        val player = FakePlayer(if (loaded) shown else emptyList())
        val connection = SettableFuture.create<MediaController>()
        if (connected) mediaHandle.controller = player.controller else mediaHandle.future = connection
        state.value = shown.shownState()
        val alreadyPlaying = loaded && shown.first() == linked

        manager().playEpisode(linked, show, initialPositionMs = LINK_MS)
        advanceUntilIdle()
        if (!connected) connection.set(player.controller)
        advanceUntilIdle()

        assertEquals("5" to LINK_MS, player.playing)
        val picked = PlaybackActivationRequest.Position(LINK_MS, applyIntroTrim = false).takeUnless { alreadyPlaying }
        assertEquals("a picked place, so no rewind on resume", picked, PlaybackActivationRequest.consume("5"))
        if (linked in shown) assertEquals("the queue stays", shown, state.value.queue)
    }

    private fun episode(id: String) = Episode(id, "Episode $id", "", "https://example.com/$id.mp3", podcastId = "show-1", podcastTitle = "Show")

    private fun List<Episode>.shownState() = PlayerState(currentEpisode = firstOrNull(), currentPodcast = show.takeIf { isNotEmpty() }, queue = this)

    /** A [QueueManager] over the real queue and skip code, with every episode saved at [SAVED_MS]. */
    private fun TestScope.manager(): QueueManager {
        val queueRepository = mock(QueueRepository::class.java)
        val coordinator = PlaybackQueueCoordinator(
            scope = this,
            playerStateFlow = state,
            mediaHandle = mediaHandle,
            queueRepository = queueRepository,
            rankingFeedbackRepository = RankingFeedbackRepository.create(null),
            queueSkipMemory = mock(QueueSkipMemory::class.java),
            prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("start_time_test", Context.MODE_PRIVATE),
            playerDismissedKey = "player_dismissed",
            queueMaxSize = 50,
            checkSavedProgress = { _, initialPositionMs, _, _ -> (initialPositionMs ?: SAVED_MS) to false },
            onPlaybackStarted = {},
            storePendingEntryPoint = {},
            ensureCurrentHistoryRow = {},
            stopProgressTicker = {},
        )
        val transport = PlaybackTransportHelper(
            scope = this,
            playerStateFlow = state,
            mediaHandle = mediaHandle,
            storePendingEntryPoint = {},
            resolveInitialSeekMs = { _, _ -> SAVED_MS },
            resolvePersistedResumePositionMs = { _, _ -> SAVED_MS },
            playQueue = coordinator::replayQueue,
        )
        val repository = mock(PlaybackRepository::class.java)
        `when`(repository.playerState).thenReturn(state)
        `when`(repository.repositoryScope).thenReturn(this)
        `when`(repository.queueCoordinator).thenReturn(coordinator)
        `when`(repository.transportHelper).thenReturn(transport)
        return QueueManager(queueRepository, repository)
    }

    /** A [MediaController] that remembers what it holds and where it is. */
    private class FakePlayer(loaded: List<Episode>) {
        private var items = loaded.map { MediaItem.Builder().setMediaId(it.id).build() }
        private var index = 0
        private var positionMs = 0L
        private var started = false

        /** The episode and place that play, or null while nothing was started. */
        val playing: Pair<String, Long>? get() = items.getOrNull(index)?.takeIf { started }?.let { it.mediaId to positionMs }

        val controller: MediaController = mock(MediaController::class.java).also { player ->
            `when`(player.playbackParameters).thenReturn(PlaybackParameters.DEFAULT)
            `when`(player.deviceInfo).thenReturn(DeviceInfo.UNKNOWN)
            `when`(player.mediaItemCount).thenAnswer { items.size }
            `when`(player.currentMediaItemIndex).thenAnswer { index }
            `when`(player.getMediaItemAt(anyInt())).thenAnswer { items[it.getArgument(0)] }
            doAnswer { started = true }.`when`(player).play()
            doAnswer { positionMs = it.getArgument(0) }.`when`(player).seekTo(anyLong())
            doAnswer {
                index = it.getArgument(0)
                positionMs = it.getArgument(1)
            }.`when`(player).seekTo(anyInt(), anyLong())
            doAnswer {
                items = it.getArgument(0)
                index = it.getArgument(1)
                positionMs = it.getArgument(2)
            }.`when`(player).setMediaItems(anyList(), anyInt(), anyLong())
        }
    }

    private companion object {
        const val LINK_MS = 90_000L
        const val SAVED_MS = 600_000L
    }
}
