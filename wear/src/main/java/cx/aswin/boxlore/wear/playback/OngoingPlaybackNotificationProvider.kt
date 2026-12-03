package cx.aswin.boxlore.wear.playback

import android.app.PendingIntent
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.wear.ongoing.OngoingActivity
import com.google.common.collect.ImmutableList
import cx.aswin.boxlore.wear.R

/** When the playback notification is marked as a Wear OS ongoing activity. */
internal object OngoingPlaybackRules {
    /** While audio plays or is about to: a paused player is not ongoing, so the watch face drops it. */
    fun isOngoing(playWhenReady: Boolean, playbackState: Int, hasMedia: Boolean): Boolean =
        hasMedia && playWhenReady && playbackState != Player.STATE_ENDED && playbackState != Player.STATE_IDLE
}

/**
 * Media3's playback notification, marked as a Wear OS ongoing activity while audio plays. The watch
 * face then shows boxlore's mark, and tapping it opens the player.
 */
@OptIn(UnstableApi::class)
internal class OngoingPlaybackNotificationProvider(
    private val context: Context,
    private val openPlayer: PendingIntent,
) : DefaultMediaNotificationProvider(context) {
    init {
        setSmallIcon(R.drawable.ic_boxlore_mark)
    }

    override fun addNotificationActions(
        mediaSession: MediaSession,
        mediaButtons: ImmutableList<CommandButton>,
        builder: NotificationCompat.Builder,
        actionFactory: MediaNotification.ActionFactory,
    ): IntArray {
        val compactActions = super.addNotificationActions(mediaSession, mediaButtons, builder, actionFactory)
        val player = mediaSession.player
        if (OngoingPlaybackRules.isOngoing(player.playWhenReady, player.playbackState, player.mediaItemCount > 0)) {
            builder.setOngoing(true)
            OngoingActivity.Builder(context, DEFAULT_NOTIFICATION_ID, builder)
                .setStaticIcon(R.drawable.ic_boxlore_mark)
                .setTouchIntent(openPlayer)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .build()
                .apply(context)
        }
        return compactActions
    }
}
