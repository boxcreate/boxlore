package cx.aswin.boxlore.ui.announcement

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.core.view.ViewCompat
import androidx.test.core.app.ActivityScenario
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.AnnouncementOutcome
import cx.aswin.boxlore.core.prefs.AnnouncementPoll
import cx.aswin.boxlore.core.prefs.AnnouncementSchedule
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.SystemInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * A message that nearly fills the screen between real system bars: it opens at its final height and
 * stays there. The bars matter: Material pads a sheet for the status bar by how far up it is, so a
 * message that fitted itself to what was left moved the sheet, and with it the room, without end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w369dp-h821dp-420dpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnnouncementSheetSteadyTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val phone = BoxloreWindowLayout(369f, 821f)
    private val px = 420 / 160f

    /** The status and gesture bars of a phone with a camera in its status bar, 40dp and 24dp. */
    private val bars = SystemInsets(statusTop = (40 * px).toInt(), navBottom = (24 * px).toInt())
    private val closings = mutableListOf<AnnouncementOutcome>()

    private val store = object : InAppMessageStore {
        override suspend fun recordView(announcement: Announcement, session: String) = true

        override suspend fun finish(announcement: Announcement, outcome: AnnouncementOutcome) {
            closings += outcome
        }
    }

    private val poll = Announcement(
        "How do you usually choose the next show to listen to?",
        "We're working on Explore. Your answer helps us choose what to show first when you open it.",
        null,
        null,
        null,
        false,
        1,
        "ANNOUNCEMENT",
        schedule = AnnouncementSchedule("poll-1", maxShows = 2),
        poll = AnnouncementPoll("survey-1", "question-1", listOf("From friends", "From charts", "From another show", "I search for a topic I like", "I rarely start a new show")),
    )

    private val message = poll.copy(
        title = "Choose what boxlore keeps for you",
        body = "You can change what boxlore remembers.\n- Open Settings\n- Tap Listening\n- Pick what to keep\n- Tap Done",
        route = "feedback",
        actionLabel = "Open Feedback",
        showActionInApp = true,
        schedule = AnnouncementSchedule("message-1"),
        poll = null,
    )

    private fun panel() = compose.onAllNodesWithTag(ANNOUNCEMENT_PANEL_TAG).fetchSemanticsNodes(atLeastOneRootRequired = false).singleOrNull()

    /** Each frame's panel height and top in px, from the first one in which any of it is on screen. */
    private class Frames(val heights: List<Int>, val tops: List<Float>)

    /** Opens [card] in a real [window] with the system [bars], records [count] frames, then runs [then] with the sheet still up. */
    private fun open(card: Announcement, window: BoxloreWindowLayout, fontScale: Float = 1f, count: Int = 50, then: () -> Unit = {}): Frames {
        RuntimeEnvironment.setQualifiers("+w${window.widthDp.toInt()}dp-h${window.heightDp.toInt()}dp-${if (window.widthDp > window.heightDp) "land" else "port"}")
        RuntimeEnvironment.setFontScale(fontScale)
        closings.clear()
        compose.mainClock.autoAdvance = false
        val heights = mutableListOf<Int>()
        val tops = mutableListOf<Float>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                        CompositionLocalProvider(LocalBoxloreWindowLayout provides window, LocalEchoMotion provides false) {
                            InAppMessageHost(card, "session-1", store, isSuppressed = { false }, onUnsavedEnding = {}, onAction = { _, _ -> true }, canOpen = { true })
                        }
                    }
                }
            }
            var barsSent = false
            repeat(count) {
                compose.mainClock.advanceTimeByFrame()
                scenario.onActivity {
                    val sheet = ShadowDialog.getLatestDialog()?.window?.decorView
                    if (!barsSent && sheet != null) {
                        ViewCompat.dispatchApplyWindowInsets(sheet, bars.toWindowInsets())
                        barsSent = true
                    }
                }
                val panel = panel()
                if (panel != null && panel.boundsInRoot.height > 0f) {
                    heights += panel.size.height
                    tops += panel.positionInRoot.y
                }
            }
            then()
        }
        return Frames(heights, tops)
    }

    @Test
    fun `a long poll and a long message open at one height and stay clear of the status bar, in every window and text size`() {
        val windows = with(BoxloreTestWindows) { listOf(PHONE_SMALL, PHONE, PHONE_LAND, COVER_475, SPLIT_HALF, W600_H900, UPRIGHT_BOOK, FOLD_TABLETOP, TABLET) }
        val cases = windows.map { it to 1f } + listOf(1f, 1.15f, 1.3f, 2f).map { phone to it } + (BoxloreTestWindows.W600_H900 to 1.3f)
        for ((window, fontScale) in cases) {
            for (card in listOf(poll, message)) {
                val name = "${card.title} at ${window.widthDp}x${window.heightDp}, text $fontScale"
                val frames = open(card, window, fontScale)
                assertTrue("$name opens", frames.heights.size > 20)
                assertEquals("$name keeps one height", 1, frames.heights.distinct().size)
                assertEquals("$name stays where it settled", 1, frames.tops.takeLast(10).distinct().size)
                assertTrue("$name is below the status bar: ${frames.tops.last()}", frames.tops.last() >= bars.statusTop)
                assertEquals("$name doesn't close by itself", emptyList<AnnouncementOutcome>(), closings)
            }
        }
    }

    /** How often [card] closes after [gesture], made [count] frames after it starts to open. */
    private fun touch(card: Announcement, count: Int = 50, gesture: TouchInjectionScope.() -> Unit): Int {
        var closed = 0
        open(card, phone, count = count) {
            compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).performTouchInput(gesture)
            // Frame by frame, so each one is laid out.
            repeat(60) {
                compose.mainClock.advanceTimeByFrame()
                panel()
            }
            closed = closings.size
        }
        return closed
    }

    @Test
    fun `a slow slip of the finger on a tall poll or message leaves it open, and a swipe down closes it once`() {
        for (card in listOf(poll, message)) {
            // Once open, at a few moments: a sheet that keeps moving reads the same slip differently at each.
            for (count in 40..49 step 3) {
                val slip = touch(card, count) {
                    down(Offset(width / 2f, height * 0.35f))
                    repeat(50) { moveBy(Offset(0f, 0.8f * px), delayMillis = 16) }
                    up()
                }
                assertEquals("${card.title} after a 40dp slip in 0.8 s, $count frames in", 0, slip)
            }
            assertEquals("${card.title} after a swipe down", 1, touch(card) { swipeDown(startY = height * 0.1f, endY = height * 0.9f, durationMillis = 200) })
        }
    }
}
