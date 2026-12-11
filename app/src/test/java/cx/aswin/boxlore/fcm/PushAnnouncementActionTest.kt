package cx.aswin.boxlore.fcm

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.firebase.messaging.RemoteMessage
import cx.aswin.boxlore.core.prefs.AnnouncementPushState
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PushAnnouncementActionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val today = Instant.parse("2026-12-10T10:00:00Z").toEpochMilli()
    private val queued = mutableListOf<UserPreferencesRepository.Announcement>()
    private val memory = Memory()

    /** Work is recorded but never run here: the worker is run on its own. */
    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor {}.build())
        manager.cancelAll()
    }

    /** What this phone remembers about message ids, as the repository keeps it. */
    private class Memory : MessagePushMemory {
        val notified = mutableSetOf<String>()
        val done = mutableSetOf<String>()

        override suspend fun state(messageId: String) = when (messageId) {
            in done -> AnnouncementPushState.DONE
            in notified -> AnnouncementPushState.NOTIFIED
            else -> AnnouncementPushState.NEW
        }

        override suspend fun notified(messageId: String) {
            notified += messageId
        }
    }

    private fun message(id: String, vararg extra: Pair<String, String>) = mapOf(
        "type" to "both",
        "title" to "Message $id",
        "body" to "Body",
        "category" to "ANNOUNCEMENT",
        "message_id" to id,
        "route" to "https://example.org/$id",
        "show_action_in_push" to "true",
        "sound" to "silent",
    ) + extra

    /** Delivers [data] through the FCM service at [nowMs]. */
    private fun receive(data: Map<String, String>, nowMs: Long = today) {
        val service = Robolectric.buildService(BoxLoreFcmService::class.java).create().get()
        service.queueInApp = { queued += it }
        service.pushMemory = { memory }
        service.nowMs = { nowMs }
        service.onMessageReceived(RemoteMessage.Builder("boxlore@test").setData(data).build())
    }

    private fun posted(id: String): Notification? =
        shadowOf(manager).getNotification(announcementTag(id), NewEpisodeFcmLogic.ANNOUNCEMENT_TAGGED_NOTIFICATION_ID)

    private fun waiting(id: String) = WorkManager.getInstance(context).getWorkInfosForUniqueWork(MessageNotificationWorker.workName(id)).get()

    @Test fun `messages with their own ids keep their own notifications, and each tap names its message`() {
        receive(message("release-v0.0.36"))
        receive(message("echo-new-2026-12-12"))
        val release = posted("release-v0.0.36")!!
        val echo = posted("echo-new-2026-12-12")!!
        assertEquals(2, shadowOf(manager).allNotifications.size)
        listOf("release-v0.0.36" to release, "echo-new-2026-12-12" to echo).forEach { (id, notification) ->
            val tap = shadowOf(notification.contentIntent).savedIntent
            val action = shadowOf(notification.actions.single().actionIntent).savedIntent
            assertEquals(id, tap.getStringExtra("message_id"))
            assertEquals(id, action.getStringExtra("message_id"))
            assertEquals("https://example.org/$id", action.getStringExtra("target_route"))
        }
        assertNotEquals(release.contentIntent, echo.contentIntent)
        assertNotEquals(release.actions.single().actionIntent, echo.actions.single().actionIntent)
    }

    @Test fun `a resend replaces its notification quietly while it shows, and never posts a second one`() {
        receive(message("web-beta"))
        assertEquals(setOf("web-beta"), memory.notified)
        assertTrue("Alerts once", posted("web-beta")!!.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)

        // A corrected copy replaces the one still showing, without a second alert.
        receive(message("web-beta", "title" to "Message web-beta, fixed"))
        assertEquals(1, shadowOf(manager).allNotifications.size)
        val replaced = posted("web-beta")!!
        assertEquals("Message web-beta, fixed", shadowOf(replaced).contentTitle)
        assertTrue(replaced.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)

        // Once the listener cleared it, a resend posts nothing; its in-app copy still updates.
        manager.cancel(announcementTag("web-beta"), NewEpisodeFcmLogic.ANNOUNCEMENT_TAGGED_NOTIFICATION_ID)
        receive(message("web-beta"))
        assertNull(posted("web-beta"))
        assertEquals(3, queued.count { it.schedule?.messageId == "web-beta" })

        // A message whose card the listener finished never notifies again.
        memory.done += "closed-tip"
        receive(message("closed-tip"))
        assertNull(posted("closed-tip"))
    }

    @Test fun `a message's notification waits for its start, posts then, and never goes up after its end`() = runBlocking {
        val startsAt = Instant.parse("2026-12-10T18:00:00Z")
        val early = message("evening", "starts_at" to startsAt.toString(), "ends_at" to "2026-12-12T00:00:00Z")
        receive(early)
        assertNull("Nothing before its start", posted("evening"))
        assertEquals("The in-app copy waits in the queue as before", listOf("evening"), queued.mapNotNull { it.schedule?.messageId })
        assertEquals(listOf(false), waiting("evening").map { it.state.isFinished })

        val worker = TestListenableWorkerBuilder<MessageNotificationWorker>(context)
            .setInputData(Data.Builder().apply { early.forEach { (key, value) -> putString(key, value) } }.build())
            .build()
            .apply {
                memory = { this@PushAnnouncementActionTest.memory }
                nowMs = { startsAt.toEpochMilli() }
            }
        worker.doWork()
        assertNotNull("Posted at its start", posted("evening"))
        assertEquals(setOf("evening"), memory.notified)

        // A phone that comes back online after the end gets no notification, and nothing waits.
        receive(message("ended", "ends_at" to "2026-12-09T00:00:00Z"))
        assertNull(posted("ended"))
        assertTrue(waiting("ended").isEmpty())
    }

    @Test fun `a poll joins the in-app queue without a notification, and one that does not read is dropped`() {
        val poll = mapOf(
            "type" to "poll",
            "message_id" to "poll-1",
            "survey_id" to "survey-1",
            "question_id" to "q-1",
            "title" to "How do you find new shows?",
            "choices" to """["Search","Friends"]""",
            "fallback_type" to "both",
            "sound" to "default",
        )
        receive(poll)
        receive(poll - "choices" + ("message_id" to "poll-2"))
        assertEquals(listOf("q-1"), queued.map { it.poll?.questionId })
        assertTrue("A poll never notifies", shadowOf(manager).allNotifications.isEmpty())
        assertTrue(memory.notified.isEmpty())
    }

    @Test fun `a real notification action preserves the configured website destination`() {
        val route = "https://example.org/listen"
        val notification = show(route)
        val action = shadowOf(notification.actions.single().actionIntent).savedIntent
        assertEquals(route, action.getStringExtra("target_route"))
        assertEquals(Intent.ACTION_VIEW, action.action)
        assertNull(action.data)
        assertEquals("cx.aswin.boxlore.MainActivity", action.component?.className)
        assertNotEquals(notification.contentIntent, notification.actions.single().actionIntent)
    }

    @Test fun `legacy release download actions use the native updater target`() {
        val notification = show("https://github.com/boxcreate/boxlore/releases/download/v29/app.apk", release = true)
        val action = shadowOf(notification.actions.single().actionIntent).savedIntent
        assertEquals("boxlore://updates/download", action.getStringExtra("target_route"))
    }

    @Test fun `a general APK link stays a general web action`() {
        val route = "https://example.org/app.apk"
        val action = shadowOf(show(route).actions.single().actionIntent).savedIntent
        assertEquals(route, action.getStringExtra("target_route"))
    }

    @Test fun `unsafe and empty destinations do not create dead action buttons`() {
        assertNull(show("javascript:alert(1)").actions)
        assertNull(show("").actions)
        // An app link to a screen boxlore doesn't have, like a typo, gets no button either.
        assertNull(show("boxlore://libary").actions)
        assertNull(show("boxlore://unknown/path").actions)
        val known = shadowOf(show("boxlore://library").actions.single().actionIntent).savedIntent
        assertEquals("boxlore://library", known.getStringExtra("target_route"))
    }

    private fun show(route: String, release: Boolean = false): Notification {
        val service = Robolectric.buildService(BoxLoreFcmService::class.java).create().get()
        val parsed = FcmPayloadParser.parse(mapOf("title" to "Action test", "body" to "Body", "route" to route, "category" to "ANNOUNCEMENT", "release_alert" to release.toString(), "show_action_in_push" to "true", "sound" to "silent"), PushTextFallbacks.from(service))
        service.showPushNotification(parsed)
        val manager = service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val id = NewEpisodeFcmLogic.ANNOUNCEMENT_NOTIFICATION_ID_BASE + NewEpisodeFcmLogic.announcementSlot(route)
        return shadowOf(manager).getNotification(id)
    }
}
