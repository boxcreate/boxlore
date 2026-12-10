package cx.aswin.boxlore.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.core.catalog.SharedAppDependenciesHolder
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.fcm.shouldSuppressAnnouncement
import cx.aswin.boxlore.navigation.PushTargetRouteAllowlist
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BoxLoreFcmService : FirebaseMessagingService() {
    private val CHANNEL_ID = "boxlore_announcements_v2"

    private fun userPreferences(): UserPreferencesRepository = (application as? BoxLoreApplication)?.userPreferencesRepository
        ?: SharedAppDependenciesHolder.require().userPreferencesRepository

    // Firebase Messaging still delivers rotation callbacks here; TokenWatcher migration is follow-up.
    @Suppress("DEPRECATION")
    @Deprecated("Overrides deprecated FirebaseMessagingService.onNewToken")
    override fun onNewToken(token: String) {
        @Suppress("DEPRECATION")
        super.onNewToken(token)
        RssNotificationSyncWorker.enqueue(applicationContext)
        FcmTopicHelper.subscribeDefaultTopics(applicationContext)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data
        if (data.isEmpty()) return

        val type = data["type"] ?: "push"
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackNotificationReceived(
            notificationType = type,
            podcastId = FcmPayloadParser.podcastId(data),
            episodeId = FcmPayloadParser.episodeId(data),
        )
        when (val route = FcmPayloadParser.route(data, PushTextFallbacks.from(this))) {
            FcmRoute.NewEpisode -> handleNewEpisodeMessage(data, message.priority == RemoteMessage.PRIORITY_HIGH)
            FcmRoute.SupportReply -> handleSupportReply(data)
            is FcmRoute.Poll -> route.poll?.let(::handlePoll)
            is FcmRoute.Announcement -> handleAnnouncement(route.notification, type)
            is FcmRoute.Ignore -> android.util.Log.w("BoxLoreFcmService", "Ignored message type ${route.type}")
        }
    }

    /** Fallbacks pass the same checks as every announcement, and their routes the same allowlist. */
    private fun handleAnnouncement(parsed: ParsedFcmNotification, type: String) {
        if (applicationContext.shouldSuppressAnnouncement(parsed.toAnnouncement())) return

        if (parsed.type == "in-app" || parsed.type == "both") {
            val prefs = userPreferences()
            CoroutineScope(Dispatchers.IO).launch { prefs.setAnnouncement(parsed.toAnnouncement()) }
        }

        if (parsed.type == "push" || parsed.type == "both") {
            handlePushAnnouncement(parsed, type)
        }
    }

    private fun handlePushAnnouncement(parsed: ParsedFcmNotification, type: String) {
        try {
            showPushNotification(parsed.copy(type = type))
        } catch (e: Exception) {
            android.util.Log.e("BoxLoreFcmService", "Failed to show push notification", e)
        }
    }

    /** A poll only joins the in-app queue: it never posts a notification. */
    private fun handlePoll(poll: UserPreferencesRepository.Announcement) {
        if (applicationContext.shouldSuppressAnnouncement(poll)) return
        val prefs = userPreferences()
        CoroutineScope(Dispatchers.IO).launch { prefs.setAnnouncement(poll) }
    }

    /** The boxlore team replied: Home shows it, and a notification opens the conversation. */
    private fun handleSupportReply(data: Map<String, String>) {
        runCatching { (application as BoxLoreApplication).container.supportRepository.onReplyPushed(data["threadId"]) }
            .onFailure { android.util.Log.w("BoxLoreFcmService", "Reply not recorded", it) }
        SupportReplyNotifications.show(this, data["threadId"], data["title"], data["body"])
    }

    private fun handleNewEpisodeMessage(data: Map<String, String>, highPriority: Boolean) {
        val podcastId = FcmPayloadParser.podcastId(data) ?: return
        val subscriptionRepository = try {
            SharedAppDependenciesHolder.require().subscriptionRepository
        } catch (_: Exception) {
            return
        }
        val acceptedScope = try {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                val show = subscriptionRepository.getPodcastEntity(podcastId)
                show?.isSubscribed == true && cx.aswin.boxlore.core.catalog.TrackedPodcastRtdbLogic.acceptsRelease(podcastId, show.feedUrl, FcmPayloadParser.feedUrl(data))
            }
        } catch (_: Exception) {
            false
        }
        if (!acceptedScope) return
        // FCM's callback lifetime is short: commit work locally before any network call.
        try {
            NewEpisodeDeliveryWorker.enqueue(applicationContext, data, highPriority).result.get(4, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) {
            android.util.Log.e("BoxLoreFcmService", "Unable to persist episode push; discovery will catch up", e)
        }
        try {
            val canPresent = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                subscriptionRepository.canPresentEpisodeNotification(podcastId, FcmPayloadParser.feedUrl(data))
            }
            if (canPresent) {
                NewEpisodeNotifications.show(this, podcastId, data) {
                    kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                        subscriptionRepository.canPresentEpisodeNotification(podcastId, FcmPayloadParser.feedUrl(data))
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("BoxLoreFcmService", "Unable to show episode notification", e)
        }
    }

    internal fun showPushNotification(notification: ParsedFcmNotification) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val config = getPushChannelConfig(notification.sound)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        }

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
                .setColor(android.graphics.Color.parseColor("#5B5BD6")) // Brand purple color matching launcher icon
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
        android.util.Log.w("BoxLoreFcmService", "Failed to create announcement PendingIntent due to UID quota exhaustion", e)
        null
    }

    private data class PushChannelConfig(val id: String, val name: String, val soundUri: Uri?, val importance: Int,)

    private fun getPushChannelConfig(sound: String?): PushChannelConfig = when (sound) {
        "chime" ->
            PushChannelConfig(
                id = "boxlore_new_episodes_v1",
                name = getString(cx.aswin.boxlore.R.string.app_channel_new_episode_alerts),
                soundUri = Uri.parse("android.resource://$packageName/raw/boxlore_chime"),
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
                soundUri = Uri.parse("android.resource://$packageName/raw/boxlore_announcement_chime"),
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
                    cx.aswin.boxlore.core.designsystem.components.loadArtworkBitmap(this@BoxLoreFcmService, listOf(imageUrl))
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
