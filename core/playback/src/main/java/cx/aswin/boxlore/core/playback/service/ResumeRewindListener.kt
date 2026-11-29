package cx.aswin.boxlore.core.playback.service

import android.os.SystemClock
import androidx.media3.common.Player
import cx.aswin.boxlore.core.playback.ResumeRewindPolicy
import cx.aswin.boxlore.core.playback.ResumeRewindTracker

/**
 * Rewind on resume inside a session. Listens to the service's player, so a resume from any
 * controller (the app, the notification, headphone and car buttons, Android Auto, the watch) or the
 * end of a call steps back by [ResumeRewindPolicy.rewindMs] for the pause it ends. Nothing happens
 * when the item changed or the playhead moved during the pause ([ResumeRewindTracker]), or once
 * the episode has reached its end ([canRewind] false or the player has ended).
 */
internal class ResumeRewindListener(
    private val maxRewindMs: () -> Long,
    private val skipBeginningMs: () -> Long,
    private val canRewind: () -> Boolean,
    private val rewindTo: (Player, Long) -> Unit,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) : Player.Listener {
    private val tracker = ResumeRewindTracker()

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) tracker.onItemChanged()
        if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) tracker.onPlayheadMoved()
        if (!events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) return
        val wanted = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        val pausedForMs = tracker.onPlaybackWanted(wanted, player.currentMediaItem?.mediaId, nowMs()) ?: return
        if (player.playbackState == Player.STATE_ENDED || !canRewind()) return
        val rewindMs = ResumeRewindPolicy.rewindMs(maxRewindMs(), pausedForMs)
        val targetMs = ResumeRewindPolicy.targetPositionMs(player.currentPosition, rewindMs, skipBeginningMs()) ?: return
        rewindTo(player, targetMs)
    }
}
