package cx.aswin.boxlore.fcm

import androidx.work.Operation
import androidx.work.WorkManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.core.analytics.DistinctIdMemory
import cx.aswin.boxlore.core.catalog.SharedAppDependenciesHolder
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BoxLoreFcmService : FirebaseMessagingService() {
    /** This phone's PostHog id for delivery lists; null while it isn't known. */
    internal var distinctId: () -> String? = DistinctIdMemory::known

    private fun userPreferences(): UserPreferencesRepository = (application as? BoxLoreApplication)?.userPreferencesRepository
        ?: SharedAppDependenciesHolder.require().userPreferencesRepository

    /** Adds a message to the in-app queue. */
    internal var queueInApp: (UserPreferencesRepository.Announcement) -> Unit = { announcement ->
        val prefs = userPreferences()
        CoroutineScope(Dispatchers.IO).launch { prefs.setAnnouncement(announcement) }
    }

    /** What this phone remembers about message ids' notifications ([MessagePushes]). */
    internal var pushMemory: () -> MessagePushMemory = { userPreferences().messagePushMemory() }

    internal var nowMs: () -> Long = System::currentTimeMillis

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
        val route = FcmPayloadParser.route(data, PushTextFallbacks.from(this))
        // A list message counts as received only on a phone that shows it ([handleTargeted]).
        if (route !is FcmRoute.Targeted) {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackNotificationReceived(
                notificationType = type,
                podcastId = FcmPayloadParser.podcastId(data),
                episodeId = FcmPayloadParser.episodeId(data),
                messageId = FcmPayloadParser.messageId(data),
            )
        }
        when (route) {
            FcmRoute.NewEpisode -> handleNewEpisodeMessage(data, message.priority == RemoteMessage.PRIORITY_HIGH)
            FcmRoute.SupportReply -> handleSupportReply(data)
            is FcmRoute.Poll -> route.poll?.let(::handlePoll)
            is FcmRoute.Targeted -> route.audience?.let { handleTargeted(data, it) }
            is FcmRoute.Announcement -> handleAnnouncement(route.notification, type, data)
            is FcmRoute.Ignore -> android.util.Log.w("BoxLoreFcmService", "Ignored message type ${route.type}")
        }
    }

    /**
     * Fallbacks pass the same checks as every announcement, and their routes the same allowlist. The
     * in-app copy joins the queue; the notification follows the message's dates and what this phone
     * already did with its id ([MessagePushes]), and [data] waits for its start when it starts later.
     */
    private fun handleAnnouncement(parsed: ParsedFcmNotification, type: String, data: Map<String, String>) {
        if (applicationContext.shouldSuppressAnnouncement(parsed.toAnnouncement())) return

        if (parsed.showsInApp) queueInApp(parsed.toAnnouncement())

        if (parsed.showsAsPush) {
            handlePushAnnouncement(parsed, type, data)
        }
    }

    /**
     * A delivery-list message ([TargetedMessages]) shows as an ordinary message on a phone it is for
     * and nowhere else. While this phone's id isn't known it waits in [TargetedMessageWorker]; a copy
     * this phone can decide on replaces a waiting one, so an earlier list never shows it later.
     */
    private fun handleTargeted(data: Map<String, String>, audience: TargetedMessages.Audience) {
        val receivedAtMs = System.currentTimeMillis()
        val parsed = FcmPayloadParser.parse(TargetedMessages.ordinary(data, audience), PushTextFallbacks.from(this))
        val suppressed = applicationContext.shouldSuppressAnnouncement(parsed.toAnnouncement(receivedAtMs))
        val decision = if (suppressed) TargetedMessages.Decision.SKIP else TargetedMessages.decide(audience, distinctId())
        // FCM's callback lifetime is short: commit the waiting copy, or drop an earlier one, before returning.
        commitWork {
            if (decision == TargetedMessages.Decision.WAIT) {
                TargetedMessageWorker.enqueue(applicationContext, data, receivedAtMs)
            } else {
                WorkManager.getInstance(applicationContext).cancelUniqueWork(TargetedMessageWorker.workName(audience.messageId))
            }
        }
        // A phone a corrected list leaves out drops a notification an earlier copy scheduled for its start.
        if (decision == TargetedMessages.Decision.SKIP) {
            commitWork { WorkManager.getInstance(applicationContext).cancelUniqueWork(MessageNotificationWorker.workName(audience.messageId)) }
        }
        if (decision == TargetedMessages.Decision.SHOW) {
            TargetedMessages.trackReceived(audience)
            handleAnnouncement(parsed, audience.shownAs, TargetedMessages.ordinary(data, audience))
        }
    }

    private fun commitWork(operation: () -> Operation?) {
        try {
            operation()?.result?.get(4, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) {
            android.util.Log.e("BoxLoreFcmService", "Unable to update a waiting list message", e)
        }
    }

    private fun handlePushAnnouncement(parsed: ParsedFcmNotification, type: String, data: Map<String, String>) {
        try {
            // FCM's callback lifetime is short: a notification that waits is committed before returning.
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                MessagePushes.deliver(applicationContext, parsed.copy(type = type), data, pushMemory(), nowMs())
            }
        } catch (e: Exception) {
            android.util.Log.e("BoxLoreFcmService", "Failed to show push notification", e)
        }
    }

    /** A poll only joins the in-app queue: it never posts a notification. */
    private fun handlePoll(poll: UserPreferencesRepository.Announcement) {
        if (applicationContext.shouldSuppressAnnouncement(poll)) return
        queueInApp(poll)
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

    internal fun showPushNotification(notification: ParsedFcmNotification) = AnnouncementNotifications(this).show(notification)
}
