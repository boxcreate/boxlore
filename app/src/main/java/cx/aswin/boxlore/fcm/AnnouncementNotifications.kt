package cx.aswin.boxlore.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import cx.aswin.boxlore.navigation.PushTargetRouteAllowlist

/**
 * Posts an announcement's system notification, from the FCM service or from a delivery-list
 * message that waited for this phone's id ([TargetedMessageWorker]).
 */
internal class AnnouncementNotifications(base: Context) : ContextWrapper(base) {
    fun show(notification: ParsedFcmNotification) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val config = getPushChannelConfig(notification.sound)

        val channel =
            NotificationChannel(config.id, config.name, config.importance).apply {
                description = getString(cx.aswin.boxlore.R.string.app_channel_announcements_description)
                if (config.soundUri != null) {
                    val audioAttributes =
                        AudioAttributes
                            .Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .build()
                    setSound(config.soundUri, audioAttributes)
                } else {
                    setSound(null, null)
                }
            }
        notificationManager.createNotificationChannel(channel)

        // A message sent again with the same `message_id` replaces its notification instead of adding one.
        val announcementKey = notification.messageId ?: notification.podcastId ?: notification.route ?: notification.title
        val slot = NewEpisodeFcmLogic.announcementSlot(announcementKey)
        val notificationId = NewEpisodeFcmLogic.ANNOUNCEMENT_NOTIFICATION_ID_BASE + slot
        val contentRequestCode = NewEpisodeFcmLogic.ANNOUNCEMENT_REQUEST_CODE_BASE + slot
        val actionRequestCode = NewEpisodeFcmLogic.ANNOUNCEMENT_ACTION_REQUEST_CODE_BASE + slot
        val target = PushTargetRouteAllowlist.sanitize(pushAnnouncementTarget(notification))

        val pendingIntent = announcementPendingIntent(contentRequestCode, notification, target)

        val notificationBuilder =
            NotificationCompat
                .Builder(this, config.id)
                .setSmallIcon(cx.aswin.boxlore.R.drawable.ic_notification_custom)
                .setColor("#5B5BD6".toColorInt()) // Brand purple color matching launcher icon
                .setContentTitle(notification.title)
                .setContentText(notification.body)
                .setAutoCancel(true)

        if (pendingIntent != null) {
            notificationBuilder.setContentIntent(pendingIntent)
        }

        if (config.soundUri != null) {
            notificationBuilder.setSound(config.soundUri)
        }

        val route = target
        if (notification.showActionInPush && !route.isNullOrBlank()) {
            val actionPendingIntent = announcementPendingIntent(actionRequestCode, notification, route)
            if (actionPendingIntent != null) {
                notificationBuilder.addAction(
                    cx.aswin.boxlore.R.drawable.ic_notification_custom,
                    notification.actionLabel,
                    actionPendingIntent,
                )
            }
        }

        loadPushImage(notificationBuilder, notification.imageUrl)
        notificationManager.notify(notificationId, notificationBuilder.build())
    }

    private fun announcementPendingIntent(requestCode: Int, notification: ParsedFcmNotification, target: String?): PendingIntent? = try {
        PendingIntent.getActivity(
            this,
            requestCode,
            createPushIntent(target, notification.type, notification.podcastId, notification.episodeId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    } catch (e: SecurityException) {
        android.util.Log.w("AnnouncementNotifications", "Failed to create announcement PendingIntent due to UID quota exhaustion", e)
        null
    }

    private data class PushChannelConfig(val id: String, val name: String, val soundUri: Uri?, val importance: Int,)

    private fun getPushChannelConfig(sound: String?): PushChannelConfig = when (sound) {
        "chime" ->
            PushChannelConfig(
                id = "boxlore_new_episodes_v1",
                name = getString(cx.aswin.boxlore.R.string.app_channel_new_episode_alerts),
                soundUri = "android.resource://$packageName/raw/boxlore_chime".toUri(),
                importance = NotificationManager.IMPORTANCE_DEFAULT,
            )
        "silent" ->
            PushChannelConfig(
                id = "boxlore_silent_v1",
                name = getString(cx.aswin.boxlore.R.string.app_channel_silent),
                soundUri = null,
                importance = NotificationManager.IMPORTANCE_LOW,
            )
        else ->
            PushChannelConfig(
                id = "boxlore_announcements_v2",
                name = getString(cx.aswin.boxlore.R.string.app_channel_announcements),
                soundUri = "android.resource://$packageName/raw/boxlore_announcement_chime".toUri(),
                importance = NotificationManager.IMPORTANCE_DEFAULT,
            )
    }

    private fun createPushIntent(
        route: String?,
        notificationType: String = "push",
        podcastId: String? = null,
        episodeId: String? = null,
    ): Intent =
        NewEpisodeFcmLogic.createNormalizedPushIntent(
            context = this,
            targetRoute = route,
            notificationType = notificationType,
            podcastId = podcastId,
            episodeId = episodeId,
        )

    private fun loadPushImage(builder: NotificationCompat.Builder, imageUrl: String?,) {
        if (imageUrl.isNullOrBlank()) return
        try {
            val bitmap = kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(4_000) {
                    cx.aswin.boxlore.core.designsystem.components.loadArtworkBitmap(this@AnnouncementNotifications, listOf(imageUrl))
                }
            }
            if (bitmap != null) {
                builder.setStyle(
                    NotificationCompat
                        .BigPictureStyle()
                        .bigPicture(bitmap)
                        .bigLargeIcon(null as android.graphics.Bitmap?),
                )
                builder.setLargeIcon(bitmap)
            }
        } catch (e: Exception) {
            // Ignore image fetch failure
        }
    }
}
