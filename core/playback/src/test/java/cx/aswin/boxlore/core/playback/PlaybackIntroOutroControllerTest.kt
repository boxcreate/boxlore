package cx.aswin.boxlore.core.playback

import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.EpisodeIdentityDao
import cx.aswin.boxlore.core.database.ListeningHistoryDao
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackIntroOutroControllerTest {
    private fun history(lastPlayedAt: Long = System.currentTimeMillis() - 60_000L) = ListeningHistoryEntity(
        episodeId = "123", podcastId = "show", episodeTitle = "Halfway episode",
        episodeImageUrl = null, podcastImageUrl = null, episodeAudioUrl = "https://example.com/audio.mp3",
        podcastName = "Show", progressMs = 50_000L, durationMs = 100_000L,
        isCompleted = false, isLiked = false, lastPlayedAt = lastPlayedAt,
    )

    @Before fun clearBefore() {
        PlaybackActivationRequest.clear()
        SleepTimerHolder.sleepAtEndOfEpisode = false
    }

    @After fun clearAfter() {
        PlaybackActivationRequest.clear()
        SleepTimerHolder.sleepAtEndOfEpisode = false
    }

    private data class CompletionCallbacks(
        val onCompletion: (String, Long) -> Job? = { _, _ -> null },
        val onExhausted: (Player) -> Boolean = { false },
        val onRanOut: (String) -> Unit = {},
    )

    @Suppress("LongParameterList")
    private suspend fun TestScope.fixture(
        positionMs: Long = 100L,
        saved: ListeningHistoryEntity = history(),
        trimMs: Long = 0L,
        staleRestart: Boolean = true,
        entryPoint: String? = null,
        resolvePodcast: suspend () -> String? = { null },
        callbacks: CompletionCallbacks = CompletionCallbacks(),
        playbackType: Int = DeviceInfo.PLAYBACK_TYPE_LOCAL,
        rewindOnResumeMs: Long = 0L,
    ): Pair<PlaybackIntroOutroController, Player> {
        val dao = mock(ListeningHistoryDao::class.java)
        val db = mock(BoxLoreDatabase::class.java)
        `when`(db.listeningHistoryDao()).thenReturn(dao)
        // No alias: the episode is stored under one ID and its row is read as it is.
        `when`(db.episodeIdentityDao()).thenReturn(mock(EpisodeIdentityDao::class.java))
        `when`(dao.getHistoryItem("123")).thenReturn(saved)
        val player = mock(Player::class.java)
        `when`(player.currentPosition).thenReturn(positionMs)
        `when`(player.duration).thenReturn(100_000L)
        `when`(player.playbackState).thenReturn(Player.STATE_READY)
        `when`(player.deviceInfo).thenReturn(DeviceInfo.Builder(playbackType).build())
        val controller = PlaybackIntroOutroController(
            scope = this, database = db,
            globalSkipBeginningMs = { trimMs }, globalSkipEndingMs = { 0L },
            staleRestartEnabled = { staleRestart }, lifecycleEpisodeId = { it?.mediaId },
            findPodcastIdForEpisode = { resolvePodcast() }, onActiveDurationResolved = { _, _ -> },
            onNaturalCompletion = callbacks.onCompletion,
            onClearEndOfEpisodeSleep = { SleepTimerHolder.sleepAtEndOfEpisode = false },
            onContextQueueExhausted = callbacks.onExhausted,
            onQueueRanOut = callbacks.onRanOut,
            maxRewindOnResumeMs = { rewindOnResumeMs },
        )
        val extras = android.os.Bundle().apply { entryPoint?.let { putString("entry_point", it) } }
        val item = MediaItem.Builder().setMediaId("123").setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder().setExtras(extras).build(),
        ).build()
        `when`(player.currentMediaItem).thenReturn(item)
        controller.onMediaActivated(player, item)
        return controller to player
    }
    private fun checkActivation(positionMs: Long) = runTest {
        val (_, player) = fixture(positionMs)
        advanceUntilIdle()
        verify(player).seekTo(50_000L)
    }

    @Test fun `fresh unfinished episode resumes when auto transition reports exactly zero`() = checkActivation(0L)

    @Test fun `automatic activation at one millisecond restores saved progress`() = checkActivation(1L)

    @Test fun `automatic activation at one hundred milliseconds restores saved progress`() = checkActivation(100L)

    @Test fun `reopening boxlore keeps the position of the episode a Cast receiver is playing`() = runTest {
        // Regression: after a fresh start the TV's episode was sought back to the last saved progress.
        val (_, tv) = fixture(positionMs = 60_000L, playbackType = DeviceInfo.PLAYBACK_TYPE_REMOTE)
        // An episode Cast starts from the beginning still resumes from history.
        val (_, fromStart) = fixture(positionMs = 0L, playbackType = DeviceInfo.PLAYBACK_TYPE_REMOTE)
        advanceUntilIdle()
        verify(tv, never()).seekTo(50_000L)
        verify(fromStart).seekTo(50_000L)
    }

    @Test fun `resuming saved progress steps back by how long the episode was left`() = runTest {
        val now = System.currentTimeMillis()
        // Saved at 50 s with a 30 s maximum: a minute away goes back 10 s, a day away all 30 s.
        val (_, minuteAway) = fixture(saved = history(now - 60_000L), rewindOnResumeMs = 30_000L)
        val (_, dayAway) = fixture(saved = history(now - 24L * 3_600_000L), rewindOnResumeMs = 30_000L)
        // The app resumed it (a saved-progress request): the player already sits at 50 s.
        PlaybackActivationRequest.set("123", 50_000L, resumesSavedProgress = true)
        val (_, appResumed) = fixture(positionMs = 50_000L, rewindOnResumeMs = 30_000L)
        // A position the listener picked (chapter, timestamp link) is never rewound.
        PlaybackActivationRequest.set("123", 50_000L)
        val (_, picked) = fixture(positionMs = 50_000L, rewindOnResumeMs = 30_000L)
        advanceUntilIdle()
        verify(minuteAway).seekTo(40_000L)
        verify(dayAway).seekTo(20_000L)
        verify(appResumed).seekTo(40_000L)
        verify(picked, never()).seekTo(anyLong())
    }

    @Test fun `cold rewind stops at zero or the skip point and never follows a restart`() = runTest {
        val now = System.currentTimeMillis()
        val (_, pastIntro) = fixture(trimMs = 45_000L, saved = history(now - 3_600_000L), rewindOnResumeMs = 30_000L)
        PlaybackActivationRequest.set("123", 8_000L, resumesSavedProgress = true)
        val (_, nearStart) = fixture(positionMs = 8_000L, saved = history(now - 3_600_000L).copy(progressMs = 8_000L), rewindOnResumeMs = 30_000L)
        // Restart forgotten episodes starts it over: nothing to rewind.
        val (_, forgotten) = fixture(saved = history(now - PlaybackSkipPolicy.STALE_RESUME_MS - 60_000L), rewindOnResumeMs = 30_000L)
        advanceUntilIdle()
        verify(pastIntro).seekTo(45_000L)
        verify(nearStart).seekTo(0L)
        verify(forgotten, never()).seekTo(anyLong())
    }

    @Test fun `implicit seven day boundary is correct`() {
        val now = 1_700_000_000_000L
        fun resolve(age: Long) = PlaybackSkipPolicy.resolveInitialPosition(
            explicitPositionMs = null,
            savedProgressMs = 50_000L,
            isCompleted = false,
            skipBeginningMs = 0L,
            lastPlayedAtMs = now - age,
            staleRestartEnabled = true,
            nowMs = now,
        ).positionMs
        assertEquals(50_000L, resolve(60_000L))
        assertEquals(50_000L, resolve(PlaybackSkipPolicy.STALE_RESUME_MS))
        assertEquals(0L, resolve(PlaybackSkipPolicy.STALE_RESUME_MS + 1L))
    }

    @Test fun `intentional zero never resumes recent saved progress`() = runTest {
        PlaybackActivationRequest.set("123", 0L)
        val (_, player) = fixture(positionMs = 0L)
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `implicit zero restart retains intro trim without resurrecting saved progress`() = runTest {
        PlaybackActivationRequest.set("123", 0L, applyIntroTrim = true)
        val (_, player) = fixture(positionMs = 0L, trimMs = 10_000L)
        advanceUntilIdle()
        verify(player).seekTo(10_000L)
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `chosen positive seek is not replaced with saved progress`() = runTest {
        PlaybackActivationRequest.set("123", 35_000L)
        val (_, player) = fixture(positionMs = 35_000L)
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `returning after a different activation uses current history instead of abandoned position`() = runTest {
        val (controller, player) = fixture()
        val originalItem = player.currentMediaItem
        PlaybackActivationRequest.set("123", 10_000L)
        val otherItem = MediaItem.Builder().setMediaId("456").build()
        `when`(player.currentMediaItem).thenReturn(otherItem)
        controller.onMediaActivated(player, otherItem)
        advanceUntilIdle()

        `when`(player.currentMediaItem).thenReturn(originalItem)
        controller.onMediaActivated(player, originalItem)
        advanceUntilIdle()
        verify(player).seekTo(50_000L)
        verify(player, never()).seekTo(10_000L)
    }

    @Test fun `stale implicit episode starts over`() = runTest {
        val (_, player) = fixture(saved = history(System.currentTimeMillis() - PlaybackSkipPolicy.STALE_RESUME_MS - 60_000L))
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `history explicit resume bypasses stale cutoff`() = runTest {
        val (_, player) = fixture(
            saved = history(System.currentTimeMillis() - PlaybackSkipPolicy.STALE_RESUME_MS - 60_000L),
            entryPoint = "library_history",
        )
        advanceUntilIdle()
        verify(player).seekTo(50_000L)
    }

    @Test fun `disabled stale restart resumes old progress`() = runTest {
        val (_, player) = fixture(
            saved = history(System.currentTimeMillis() - PlaybackSkipPolicy.STALE_RESUME_MS - 60_000L),
            staleRestart = false,
        )
        advanceUntilIdle()
        verify(player).seekTo(50_000L)
    }

    @Test fun `completed episode does not resume completion position`() = runTest {
        val (_, player) = fixture(saved = history().copy(isCompleted = true))
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `saved seek waits for ready and a known duration`() = runTest {
        val (controller, player) = fixture()
        `when`(player.duration).thenReturn(androidx.media3.common.C.TIME_UNSET)
        `when`(player.playbackState).thenReturn(Player.STATE_BUFFERING)
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
        `when`(player.duration).thenReturn(100_000L)
        `when`(player.playbackState).thenReturn(Player.STATE_READY)
        controller.onReadyOrPlaying(player)
        verify(player).seekTo(50_000L)
    }

    @Test fun `user seek while loading cancels the pending resume`() = runTest {
        val (controller, player) = fixture()
        controller.onSeekDiscontinuity(20_000L, 100_000L, "user")
        advanceUntilIdle()
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `a seek while an episode resumed from saved progress is loading is kept`() = runTest {
        // Regression: starting at the saved place left a "resume" label behind, the listener's seek
        // took it, and playback went back to the saved place once loaded.
        AnalyticsHelper.consumeSeekSource()
        QueueStartState.markStartSignals("123", 50_000L, initialPositionMs = null)
        val (controller, player) = fixture(positionMs = 50_000L, saved = history(System.currentTimeMillis() - 3_600_000L), rewindOnResumeMs = 30_000L)
        `when`(player.playbackState).thenReturn(Player.STATE_BUFFERING)
        advanceUntilIdle()

        controller.onSeekDiscontinuity(80_000L, 100_000L, AnalyticsHelper.consumeSeekSource())
        `when`(player.playbackState).thenReturn(Player.STATE_READY)
        controller.onReadyOrPlaying(player)

        verify(player, never()).seekTo(anyLong())
    }

    @Test fun `listen time update waits for the old resume policy to resolve`() = runTest {
        val ready = CompletableDeferred<Unit>()
        val (controller, player) = fixture(
            saved = history(System.currentTimeMillis() - PlaybackSkipPolicy.STALE_RESUME_MS - 60_000L).copy(podcastId = ""),
            resolvePodcast = {
                ready.await()
                null
            },
        )
        var canRefreshListenTime = false
        launch { canRefreshListenTime = controller.awaitActivationConfiguration("123") }
        runCurrent()
        assertFalse(canRefreshListenTime)
        ready.complete(Unit)
        advanceUntilIdle()
        assertTrue(canRefreshListenTime)
        verify(player, never()).seekTo(50_000L)
    }

    @Test fun `replaced activation cannot refresh the previous episode listen time`() = runTest {
        val ready = CompletableDeferred<Unit>()
        val (controller, _) = fixture(saved = history().copy(podcastId = ""), resolvePodcast = {
            ready.await()
            null
        })
        var canRefreshListenTime = true
        launch { canRefreshListenTime = controller.awaitActivationConfiguration("123") }
        runCurrent()
        controller.reset(MediaItem.Builder().setMediaId("456").build(), 0L)
        ready.complete(Unit)
        advanceUntilIdle()
        assertFalse(canRefreshListenTime)
    }

    @Test fun `natural context end claims completion once and delegates terminal refill`() = runTest {
        var completions = 0
        var refills = 0
        val ranOut = mutableListOf<String>()
        val (controller, player) = fixture(
            callbacks = CompletionCallbacks(
            onCompletion = { _, _ ->
                completions++
                null
            },
            onExhausted = {
                refills++
                true
            },
            onRanOut = { ranOut += it },
        )
        )
        advanceUntilIdle()
        controller.onNaturalStateEnded(player)
        controller.onNaturalStateEnded(player)
        assertEquals(1, completions)
        assertEquals(2, refills)
        verify(player, never()).stop()
        assertEquals("the list's continuation decides whether it ran out", emptyList<String>(), ranOut)
    }

    @Test fun `natural end with nothing after it stops and reports the queue ran out, but not with a next episode`() = runTest {
        val ranOut = mutableListOf<String>()
        val (controller, player) = fixture(callbacks = CompletionCallbacks(onRanOut = { ranOut += it }))
        advanceUntilIdle()
        `when`(player.hasNextMediaItem()).thenReturn(true)
        controller.onNaturalStateEnded(player)
        verify(player, never()).stop()
        assertEquals(emptyList<String>(), ranOut)

        `when`(player.hasNextMediaItem()).thenReturn(false)
        controller.onNaturalStateEnded(player)
        verify(player).stop()
        assertEquals(listOf("123"), ranOut)
    }

    @Test fun `end of episode sleep prevents context fallback`() = runTest {
        var refills = 0
        val ranOut = mutableListOf<String>()
        val (controller, player) = fixture(
            callbacks = CompletionCallbacks(
            onExhausted = {
                refills++
                true
            },
            onRanOut = { ranOut += it },
        )
        )
        advanceUntilIdle()
        SleepTimerHolder.sleepAtEndOfEpisode = true
        controller.onNaturalStateEnded(player)
        assertEquals(0, refills)
        assertFalse(SleepTimerHolder.sleepAtEndOfEpisode)
        verify(player).pause()
        assertEquals("the sleep timer pauses; the queue hasn't run out", emptyList<String>(), ranOut)
    }

    @Test fun `positive transport seek while loading supersedes an implicit zero trim`() = runTest {
        PlaybackActivationRequest.set("123", 0L, applyIntroTrim = true)
        val (controller, player) = fixture(positionMs = 0L, trimMs = 10_000L)
        controller.onSeekDiscontinuity(35_000L, 100_000L, "transition")
        advanceUntilIdle()
        verify(player, never()).seekTo(10_000L)
        verify(player, never()).seekTo(50_000L)
    }
}
