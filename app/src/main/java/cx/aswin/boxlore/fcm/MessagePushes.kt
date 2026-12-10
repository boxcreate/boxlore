package cx.aswin.boxlore.fcm

import android.content.Context
import androidx.work.await
import cx.aswin.boxlore.core.prefs.AnnouncementPushState
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository

/** What a message's notification does when it arrives or starts ([MessagePushes.plan]). */
internal sealed interface MessagePushPlan {
    /** It goes up now: a new one, or a resend replacing its own copy that still shows (without alerting again). */
    data object Post : MessagePushPlan

    /** It waits for the message's `starts_at` ([MessageNotificationWorker]). */
    data class Wait(val atMs: Long) : MessagePushPlan

    /** It never goes up: the message ended, its card was finished, or it went up before and has since been cleared. */
    data object Skip : MessagePushPlan
}

/** What this phone remembers about message ids' notifications. */
internal interface MessagePushMemory {
    suspend fun state(messageId: String): AnnouncementPushState

    /** [messageId]'s notification went up. */
    suspend fun notified(messageId: String)
}

internal fun UserPreferencesRepository.messagePushMemory(): MessagePushMemory = object : MessagePushMemory {
    override suspend fun state(messageId: String) = announcementPushState(messageId)

    override suspend fun notified(messageId: String) = rememberAnnouncementNotified(messageId)
}

/**
 * The notification half of a `push` or `both` message. A message without a `message_id` posts as it
 * always has. One with an id keeps to its dates, as its in-app card does: it waits for `starts_at`
 * and never goes up once `ends_at` has passed. A resend of an id never notifies twice: it quietly
 * replaces the notification while that still shows, and posts nothing once the card was finished or
 * the notification cleared.
 */
internal object MessagePushes {
    fun plan(parsed: ParsedFcmNotification, state: AnnouncementPushState, showing: Boolean, nowMs: Long): MessagePushPlan {
        if (parsed.messageId == null) return MessagePushPlan.Post
        val startsAt = parsed.startsAtMs
        val endsAt = parsed.endsAtMs
        return when {
            state == AnnouncementPushState.DONE -> MessagePushPlan.Skip
            endsAt != null && nowMs >= endsAt -> MessagePushPlan.Skip
            startsAt != null && nowMs < startsAt -> MessagePushPlan.Wait(startsAt)
            state == AnnouncementPushState.NOTIFIED && !showing -> MessagePushPlan.Skip
            else -> MessagePushPlan.Post
        }
    }

    /**
     * Posts [parsed]'s notification, keeps [data] in [MessageNotificationWorker] until it starts, or
     * leaves it ([plan]); called by the FCM service, and again by the worker at the start.
     */
    suspend fun deliver(context: Context, parsed: ParsedFcmNotification, data: Map<String, String>, memory: MessagePushMemory, nowMs: Long) {
        val notifications = AnnouncementNotifications(context)
        val messageId = parsed.messageId
        val state = messageId?.let { memory.state(it) } ?: AnnouncementPushState.NEW
        val showing = messageId != null && notifications.isShowing(messageId)
        when (val plan = plan(parsed, state, showing, nowMs)) {
            MessagePushPlan.Skip -> Unit
            is MessagePushPlan.Wait -> MessageNotificationWorker.enqueue(context, data, plan.atMs - nowMs)?.result?.await()
            MessagePushPlan.Post -> {
                notifications.show(parsed)
                messageId?.let { memory.notified(it) }
            }
        }
    }
}
