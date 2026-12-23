package cx.aswin.boxlore.core.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs a real [MediaController], which says "idle" when it is stopped but not that it no longer plays. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoppedPlayerStateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val playerStateFlow = MutableStateFlow(PlayerState())
    private lateinit var session: MediaSession
    private lateinit var controller: MediaController

    @Before
    fun setUp() {
        session = MediaSession.Builder(context, PlayingPlayer()).build()
        val connecting = MediaController.Builder(context, session.token).buildAsync()
        settle()
        controller = connecting.get()
        controller.addListener(bridge())
        playerStateFlow.value = PlayerState(isPlaying = controller.isPlaying)
    }

    @After
    fun tearDown() {
        controller.release()
        session.release()
    }

    /** Stopping Cast stops the player this way; a state left on "playing" turned every later tap on Play into a pause. */
    @Test
    fun aStoppedPlayerIsNoLongerShownAsPlaying() {
        assertTrue(playerStateFlow.value.isPlaying)

        controller.stop()
        settle()

        assertFalse(controller.isPlaying)
        assertFalse(playerStateFlow.value.isPlaying)
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun bridge() = PlaybackMediaControllerBridge(
        context = context,
        scope = TestScope(),
        playerStateFlow = playerStateFlow,
        mediaHandle = PlaybackMediaControllerHandle().also { it.controller = controller },
        queueRepository = mock(QueueRepository::class.java),
        currentSkipBehavior = { "skip" },
        onPlaybackStarted = {},
        startProgressTicker = {},
        stopProgressTicker = {},
        cancelSleepTimer = {},
        syncQueueToDb = {},
        reconcileQueueWithController = {},
        markEpisodeAsCompleted = { _, _ -> },
        findPodcastIdForEpisode = { null },
        hasActiveCastSession = { false },
        findStoredPodcast = { null },
    )

    private class PlayingPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        private var state = Player.STATE_READY

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("episode").setMediaItem(MediaItem.Builder().setMediaId("episode").build()).build()))
            .setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(state)
            .build()

        override fun handleStop(): ListenableFuture<*> {
            state = Player.STATE_IDLE
            return Futures.immediateVoidFuture()
        }
    }
}
