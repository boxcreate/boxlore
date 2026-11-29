package cx.aswin.boxlore.core.playback.service

import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Rewind on resume as the service's player reports it, whichever controller paused or resumed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResumeRewindListenerTest {
    private var nowMs = 0L
    private var latched = false
    private val rewinds = mutableListOf<Long>()
    private val player = mock(Player::class.java).also {
        `when`(it.currentMediaItem).thenReturn(MediaItem.Builder().setMediaId("episode").build())
        `when`(it.currentPosition).thenReturn(100_000L)
        `when`(it.playbackState).thenReturn(Player.STATE_READY)
    }
    private val listener =
        ResumeRewindListener(
            maxRewindMs = { 30_000L },
            skipBeginningMs = { 85_000L },
            canRewind = { !latched },
            rewindTo = { _, targetMs -> rewinds += targetMs },
            nowMs = { nowMs },
        )

    private fun report(playWhenReady: Boolean, suppression: Int = Player.PLAYBACK_SUPPRESSION_REASON_NONE, atMs: Long) {
        nowMs = atMs
        `when`(player.playWhenReady).thenReturn(playWhenReady)
        `when`(player.playbackSuppressionReason).thenReturn(suppression)
        val events = FlagSet.Builder().addAll(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED).build()
        listener.onEvents(player, Player.Events(events))
    }

    @Test fun `a call or a pause from any controller steps back when playback resumes`() {
        report(playWhenReady = true, atMs = 0L)
        // A call holds the audio for two minutes, then playback carries on by itself.
        report(playWhenReady = true, suppression = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS, atMs = 1_000L)
        report(playWhenReady = true, atMs = 121_000L)
        // A paused hour from the notification, resumed from the headphones; the skip point (85 s) bounds it.
        report(playWhenReady = false, atMs = 200_000L)
        report(playWhenReady = true, atMs = 200_000L + 2L * 3_600_000L)
        assertEquals(listOf(90_000L, 85_000L), rewinds)
    }

    @Test fun `an episode already finished at its effective end is not rewound`() {
        report(playWhenReady = true, atMs = 0L)
        report(playWhenReady = false, atMs = 1_000L)
        latched = true
        report(playWhenReady = true, atMs = 3_600_000L)
        assertEquals(emptyList<Long>(), rewinds)
    }
}
