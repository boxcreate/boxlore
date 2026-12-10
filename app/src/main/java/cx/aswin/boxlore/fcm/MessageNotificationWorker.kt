package cx.aswin.boxlore.fcm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cx.aswin.boxlore.BoxLoreApplication
import cx.aswin.boxlore.core.catalog.SharedAppDependenciesHolder
import java.util.concurrent.TimeUnit

/**
 * Posts the notification of a `push` or `both` message at its `starts_at`. The FCM service keeps the
 * message here when it arrives early ([MessagePushes]); at the start it is checked again, so one
 * whose card was finished, that has ended or that the release rules now hold back never goes up.
 */
class MessageNotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    internal var memory: () -> MessagePushMemory = {
        ((context.applicationContext as? BoxLoreApplication)?.userPreferencesRepository ?: SharedAppDependenciesHolder.require().userPreferencesRepository)
            .messagePushMemory()
    }

    internal var nowMs: () -> Long = System::currentTimeMillis

    override suspend fun doWork(): Result {
        val data = inputData.keyValueMap.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
        val parsed = FcmPayloadParser.parse(data, PushTextFallbacks.from(applicationContext)).copy(type = data["type"] ?: "push")
        if (applicationContext.shouldSuppressAnnouncement(parsed.toAnnouncement())) return Result.success()
        // It runs at or after the start; a clock a moment behind never sends it back to wait.
        val now = maxOf(nowMs(), parsed.startsAtMs ?: 0L)
        MessagePushes.deliver(applicationContext, parsed, data, memory(), now)
        return Result.success()
    }

    companion object {
        /** One waiting notification per message: a resend replaces it. */
        fun workName(messageId: String): String = "message-notification-$messageId"

        /** Keeps [data] until [delayMs] from now; null when it has no `message_id`. */
        fun enqueue(context: Context, data: Map<String, String>, delayMs: Long): Operation? {
            val messageId = FcmPayloadParser.messageId(data) ?: return null
            val input = Data.Builder().apply { data.forEach { (key, value) -> putString(key, value) } }.build()
            val request = OneTimeWorkRequestBuilder<MessageNotificationWorker>()
                .setInputData(input)
                .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            return WorkManager.getInstance(context).enqueueUniqueWork(workName(messageId), ExistingWorkPolicy.REPLACE, request)
        }
    }
}
