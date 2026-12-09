package cx.aswin.boxlore.ui.announcement

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.AnnouncementQueue
import cx.aswin.boxlore.core.prefs.AnnouncementSchedule
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.walkWindows
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Before fun recordAnalytics() {
        restoreAnalytics = AnalyticsHelper.installRecordingSink(events)
    }

    @After fun restoreAnalytics() = restoreAnalytics.invoke()

    /** Keeps views and endings the way the repository does, in memory. */
    private val store = object : InAppMessageStore {
        override suspend fun recordView(announcement: Announcement, session: String): Boolean {
            val list = queue.value.orEmpty()
            val index = list.indexOfFirst { AnnouncementQueue.key(it) == AnnouncementQueue.key(announcement) }
            val schedule = list.getOrNull(index)?.schedule ?: return false
            if (schedule.lastShownSession == session) return false
            queue.value = list.toMutableList().also { it[index] = list[index].copy(schedule = schedule.copy(shows = schedule.shows + 1, lastShownSession = session)) }
            return true
        }

        override suspend fun finish(announcement: Announcement) {
            queue.value = queue.value.orEmpty().filterNot { AnnouncementQueue.key(it) == AnnouncementQueue.key(announcement) }
        }
    }

    private fun message(id: String, at: Long, startsAt: Long? = null) =
        Announcement("Message $id", "Body", null, null, null, false, at, "ANNOUNCEMENT", schedule = AnnouncementSchedule(id, startsAtMs = startsAt))

    @Composable
    private fun Host() {
        BoxLoreTheme(darkTheme = false, dynamicColor = false) {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalEchoMotion provides false) {
                val session = rememberAnnouncementSession()
                rememberUpAnnouncement(queue.value, session) { now }?.let { up ->
                    InAppMessageHost(up, session, store, isSuppressed = { false }, onOpen = { _, _ -> })
                }
            }
        }
    }

    private fun viewed(id: String) = events.count { (name, props) -> name == "feature_announcement_action" && props["action"] == "viewed" && props["message_id"] == id }

    private fun assertShowing(id: String, hidden: String) {
        compose.onNodeWithText("Message $id").assertExists()
        compose.onNodeWithText("Message $hidden").assertDoesNotExist()
    }

    @Test
    fun `the card on screen stays up and counts one view while the window crosses every gate both ways`() {
        // "later" arrived first but starts later, so "first" is up.
        queue.value = listOf(message("later", at = 1, startsAt = 5_000), message("first", at = 2))
        compose.setContent { Host() }
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        now = 10_000
        val steps = listOf(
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
        steps.forEachIndexed { step, next ->
            compose.walkWindows(window, next) {
                // Another message arriving mid-way re-reads the queue; "later" has started by now but must wait.
                if (step == 3) compose.runOnIdle { queue.value = queue.value!! + message("news", at = 3) }
                compose.waitForIdle()
                assertShowing("first", hidden = "later")
            }
        }
        assertEquals(1, queue.value!!.first { it.schedule!!.messageId == "first" }.schedule!!.shows)
        assertEquals(1, viewed("first"))

        // Dismissing it brings the next one in arrival order, which counts its own view.
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertShowing("later", hidden = "first")
        assertEquals(1, viewed("later"))
    }

    @Test
    fun `a recreated screen keeps the session and the card, so a one-show message neither counts again nor gives way`() {
        val restoration = StateRestorationTester(compose)
        queue.value = listOf(message("later", at = 1, startsAt = 5_000), message("first", at = 2))
        restoration.setContent { Host() }
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        now = 10_000

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertShowing("first", hidden = "later")
        assertEquals(1, queue.value!!.first { it.schedule!!.messageId == "first" }.schedule!!.shows)
        assertEquals(1, viewed("first"))
    }
}
