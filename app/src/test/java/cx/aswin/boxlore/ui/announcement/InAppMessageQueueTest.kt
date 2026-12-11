package cx.aswin.boxlore.ui.announcement

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.AnnouncementSchedule
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.walkWindows
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The queue's card as the app root hosts it, across live window changes and a recreated screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InAppMessageQueueTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val queue = mutableStateOf<List<Announcement>?>(null)
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private var restoreAnalytics: () -> Unit = {}
    private var now = 1_000L
    private val linksReady = mutableStateOf(true)

    /** Whether a button's link opens; the routes its taps asked for. */
    private var opens = true
    private val opened = mutableListOf<String>()

    /** Something else on screen the next card waits for: the updater, or one of Home's prompts. */
    private val held = mutableStateOf(false)

    /** The session a card's button opened something in, as the app root keeps it. */
    private val actedIn = mutableStateOf<String?>(null)

    /** Each frame: whether the queue was still loading, and whether Home's prompts were told a message may be up. */
    private val promptFrames = mutableListOf<Pair<Boolean, Boolean>>()

    @Before fun recordAnalytics() {
        restoreAnalytics = AnalyticsHelper.installRecordingSink(events)
    }

    @After fun restoreAnalytics() = restoreAnalytics.invoke()

    /** Keeps views and endings the way the repository does, in memory: the slot's message counts once per session. */
    private val store = object : InAppMessageStore {
        private val slotSessions = mutableMapOf<String, String>()

        override suspend fun recordView(announcement: Announcement, session: String): Boolean {
            val list = queue.value.orEmpty()
            val key = AnnouncementQueue.key(announcement)
            val index = list.indexOfFirst { AnnouncementQueue.key(it) == key }
            if (index < 0) return false
            val schedule = list[index].schedule ?: return slotSessions.put(key, session) != session
            if (schedule.lastShownSession == session) return false
            queue.value = list.toMutableList().also { it[index] = list[index].copy(schedule = schedule.copy(shows = schedule.shows + 1, lastShownSession = session)) }
            return true
        }

        override suspend fun finish(announcement: Announcement) {
            queue.value = queue.value.orEmpty().filterNot { AnnouncementQueue.key(it) == AnnouncementQueue.key(announcement) }
        }
    }

    private fun message(id: String, at: Long, startsAt: Long? = null, maxShows: Int = 1) =
        Announcement("Message $id", "Body", null, null, null, false, at, "ANNOUNCEMENT", schedule = AnnouncementSchedule(id, startsAtMs = startsAt, maxShows = maxShows))

    /** A message sent without an id, the single slot. */
    private fun slot(at: Long) = Announcement("Message slot", "Body", null, null, null, false, at, "ANNOUNCEMENT")

    @Composable
    private fun Host(messageStore: InAppMessageStore = store) {
        BoxLoreTheme(darkTheme = false, dynamicColor = false) {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalEchoMotion provides false) {
                val session = rememberAnnouncementSession { now }
                // The app root reads the queue from storage, so a new or recreated screen has it only after its first frame.
                val loaded by produceState(false) { value = true }
                val loadedQueue = queue.value.takeIf { loaded }
                // Held and put first as the app root does.
                val up = rememberUpAnnouncement(
                    loadedQueue,
                    session,
                    held = held.value || actedIn.value == session,
                    goesFirst = AndroidAutoTip::isAlert,
                ) { now }
                up?.let {
                    InAppMessageHost(
                        up,
                        session,
                        messageStore,
                        isSuppressed = { false },
                        onAction = { _, route ->
                            opened += route
                            opens
                        },
                        canOpen = { it == "feedback" },
                        linksReady = linksReady.value,
                        onActionEnded = { actedIn.value = session },
                    )
                }
                SideEffect { promptFrames += (loadedQueue == null) to messageSheetMayBeUp(loadedQueue, up) }
            }
        }
    }

    private fun viewed(id: String) = events.count { (name, props) -> name == "feature_announcement_action" && props["action"] == "viewed" && props["message_id"] == id }

    private fun viewedSlot(at: Long) = events.count { (name, props) ->
        name == "feature_announcement_action" && props["action"] == "viewed" && props["announcement_id"] == at.toString() && "message_id" !in props
    }

    private val everyGateBothWays = listOf(
        BoxloreTestWindows.W600_H900,
        BoxloreTestWindows.W599_H900,
        BoxloreTestWindows.W900_H480,
        BoxloreTestWindows.W900_H479,
        BoxloreTestWindows.W900_H480,
        BoxloreTestWindows.W841,
        BoxloreTestWindows.W839,
        BoxloreTestWindows.FOLD_BOOK,
        BoxloreTestWindows.FOLD_TABLETOP,
        BoxloreTestWindows.TABLET_PORTRAIT,
        BoxloreTestWindows.TABLET,
        BoxloreTestWindows.PHONE_LAND,
        BoxloreTestWindows.PHONE,
    )

    /** Leaves boxlore for [awayMs] and comes back to it. */
    private fun leaveAndComeBack(awayMs: Long) {
        val scenario = compose.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        now += awayMs
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    private fun assertShowing(id: String, hidden: String) {
        compose.onNodeWithText("Message $id").assertExists()
        compose.onNodeWithText("Message $hidden").assertDoesNotExist()
    }

    @Test
    fun `a message that arrives while boxlore is in the background counts as seen only once boxlore is back`() {
        compose.setContent { Host() }
        compose.waitForIdle()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.runOnIdle { queue.value = listOf(message("late", at = 1)) }
        compose.waitForIdle()
        assertEquals(0, viewed("late"))
        assertEquals(0, queue.value!!.single().schedule!!.shows)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(1, viewed("late"))
        assertEquals(1, queue.value!!.single().schedule!!.shows)
    }

    @Test
    fun `the card on screen stays up and counts one view while the window crosses every gate both ways`() {
        // "later" arrived first but starts later, so "first" is up, then the slot's message.
        queue.value = listOf(message("later", at = 1, startsAt = 50_000), message("first", at = 2), slot(at = 3))
        compose.setContent { Host() }
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        now = 10_000
        everyGateBothWays.forEachIndexed { step, next ->
            compose.walkWindows(window, next) {
                // Another message arriving mid-way re-reads the queue; it must wait its turn.
                if (step == 3) compose.runOnIdle { queue.value = queue.value!! + message("news", at = 4) }
                compose.waitForIdle()
                assertShowing("first", hidden = "news")
            }
        }
        assertEquals(1, queue.value!!.first { it.schedule?.messageId == "first" }.schedule!!.shows)
        assertEquals(1, viewed("first"))

        // Dismissing it brings the next eligible one in arrival order straight away: the slot's message.
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertShowing("slot", hidden = "first")
        everyGateBothWays.forEach { next ->
            compose.walkWindows(window, next) {
                compose.waitForIdle()
                assertShowing("slot", hidden = "news")
            }
        }
        assertEquals("A message without an id counts one view across every window change", 1, viewedSlot(at = 3))

        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertShowing("news", hidden = "slot")
        assertEquals(1, viewed("news"))
        assertEquals(0, viewed("later"))
    }

    @Test
    fun `coming back to boxlore re-checks the dates, and a long time away starts a new session`() {
        queue.value = listOf(message("soon", at = 1, startsAt = 5_000))
        compose.setContent { Host() }
        compose.waitForIdle()
        compose.onNodeWithText("Message soon").assertDoesNotExist()

        // It starts while boxlore is in the background; nothing else changes in the queue.
        leaveAndComeBack(awayMs = 10_000)
        compose.onNodeWithText("Message soon").assertExists()
        assertEquals(1, viewed("soon"))

        // A short break is the same session, so the one-show message stays up and counts nothing more.
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS - 1)
        compose.onNodeWithText("Message soon").assertExists()
        assertEquals(1, viewed("soon"))

        // After a long one it has used its show, so it is gone.
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message soon").assertDoesNotExist()
        assertEquals(1, viewed("soon"))
    }

    @Test
    fun `a card waits for its links before it counts a view, and stays up when its button opened nothing`() {
        linksReady.value = false
        val ask = message("ask", at = 1).copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback")
        queue.value = listOf(ask, message("next", at = 2))
        compose.setContent { Host() }
        compose.waitForIdle()
        compose.onNodeWithText("Message ask").assertDoesNotExist()
        assertEquals(0, queue.value!!.first().schedule!!.shows)
        assertEquals(0, viewed("ask"))

        // Once links resolve it is seen with its button, and that is the view counted.
        compose.runOnIdle { linksReady.value = true }
        compose.waitForIdle()
        compose.onNodeWithText("Open Feedback").assertExists()
        assertEquals(1, queue.value!!.first().schedule!!.shows)
        assertEquals(1, viewed("ask"))

        opens = false
        compose.onNodeWithText("Open Feedback").performClick()
        compose.waitForIdle()
        assertShowing("ask", hidden = "next")

        // A button that opened Feedback ends the card, and the next one waits instead of covering Feedback.
        opens = true
        compose.onNodeWithText("Open Feedback").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Message ask").assertDoesNotExist()
        compose.onNodeWithText("Message next").assertDoesNotExist()
        assertEquals(listOf("feedback", "feedback"), opened)
        assertEquals(1, viewed("ask"))
        assertEquals(0, viewed("next"))

        // A short break is the same session; the next session brings it up.
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS - 1)
        compose.onNodeWithText("Message next").assertDoesNotExist()
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        assertShowing("next", hidden = "ask")
        assertEquals(1, viewed("next"))
    }

    @Test
    fun `while the updater or a Home prompt is up the next card waits, and the card already up stays`() {
        queue.value = listOf(message("first", at = 1), message("second", at = 2))
        compose.setContent { Host() }
        compose.waitForIdle()
        assertShowing("first", hidden = "second")

        // A hold never takes down the card on screen, whatever the window does meanwhile.
        compose.runOnIdle { held.value = true }
        compose.walkWindows(window, BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE) {
            compose.waitForIdle()
            assertShowing("first", hidden = "second")
        }
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Message second").assertDoesNotExist()
        assertEquals(0, viewed("second"))

        compose.runOnIdle { held.value = false }
        compose.waitForIdle()
        assertShowing("second", hidden = "first")
        assertEquals(1, viewed("second"))
    }

    @Test
    fun `a card left open into a new session counts there too, and goes once its sessions are used`() {
        queue.value = listOf(message("twice", at = 1, maxShows = 2))
        compose.setContent { Host() }
        compose.waitForIdle()
        assertEquals(1, viewed("twice"))

        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message twice").assertExists()
        assertEquals(2, viewed("twice"))
        assertEquals(2, queue.value!!.single().schedule!!.shows)

        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message twice").assertDoesNotExist()
        assertEquals(2, viewed("twice"))
    }

    @Test
    fun `the Android Auto tip goes ahead of messages that were already waiting`() {
        val tip = Announcement(
            "Put boxlore on your car screen",
            "Body",
            AndroidAutoTip.GUIDE_URL,
            null,
            "Open the guide",
            true,
            5L,
            AndroidAutoTip.CATEGORY,
            presentation = "fullscreen",
        )
        queue.value = listOf(message("older", at = 1), tip)
        compose.setContent { Host() }
        compose.waitForIdle()
        compose.onNodeWithText("Put boxlore on your car screen").assertExists()
        compose.onNodeWithText("Message older").assertDoesNotExist()
    }

    @Test
    fun `a storage failure still sends one view and never breaks the screen`() {
        val failing = object : InAppMessageStore {
            override suspend fun recordView(announcement: Announcement, session: String): Boolean = throw IOException("disk full")

            override suspend fun finish(announcement: Announcement): Unit = throw IOException("disk full")
        }
        queue.value = listOf(message("first", at = 1))
        compose.setContent { Host(failing) }
        compose.waitForIdle()
        compose.walkWindows(window, BoxloreTestWindows.TABLET) { compose.waitForIdle() }
        assertEquals(1, viewed("first"))
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `a recreated screen keeps the session and the card, so a one-show message neither counts again nor gives way`() {
        val restoration = StateRestorationTester(compose)
        queue.value = listOf(message("later", at = 1, startsAt = 5_000), message("first", at = 2))
        restoration.setContent { Host() }
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        now = 10_000

        val beforeRestore = promptFrames.size
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        assertEquals(1, queue.value!!.first { it.schedule!!.messageId == "first" }.schedule!!.shows)
        assertEquals(1, viewed("first"))
        // From its first frame, while the queue loads, the recreated screen tells Home's prompts a
        // message may be up, so a waiting survey never opens under the card coming back.
        val recreated = promptFrames.drop(beforeRestore)
        assertTrue("The queue was still loading in the first frame", recreated.first().first)
        assertTrue(recreated.all { (_, mayBeUp) -> mayBeUp })

        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertTrue(queue.value!!.isEmpty())
        assertFalse("With no message left the prompts may show", promptFrames.last().second)
    }
}
