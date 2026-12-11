package cx.aswin.boxlore.fcm

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.firebase.messaging.RemoteMessage
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.prefs.AnnouncementPushState
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.fcm.TargetedMessagesTest.Companion.LISTED_ID
import cx.aswin.boxlore.fcm.TargetedMessagesTest.Companion.OTHER_ID
import cx.aswin.boxlore.fcm.TargetedMessagesTest.Companion.payload
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Delivery lists on the phone: the FCM service shows a list message as an ordinary one only on a phone
 * it is for, and hands it to [TargetedMessageWorker] while this phone's id isn't known; the worker
 * keeps it until the id is known or the message ends, then shows it like the service would.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TargetedMessageDeliveryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val arrivedAt = Instant.parse("2026-12-10T00:00:00Z").toEpochMilli()
    private val queued = mutableListOf<UserPreferencesRepository.Announcement>()

    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private var restoreAnalytics: () -> Unit = {}

    /** Work is recorded but never run here: the worker is tested on its own below. */
    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor {}.build())
        restoreAnalytics = AnalyticsHelper.installRecordingSink(events)
    }

    @After
    fun tearDown() = restoreAnalytics()

    /** Each `notification_received` sent so far, as its properties. */
    private fun received() = events.filter { it.first == "notification_received" }.map { it.second }

    /** What a phone that shows a list message sends: its ordinary type, the list's id and `targeted`. */
    private fun listReceived(shownAs: String) = mapOf("notification_type" to shownAs, "message_id" to "winter-tip", "targeted" to true)

    @Test
    fun theServicePostsAListedPushAndNothingForOtherPhones() {
        assertNotNull("Listed and included: shown", receive(payload(shownAs = "push"), LISTED_ID))
        assertNull("Not listed: never shown", receive(payload(shownAs = "push"), OTHER_ID))
        assertNull("Listed and excluded: never shown", receive(payload(mode = "exclude", shownAs = "push"), LISTED_ID))
        assertNotNull("Not listed and excluded: shown", receive(payload(mode = "exclude", shownAs = "push"), OTHER_ID))
        assertTrue("Nothing waits once the id is known", waiting().isEmpty())
        assertEquals("Only the two phones that show it count it as received", List(2) { listReceived("push") }, received())

        // An ordinary message still counts on every phone that gets it.
        events.clear()
        receive(ordinary(payload(shownAs = "push")), OTHER_ID)
        assertEquals(listOf("push"), received().map { it["notification_type"] })
        assertNull(received().single()["targeted"])
        events.clear()

        // A copy that starts later waits for its start; a corrected list that leaves this phone out drops it.
        val later = payload(shownAs = "push") + ("starts_at" to "2026-12-12T00:00:00Z")
        assertNull(receive(later, LISTED_ID))
        assertEquals(listOf(false), scheduled().map { it.state.isFinished })
        assertNull(receive(later + ("audience_mode" to "exclude"), LISTED_ID))
        assertTrue("The scheduled notification is cancelled", scheduled().all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun theServiceQueuesAListedInAppMessageAndNothingForOtherPhones() {
        assertNull(receive(payload(shownAs = "in-app"), LISTED_ID))
        assertEquals(listOf("winter-tip"), queued.map { it.schedule?.messageId })
        assertNull(receive(payload(shownAs = "in-app"), OTHER_ID))
        assertTrue("Not listed: never queued", queued.isEmpty())
        assertNotNull(receive(payload(shownAs = "both"), LISTED_ID))
        assertEquals("both: queued and posted", 1, queued.size)
        assertEquals(listOf(listReceived("in-app"), listReceived("both")), received())
    }

    @Test
    fun theServiceHoldsAListMessageUntilThisPhonesIdIsKnownAndDropsABrokenList() {
        assertNull(receive(payload(shownAs = "push"), null))
        assertEquals("It waits as one unfinished job", listOf(false), waiting().map { it.state.isFinished })

        assertNull(receive(payload(shownAs = "push") - "audience_salt", null))
        assertNull(receive(payload(shownAs = "push") - "audience_salt", LISTED_ID))
        assertEquals("A broken list never waits", listOf(false), waiting().map { it.state.isFinished })

        // A corrected copy that leaves this phone out arrives once its id is known: the old list never shows it later.
        assertNull(receive(payload(shownAs = "push", hashes = "AAAAAAAAAAA"), LISTED_ID))
        assertTrue("The waiting copy is dropped", waiting().all { it.state.isFinished })
        assertTrue("Waiting, broken and skipped copies count as nothing", received().isEmpty())
    }

    @Test
    fun theWorkerRetriesWhileTheIdIsUnknownForBothModes() = runBlocking {
        for (mode in listOf("include", "exclude")) {
            val deps = FakeDependencies(id = null)
            assertEquals(mode, ListenableWorker.Result.retry(), worker(payload(mode), deps).doWork())
            assertTrue(mode, deps.delivered.isEmpty())
        }
        assertTrue("A copy that waits counts as nothing yet", received().isEmpty())
    }

    @Test
    fun theWorkerShowsTheOrdinaryMessageOnAPhoneItIsForAndDropsItElsewhere() = runBlocking {
        val listed = FakeDependencies(id = LISTED_ID)
        assertEquals(ListenableWorker.Result.success(), worker(payload(shownAs = "in-app"), listed).doWork())
        val (parsed, receivedAt) = listed.delivered.single()
        assertEquals("It hands on the ordinary message", null, listed.data.single()["audience_hashes"])
        assertEquals("in-app", parsed.type)
        assertEquals("winter-tip", parsed.messageId)
        assertEquals("A tip for you", parsed.title)
        assertEquals("Its arrival, not the run, starts its window", arrivedAt, receivedAt)

        val other = FakeDependencies(id = OTHER_ID)
        assertEquals(ListenableWorker.Result.success(), worker(payload(), other).doWork())
        assertTrue(other.delivered.isEmpty())

        // A listed phone whose release rules hold the copy back shows nothing, as the FCM service's would.
        val heldBack = FakeDependencies(id = LISTED_ID, shows = false)
        assertEquals(ListenableWorker.Result.success(), worker(payload(), heldBack).doWork())
        assertEquals("Received once, by the phone that shows it", listOf(listReceived("in-app")), received())
    }

    @Test
    fun theWorkerGivesUpWhenTheMessageEndsOrItsListDoesNotRead() = runBlocking {
        val endsAt = Instant.parse("2027-01-10T00:00:00Z").toEpochMilli()
        val ended = FakeDependencies(id = LISTED_ID)
        assertEquals(ListenableWorker.Result.success(), worker(payload(), ended, nowMs = endsAt).doWork())
        // Without ends_at a message ends 30 days after it arrived.
        val open = payload() - "ends_at"
        assertEquals(ListenableWorker.Result.success(), worker(open, ended, nowMs = arrivedAt + MAX_MESSAGE_WINDOW_MS).doWork())
        assertEquals(ListenableWorker.Result.success(), worker(payload() - "audience_hashes", ended).doWork())
        assertEquals(0, ended.idReads)
        assertTrue(ended.delivered.isEmpty())

        val stillOpen = FakeDependencies(id = null)
        assertEquals(ListenableWorker.Result.retry(), worker(open, stillOpen, nowMs = arrivedAt + MAX_MESSAGE_WINDOW_MS - 1).doWork())
    }

    @Test
    fun theWorkerKeepsAnInAppCopyAndPostsAPushUnlessTheReleaseRulesHoldItBack() = runBlocking {
        val prefs = UserPreferencesRepository(context)
        val deliver = TargetedMessageWorker.AppDependencies(context) { prefs }
        val now = System.currentTimeMillis()
        // Without ends_at it stays for 30 days from now, so the check doesn't depend on today's date.
        val open = payload(shownAs = "both") - "ends_at"

        val release = open + mapOf("release_alert" to "true", "release_version_code" to "1")
        assertFalse("An old release: held back", deliver.deliver(parse(release), ordinary(release), now))
        assertTrue("An old release: not queued", prefs.announcementQueueStream.first().isEmpty())
        assertNull("An old release: not posted", posted())

        assertTrue(deliver.deliver(parse(open), ordinary(open), now))
        assertEquals(listOf("winter-tip"), prefs.announcementQueueStream.first().map { it.schedule?.messageId })
        assertNotNull(posted())
    }

    /** The announcement notification [data] posted with this phone's id [id], or null; in-app copies land in [queued]. */
    private fun receive(data: Map<String, String>, id: String?): android.app.Notification? {
        val service = Robolectric.buildService(BoxLoreFcmService::class.java).create().get()
        service.distinctId = { id }
        // The message's own clock, so its fixed dates never expire under the test.
        service.nowMs = { arrivedAt }
        queued.clear()
        service.queueInApp = { queued += it }
        // Each delivery is this message's first on the phone.
        service.pushMemory = {
            object : MessagePushMemory {
                override suspend fun state(messageId: String) = AnnouncementPushState.NEW

                override suspend fun notified(messageId: String) = Unit
            }
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancelAll()
        service.onMessageReceived(RemoteMessage.Builder("boxlore@test").setData(data).build())
        return posted()
    }

    private fun posted(): android.app.Notification? {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return shadowOf(manager).getNotification(announcementTag("winter-tip"), NewEpisodeFcmLogic.ANNOUNCEMENT_TAGGED_NOTIFICATION_ID)
    }

    private fun ordinary(data: Map<String, String>) = TargetedMessages.ordinary(data, TargetedMessages.audience(data)!!)

    private fun parse(data: Map<String, String>): ParsedFcmNotification = FcmPayloadParser.parse(ordinary(data), PushTextFallbacks.from(context))

    private fun scheduled(): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(MessageNotificationWorker.workName("winter-tip")).get()

    private fun waiting(): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(TargetedMessageWorker.workName("winter-tip")).get()

    private fun worker(data: Map<String, String>, deps: FakeDependencies, nowMs: Long = arrivedAt): TargetedMessageWorker =
        TestListenableWorkerBuilder<TargetedMessageWorker>(context)
            .setInputData(
                Data.Builder().apply {
                    data.forEach { (key, value) -> putString(key, value) }
                    putLong(TargetedMessageWorker.KEY_RECEIVED_AT, arrivedAt)
                }.build(),
            )
            .build().apply {
                dependencies = deps
                this.nowMs = { nowMs }
            }

    /** A phone with PostHog id [id]; with [shows] false the release rules hold every copy back. */
    private class FakeDependencies(private val id: String?, private val shows: Boolean = true) : TargetedMessageWorker.Dependencies {
        val delivered = mutableListOf<Pair<ParsedFcmNotification, Long>>()
        val data = mutableListOf<Map<String, String>>()
        var idReads = 0

        override suspend fun distinctId(): String? {
            idReads++
            return id
        }

        override suspend fun deliver(parsed: ParsedFcmNotification, data: Map<String, String>, receivedAtMs: Long): Boolean {
            if (!shows) return false
            delivered += parsed to receivedAtMs
            this.data += data
            return true
        }
    }
}
