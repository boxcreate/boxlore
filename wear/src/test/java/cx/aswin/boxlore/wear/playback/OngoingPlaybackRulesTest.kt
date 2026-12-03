package cx.aswin.boxlore.wear.playback

import androidx.media3.common.Player
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OngoingPlaybackRulesTest {
    @Test
    fun `playing or loading an episode is ongoing`() {
        assertTrue(OngoingPlaybackRules.isOngoing(playWhenReady = true, playbackState = Player.STATE_READY, hasMedia = true))
        assertTrue(OngoingPlaybackRules.isOngoing(playWhenReady = true, playbackState = Player.STATE_BUFFERING, hasMedia = true))
    }

    @Test
    fun `a paused, finished, stopped or empty player is not ongoing`() {
        assertFalse(OngoingPlaybackRules.isOngoing(playWhenReady = false, playbackState = Player.STATE_READY, hasMedia = true))
        assertFalse(OngoingPlaybackRules.isOngoing(playWhenReady = true, playbackState = Player.STATE_ENDED, hasMedia = true))
        assertFalse(OngoingPlaybackRules.isOngoing(playWhenReady = true, playbackState = Player.STATE_IDLE, hasMedia = true))
        assertFalse(OngoingPlaybackRules.isOngoing(playWhenReady = true, playbackState = Player.STATE_READY, hasMedia = false))
    }
}
