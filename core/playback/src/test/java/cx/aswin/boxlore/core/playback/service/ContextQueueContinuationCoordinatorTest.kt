package cx.aswin.boxlore.core.playback.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import cx.aswin.boxlore.core.playback.PlaybackLifecycleSignals
import cx.aswin.boxlore.core.playback.PlaybackQueueContext
import cx.aswin.boxlore.core.playback.SleepTimerHolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContextQueueContinuationCoordinatorTest {
    @Test fun `receiver finished idle completes context but pause stop and errors do not`() {
        assertTrue(shouldCompleteRemoteContext(Player.STATE_IDLE, true, false, true))
        assertFalse(shouldCompleteRemoteContext(Player.STATE_READY, true, false, true))
        assertFalse(shouldCompleteRemoteContext(Player.STATE_IDLE, true, false, false))
        assertFalse(shouldCompleteRemoteContext(Player.STATE_IDLE, true, true, true))
        assertFalse(shouldCompleteRemoteContext(Player.STATE_IDLE, false, false, true))
    }

    @Test fun `asynchronous Cast insertion waits for the next item before advancing`() = runTest {
        val player = player()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ -> true }, { it.stop() }, { ranOut += it?.mediaId })
        coordinator.onExhausted(player)
        runCurrent()
        verify(player, never()).play()
        advanceTimeBy(200L)
        `when`(player.hasNextMediaItem()).thenReturn(true)
        advanceUntilIdle()
        verify(player).seekToNextMediaItem()
        verify(player).play()
        verify(player, never()).stop()
        assertEquals("a list that continues hasn't run out", emptyList<String?>(), ranOut)
    }

    @Before fun resetSleep() {
        SleepTimerHolder.sleepAtEndOfEpisode = false
        PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = null
    }

    @After fun clearSleep() {
        SleepTimerHolder.sleepAtEndOfEpisode = false
        PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = null
    }

    private fun player(context: Boolean = true, entryPoint: String = PlaybackQueueContext.NEW_EPISODES): Player = mock(Player::class.java).also { player ->
        val extras = Bundle().apply {
            if (context) putString("source_entry_point", entryPoint)
        }
        val item = MediaItem.Builder().setMediaId("123")
            .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build()).build()
        `when`(player.currentMediaItem).thenReturn(item)
        `when`(player.playWhenReady).thenReturn(true)
        `when`(player.hasNextMediaItem()).thenReturn(false)
    }

    @Test fun `completion persists before one refill and terminal playback advances`() = runTest {
        val player = player()
        val completed = CompletableDeferred<Unit>()
        var calls = 0
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, { completed.await() }, { _, _ ->
            calls++
            `when`(player.hasNextMediaItem()).thenReturn(true)
            true
        }, { it.stop() })
        assertTrue(coordinator.onExhausted(player))
        assertTrue(coordinator.onExhausted(player))
        runCurrent()
        assertEquals(0, calls)
        completed.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, calls)
        verify(player).seekToNextMediaItem()
        verify(player).prepare()
        verify(player).play()
        verify(player, never()).stop()
    }

    @Test fun `a finished playlist continues once, like New Episodes`() = runTest {
        val player = player(entryPoint = PlaybackQueueContext.PLAYLIST)
        var calls = 0
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ ->
            calls++
            `when`(player.hasNextMediaItem()).thenReturn(true)
            true
        }, { it.stop() })
        assertTrue(coordinator.onExhausted(player))
        advanceUntilIdle()
        assertEquals(1, calls)
        verify(player).seekToNextMediaItem()
        verify(player).play()
    }

    @Test fun `an unknown source entry point is not a chosen list`() = runTest {
        val player = player(entryPoint = "playlist:list-a")
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ -> true }, { it.stop() })
        assertFalse(coordinator.onExhausted(player))
    }

    @Test fun `empty fallback stops terminal context playback and reports the list ran out`() = runTest {
        val player = player()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ -> false }, { it.stop() }, { ranOut += it?.mediaId })
        assertTrue(coordinator.onExhausted(player))
        advanceUntilIdle()
        verify(player).stop()
        verify(player, never()).play()
        assertEquals(listOf<String?>("123"), ranOut)
    }

    @Test fun `context fallback advance is attributed to natural completion and signal expires`() = runTest {
        val player = player()
        val item = player.currentMediaItem!!.buildUpon().setMediaId("queue:123").build()
        `when`(player.currentMediaItem).thenReturn(item)
        var transitionEpisodeId: String? = null
        doAnswer {
            transitionEpisodeId = PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId
            null
        }.`when`(player).seekToNextMediaItem()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ ->
            `when`(player.hasNextMediaItem()).thenReturn(true)
            true
        }, { it.stop() })

        coordinator.onExhausted(player)
        runCurrent()
        assertEquals("123", transitionEpisodeId)
        assertEquals("123", PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId)
        advanceTimeBy(2_000L)
        runCurrent()
        assertNull(PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId)
    }

    @Test fun `continuation cleanup retains a newer natural advance signal`() = runTest {
        val player = player()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ ->
            `when`(player.hasNextMediaItem()).thenReturn(true)
            true
        }, { it.stop() })
        coordinator.onExhausted(player)
        runCurrent()
        PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = "newer"
        advanceUntilIdle()
        assertEquals("newer", PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId)
    }

    @Test fun `new queue invalidates suspended recommendation result`() = runTest {
        val player = player()
        val loaded = CompletableDeferred<Unit>()
        var generation = 1L
        var accepted = true
        val coordinator = ContextQueueContinuationCoordinator(this, { generation }, {}, { _, isCurrent ->
            loaded.await()
            accepted = isCurrent()
            true
        }, { it.stop() })
        coordinator.onExhausted(player)
        runCurrent()
        generation++
        loaded.complete(Unit)
        advanceUntilIdle()
        assertFalse(accepted)
        verify(player, never()).play()
        verify(player, never()).stop()
    }

    @Test fun `pause during refill prevents automatic restart`() = runTest {
        val player = player()
        val loaded = CompletableDeferred<Unit>()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ ->
            loaded.await()
            true
        }, { it.stop() }, { ranOut += it?.mediaId })
        coordinator.onExhausted(player)
        runCurrent()
        `when`(player.playWhenReady).thenReturn(false)
        loaded.complete(Unit)
        advanceUntilIdle()
        verify(player, never()).play()
        verify(player, never()).stop()
        assertEquals("a pause leaves the player as it is", emptyList<String?>(), ranOut)
    }

    @Test fun `sleep timer and ordinary queues do not request context continuation`() = runTest {
        var calls = 0
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ ->
            calls++
            true
        }, { it.stop() })
        assertFalse(coordinator.onExhausted(player(context = false)))
        SleepTimerHolder.sleepAtEndOfEpisode = true
        assertFalse(coordinator.onExhausted(player()))
        advanceUntilIdle()
        assertEquals(0, calls)
    }

    @Test fun `added episodes the receiver never shows stop playback without reporting the list ran out`() = runTest {
        val player = player()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ -> true }, { it.stop() }, { ranOut += it?.mediaId })
        coordinator.onExhausted(player)
        advanceUntilIdle()
        verify(player).stop()
        assertEquals(emptyList<String?>(), ranOut)
    }

    @Test fun `failed refill stops instead of leaving ended player ready to play`() = runTest {
        val player = player()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { _, _ -> error("offline") }, { it.stop() }, { ranOut += it?.mediaId })
        coordinator.onExhausted(player)
        advanceUntilIdle()
        verify(player).stop()
        verify(player, never()).play()
        assertEquals("a failed refill isn't an empty list", emptyList<String?>(), ranOut)
    }

    @Test fun `an episode queued during the wait means the list hasn't run out`() = runTest {
        val player = player()
        val ranOut = mutableListOf<String?>()
        val coordinator = ContextQueueContinuationCoordinator(this, { 1L }, {}, { queued, _ ->
            `when`(queued.hasNextMediaItem()).thenReturn(true)
            false
        }, { it.stop() }, { ranOut += it?.mediaId })
        coordinator.onExhausted(player)
        advanceUntilIdle()
        assertEquals(emptyList<String?>(), ranOut)
    }
}
