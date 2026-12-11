package cx.aswin.boxlore.fcm

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.core.analytics.DistinctIdMemory
import cx.aswin.boxlore.core.catalog.SharedAppDependenciesHolder
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import java.util.concurrent.TimeUnit

/**
 * Holds a delivery-list message ([TargetedMessages]) that arrived before this phone's PostHog id was
 * known, whether its list includes or excludes phones. Each run waits briefly for PostHog to finish
 * setting up, then shows the message as an ordinary one if this phone is one it is for (counting it
 * as received then), drops it if not, and tries again later while the id is still unknown, until the
 * message ends (its `ends_at`, at most 30 days after its start or arrival).
 */
class TargetedMessageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    internal interface Dependencies {
        /** This phone's PostHog id, waiting briefly for PostHog to set up; null while unknown. */
        suspend fun distinctId(): String?

        /**
         * Shows [parsed], read from the ordinary message [data], as a message that arrived at [receivedAtMs],
         * unless the release rules hold it back. Returns false when they do and nothing shows.
         */
        suspend fun deliver(parsed: ParsedFcmNotification, data: Map<String, String>, receivedAtMs: Long): Boolean
    }

    internal var dependencies: Dependencies = AppDependencies(context)

    internal var nowMs: () -> Long = System::currentTimeMillis

    override suspend fun doWork(): Result {
        val data = inputData.keyValueMap.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
        val audience = TargetedMessages.audience(data) ?: return Result.success()
        val receivedAtMs = inputData.getLong(KEY_RECEIVED_AT, nowMs())
        val ordinary = TargetedMessages.ordinary(data, audience)
        val parsed = FcmPayloadParser.parse(ordinary, PushTextFallbacks.from(applicationContext))
        val endsAtMs = messageSchedule(audience.messageId, parsed.startsAtMs, parsed.endsAtMs, parsed.maxShows, receivedAtMs).endsAtMs
        if (endsAtMs != null && nowMs() >= endsAtMs) return Result.success()
        return when (TargetedMessages.decide(audience, dependencies.distinctId())) {
            TargetedMessages.Decision.SHOW -> {
                // As in the FCM service, a copy the release rules hold back counts as nothing.
                if (dependencies.deliver(parsed, ordinary, receivedAtMs)) TargetedMessages.trackReceived(audience)
                Result.success()
            }
            TargetedMessages.Decision.SKIP -> Result.success()
            TargetedMessages.Decision.WAIT -> Result.retry()
        }
    }

    internal class AppDependencies(
        private val context: Context,
        private val userPreferences: () -> UserPreferencesRepository = {
            (context.applicationContext as? BoxLoreApplication)?.userPreferencesRepository
                ?: SharedAppDependenciesHolder.require().userPreferencesRepository
        },
    ) : Dependencies {
        override suspend fun distinctId(): String? = DistinctIdMemory.await(ID_WAIT_MS)

        override suspend fun deliver(parsed: ParsedFcmNotification, data: Map<String, String>, receivedAtMs: Long): Boolean {
            val announcement = parsed.toAnnouncement(receivedAtMs)
            if (context.shouldSuppressAnnouncement(announcement)) return false
            if (parsed.showsInApp) userPreferences().setAnnouncement(announcement)
            if (parsed.showsAsPush) {
                // Its notification keeps to its dates and posts once per id, as the FCM service's does.
                runCatching { MessagePushes.deliver(context, parsed, data, userPreferences().messagePushMemory(), System.currentTimeMillis()) }
                    .onFailure { android.util.Log.e("TargetedMessageWorker", "Failed to show push notification", it) }
            }
            return true
        }
    }

    companion object {
        internal const val KEY_RECEIVED_AT = "boxlore.targeted_received_at_ms"
        private const val ID_WAIT_MS = 10_000L
        private const val FIRST_RETRY_MINUTES = 1L

        /** One waiting copy per message: a resend replaces it. */
        fun workName(messageId: String): String = "targeted-message-$messageId"

        /** Keeps [data] waiting as this message's one copy; null when it has no `message_id`. */
        fun enqueue(context: Context, data: Map<String, String>, receivedAtMs: Long): Operation? {
            val messageId = FcmPayloadParser.messageId(data) ?: return null
            val input = Data.Builder().apply {
                data.forEach { (key, value) -> putString(key, value) }
                putLong(KEY_RECEIVED_AT, receivedAtMs)
            }.build()
            val request = OneTimeWorkRequestBuilder<TargetedMessageWorker>()
                .setInputData(input)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, FIRST_RETRY_MINUTES, TimeUnit.MINUTES)
                .build()
            return WorkManager.getInstance(context).enqueueUniqueWork(workName(messageId), ExistingWorkPolicy.REPLACE, request)
        }
    }
}
