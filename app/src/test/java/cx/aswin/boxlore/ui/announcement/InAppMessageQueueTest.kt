package cx.aswin.boxlore.ui.announcement

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.AnnouncementOutcome
import cx.aswin.boxlore.core.prefs.AnnouncementPoll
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
import org.robolectric.shadows.ShadowDialog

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

        override suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome) {
            val key = AnnouncementQueue.key(announcement)
            queue.value = when (outcome) {
                AnnouncementOutcome.Finished -> queue.value.orEmpty().filterNot { AnnouncementQueue.key(it) == key }
                is AnnouncementOutcome.Answered ->
                    queue.value.orEmpty().map { if (AnnouncementQueue.key(it) == key) it.copy(schedule = it.schedule!!.copy(answeredSession = outcome.session)) else it }
                is AnnouncementOutcome.SetAside -> queue.value.orEmpty().map { waiting ->
                    when {
                        AnnouncementQueue.key(waiting) != key -> waiting
                        waiting.schedule == null -> waiting.copy(slotAsideSession = outcome.session)
                        else -> waiting.copy(schedule = waiting.schedule!!.copy(asideSession = outcome.session))
                    }
                }
            }
        }
    }

    private fun message(id: String, at: Long, startsAt: Long? = null, maxShows: Int = 1) =
        Announcement("Message $id", "Body", null, null, null, false, at, "ANNOUNCEMENT", schedule = AnnouncementSchedule(id, startsAtMs = startsAt, maxShows = maxShows))

    private fun poll(id: String, at: Long, maxShows: Int = 1) = message(id, at).copy(
        title = "How do you find new shows?",
        body = "",
        tone = "secondary",
        schedule = AnnouncementSchedule(id, maxShows = maxShows),
        poll = AnnouncementPoll("survey-1", "question-1", listOf("Search", LONG_ANSWER)),
    )

    @Test
    @Config(qualifiers = "w914dp-h610dp-mdpi")
    fun `in a short window a poll's header gives way so every answer shows without scrolling`() {
        window.value = BoxloreWindowLayout(914f, 610f)
        queue.value = listOf(
            poll("poll-1", at = 1).copy(
                title = "Where do you listen most?",
                body = "One tap, and it helps us decide what to build next.",
                poll = AnnouncementPoll("survey-1", "question-1", listOf("On a walk or run", "In the car", "At home")),
            ),
        )
        compose.setContent { Host() }
        compose.waitForIdle()
        listOf("Where do you listen most?", "On a walk or run", "In the car", "At home", "Not now").forEach { text ->
            val node = compose.onNodeWithText(text).fetchSemanticsNode()
            assertEquals("$text shows whole without scrolling", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        }
    }

    /** How the answer's own text was laid out in its button. */
    private fun answerLayout(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun survey(name: String, id: String) = events.count { (event, props) -> event == "survey $name" && props["message_id"] == id }

    /** A message sent without an id, the single slot. */
    private fun slot(at: Long) = Announcement("Message slot", "Body", null, null, null, false, at, "ANNOUNCEMENT")

    @Composable
    private fun Host(messageStore: InAppMessageStore = store) {
        BoxLoreTheme(darkTheme = false, dynamicColor = false) {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalEchoMotion provides false) {
                val session = rememberAnnouncementSession { now }
                var unsavedEndings by rememberUnsavedEndings(session)
                // The app root's clean-up, which runs again whenever the screen is recreated.
                LaunchedEffect(session) {
                    queue.value?.takeIf { list -> list.any { AnnouncementQueue.isSpent(it, now, session) } }?.let { list ->
                        queue.value = list.filterNot { AnnouncementQueue.isSpent(it, now, session) }
                    }
                }
                // The app root reads the queue from storage, so a new or recreated screen has it only after its first frame.
                val loaded by produceState(false) { value = true }
                val loadedQueue = queue.value.takeIf { loaded }
                // Held and put first as the app root does.
                val up = rememberUpAnnouncement(
                    loadedQueue,
                    session,
                    unsavedEndings,
                    held = held.value || actedIn.value == session,
                    goesFirst = AndroidAutoTip::isAlert,
                ) { now }
                up?.let {
                    InAppMessageHost(
                        up,
                        session,
                        messageStore,
                        isSuppressed = { false },
                        onUnsavedEnding = { unsavedEndings = unsavedEndings + AnnouncementQueue.key(it) },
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

        // A poll left open counts its show in the new session too.
        compose.runOnIdle { queue.value = listOf(poll("poll-1", at = 2, maxShows = 2)) }
        compose.waitForIdle()
        assertEquals(1, survey("shown", "poll-1"))
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Search").assertExists()
        assertEquals(2, survey("shown", "poll-1"))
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
    @Config(fontScale = 2f)
    fun `an answered poll keeps its thank-you across every gate both ways and a recreated screen, and never returns`() {
        val restoration = StateRestorationTester(compose)
        queue.value = listOf(poll("poll-1", at = 1), message("next", at = 2))
        restoration.setContent { Host() }
        compose.waitForIdle()
        compose.onNodeWithText("Quick poll").assertExists()
        compose.onNodeWithText("Message next").assertDoesNotExist()
        everyGateBothWays.take(6).forEach { next -> compose.walkWindows(window, next) { compose.onNodeWithText("Search").assertExists() } }
        assertEquals("One survey shown per session, whatever the window does", 1, survey("shown", "poll-1"))

        // Every answer is a full-width button at least 48dp tall, a long one included.
        compose.walkWindows(window, BoxloreTestWindows.PHONE) {
            val search = compose.onNodeWithText("Search").getUnclippedBoundsInRoot()
            val long = compose.onNodeWithText(LONG_ANSWER).getUnclippedBoundsInRoot()
            assertTrue(search.bottom - search.top >= 48.dp && long.bottom - long.top >= 48.dp)
            // At a large font size a long answer wraps past two lines and is never cut short.
            val layout = answerLayout(LONG_ANSWER)
            assertTrue("${layout.lineCount} lines", layout.lineCount > 2)
            assertFalse(layout.hasVisualOverflow)
        }

        compose.onNodeWithText("Search").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Thanks, that helps").assertExists()
        compose.onNodeWithText("Search").assertDoesNotExist()
        val sent = events.single { (name) -> name == "survey sent" }.second
        assertEquals("Search", sent["\$survey_response_question-1"])
        assertEquals(listOf(mapOf("id" to "question-1", "question" to "How do you find new shows?")), sent["\$survey_questions"])
        assertEquals("poll-1", sent["message_id"])
        assertTrue(queue.value!!.first().schedule!!.answered)

        everyGateBothWays.forEach { next ->
            compose.walkWindows(window, next) {
                compose.onNodeWithText("Thanks, that helps").assertExists()
                compose.onNodeWithText("Message next").assertDoesNotExist()
            }
        }
        // A recreated screen in the same session runs the clean-up again; the thank-you stays.
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("Thanks, that helps").assertExists()
        assertEquals(listOf("poll-1", "next"), queue.value!!.map { it.schedule!!.messageId })

        // The close icon ends it as Done does.
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertShowing("next", hidden = "poll-1")
        assertEquals(listOf("next"), queue.value!!.map { it.schedule!!.messageId })
        assertEquals(1, survey("sent", "poll-1"))
        assertEquals("An answered poll is never dismissed", 0, survey("dismissed", "poll-1"))
        assertEquals(0, viewed("poll-1"))
    }

    @Test
    fun `the close icon or Not now sets a poll aside for the session, a tap outside leaves it open, and it returns only while it has shows left`() {
        queue.value = listOf(poll("poll-1", at = 1, maxShows = 2))
        window.value = BoxloreTestWindows.TABLET
        compose.setContent { Host() }
        compose.waitForIdle()
        // On a tablet it is the same bounded panel as other messages.
        assertTrue(compose.onNodeWithTag("expanded_sheet_panel").getUnclippedBoundsInRoot().width <= ANNOUNCEMENT_SHEET_MAX_WIDTH)
        compose.onNode(isDialog()).performTouchInput { click(Offset(16f, 16f)) }
        compose.waitForIdle()
        compose.onNodeWithText("Search").assertExists()
        assertEquals(0, survey("dismissed", "poll-1"))
        // Still open as the window turns into a phone's, where its close icon sets it aside once.
        compose.walkWindows(window, BoxloreTestWindows.PHONE) {
            compose.onNodeWithText("Search").assertExists()
            compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Search").assertDoesNotExist()
        }
        assertEquals(1, survey("dismissed", "poll-1"))

        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS - 1)
        compose.onNodeWithText("Search").assertDoesNotExist()

        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        // Half open, its panel has only the lower half: the question still shows first, and Not now, in reach without a scroll, sets it aside.
        compose.walkWindows(window, BoxloreTestWindows.FOLD_TABLETOP) {
            listOf("How do you find new shows?", "Not now").forEach { text ->
                val node = compose.onNodeWithText(text).fetchSemanticsNode()
                assertEquals("$text shows whole", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
            }
            compose.onNodeWithText("Not now").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Search").assertDoesNotExist()
        }
        assertEquals(2, survey("shown", "poll-1"))
        assertEquals(2, survey("dismissed", "poll-1"))
        assertEquals(0, survey("sent", "poll-1"))

        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Search").assertDoesNotExist()
        assertEquals("Both shows are used", 2, survey("shown", "poll-1"))
    }

    @Test
    fun `Not now or Back sets a message aside like a poll, with or without an id, while its close icon ends it for good`() {
        val ask = message("ask", at = 1, maxShows = 3).copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback")
        queue.value = listOf(ask)
        compose.setContent { Host() }
        compose.waitForIdle()
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Message ask").assertDoesNotExist()

        // It stays away for the rest of the session and comes back in the next one.
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS - 1)
        compose.onNodeWithText("Message ask").assertDoesNotExist()
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message ask").assertExists()
        assertEquals(2, viewed("ask"))

        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Message ask").assertDoesNotExist()
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message ask").assertExists()
        assertEquals(3, viewed("ask"))

        // The close icon means done: it never comes back, whatever shows it had left.
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertTrue(queue.value!!.isEmpty())
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithText("Message ask").assertDoesNotExist()

        // A message sent without an id, such as a release card, is set aside the same way, and with no
        // show limit it comes back in every later session until it is closed.
        compose.runOnIdle { queue.value = listOf(slot(at = 2).copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback")) }
        compose.waitForIdle()
        compose.walkWindows(window, BoxloreTestWindows.TABLET) {
            compose.onNodeWithText("Not now").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Message slot").assertDoesNotExist()
        }
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS - 1)
        compose.onNodeWithText("Message slot").assertDoesNotExist()
        repeat(3) {
            leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
            compose.onNodeWithText("Message slot").assertExists()
            compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("Message slot").assertDoesNotExist()
        }
        assertEquals(4, viewedSlot(at = 2))
        leaveAndComeBack(awayMs = ANNOUNCEMENT_SESSION_GAP_MS)
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertTrue(queue.value!!.isEmpty())
    }

    @Test
    fun `a storage failure still sends one view, never breaks the screen, never holds up the next message and keeps an unsaved answer retryable`() {
        val failing = object : InAppMessageStore {
            override suspend fun recordView(announcement: Announcement, session: String): Boolean = throw IOException("disk full")

            override suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome): Unit = throw IOException("disk full")
        }
        val next = message("next", at = 3).copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback")
        queue.value = listOf(message("first", at = 1), poll("poll-1", at = 2), next)
        compose.setContent { Host(failing) }
        compose.waitForIdle()
        compose.walkWindows(window, BoxloreTestWindows.TABLET) { compose.waitForIdle() }
        assertEquals(1, viewed("first"))
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()

        // The poll comes up next; an answer that couldn't be saved is not sent and never hides behind a
        // thank-you: the question stays so it can be answered again.
        compose.onNodeWithText("Message first").assertDoesNotExist()
        compose.onNodeWithText("Search").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Thanks, that helps").assertDoesNotExist()
        compose.onNodeWithText("Search").assertExists()
        assertEquals(1, survey("shown", "poll-1"))
        assertEquals(0, survey("sent", "poll-1"))
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        compose.walkWindows(window, BoxloreTestWindows.PHONE) { assertShowing("next", hidden = "first") }
        compose.onNodeWithText("Thanks, that helps").assertDoesNotExist()

        // A button that opened its link ends the card too, though the ending couldn't be saved.
        compose.onNodeWithText("Open Feedback").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Message next").assertDoesNotExist()
        assertEquals(listOf("feedback"), opened)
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

    private companion object {
        /** An answer near the longest the phone takes. */
        const val LONG_ANSWER = "A friend, a family member or someone I follow on social media or in a group chat"
    }
}
