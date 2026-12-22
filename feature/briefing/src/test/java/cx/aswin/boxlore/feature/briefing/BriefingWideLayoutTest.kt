package cx.aswin.boxlore.feature.briefing

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.Briefing
import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.SystemInsets
import cx.aswin.boxlore.core.testing.applyFakeSystemInsets
import cx.aswin.boxlore.core.testing.walkWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Brief across windows: two panes where they fit, one column elsewhere, with the same open story throughout. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1700dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BriefingWideLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val window: MutableState<BoxloreWindowLayout> = mutableStateOf(BoxloreTestWindows.PHONE)
    private val pane: MutableState<BoxloreLayoutBounds?> = mutableStateOf(null)
    private val state: MutableState<BriefingUiState> = mutableStateOf(edition())
    private val plays = mutableListOf<Long?>()

    private fun render() {
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalBoxlorePaneBounds provides pane.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.requiredSize(window.value.widthDp.dp, window.value.heightDp.dp)) {
                        BriefingScreen(state.value, {}, {}, { _, position -> plays += position }, {}, {}, {})
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun `the layout follows the pane's size`() {
        val column = listOf(Triple(412f, 915f, false), Triple(475f, 695f, false), Triple(412f, 450f, true), Triple(599f, 479f, true), Triple(600f, 480f, false), Triple(700f, 500f, false), Triple(750f, 832f, false), Triple(800f, 1_280f, false), Triple(839f, 900f, false))
        val twoPane = listOf(Triple(695f, 475f, true), Triple(915f, 412f, true), Triple(932f, 314f, true), Triple(764f + 40f, 600f, false), Triple(841f, 900f, false), Triple(932f, 650f, false), Triple(1_280f, 800f, false))
        column.forEach { (width, height, short) -> assertEquals("$width by $height", BriefingLayoutMode.Column, BriefingLayoutMode.of(width, height, short)) }
        twoPane.forEach { (width, height, short) -> assertEquals("$width by $height", BriefingLayoutMode.TwoPane, BriefingLayoutMode.of(width, height, short)) }
        assertTrue(briefingStoryListRoom(804f) >= BRIEFING_STORY_LIST_MIN_DP)
    }

    @Test fun `a landscape tablet shows the edition beside every story`() {
        window.value = BoxloreTestWindows.TABLET
        render()
        val start = bounds(BRIEFING_START_PANE_TAG)
        assertTrue("start pane is ${start.width} wide", start.width in BRIEFING_START_PANE_MIN_DP..BRIEFING_START_PANE_MAX_DP)
        val list = bounds(BRIEFING_STORY_LIST_TAG)
        assertTrue("the stories are ${list.width} wide", list.width in BRIEFING_STORY_LIST_MIN_DP..BRIEFING_STORY_LIST_MAX_DP + 0.5f)
        // Preferences stands on the cover's side, so no story passes under it.
        assertTrue(compose.onNodeWithContentDescription("Brief preferences").fetchSemanticsNode().boundsInRoot.right <= list.left)
        assertEquals(6, compose.onAllNodesWithTag(BRIEFING_STORY_TAG).fetchSemanticsNodes().size)
        compose.onNodeWithText("Listen to the Brief").assertIsDisplayed()
    }

    @Test fun `held like a book, neither pane crosses the hinge`() {
        window.value = BoxloreTestWindows.FOLD_BOOK
        render()
        val frame = bounds("briefing_reading_frame")
        val start = bounds(BRIEFING_START_PANE_TAG)
        val list = bounds(BRIEFING_STORY_LIST_TAG)
        assertTrue("start pane ends at ${start.right - frame.left}", start.right - frame.left <= 456f + 0.5f)
        assertTrue("stories start at ${list.left - frame.left}", list.left - frame.left >= 477f - 0.5f)
    }

    @Test fun `the page ends above a 3-button navigation bar`() {
        render()
        WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
        for ((size, scroller) in listOf(BoxloreTestWindows.TABLET_PORTRAIT to "briefingArticle", BoxloreTestWindows.PHONE to "briefingArticle", BoxloreTestWindows.PHONE_LAND to BRIEFING_STORY_LIST_TAG)) {
            window.value = size
            compose.waitForIdle()
            // Sent after the window has settled, as the system would.
            compose.runOnUiThread { applyFakeSystemInsets(compose.activity, SystemInsets(statusTop = 24, navBottom = 48)) }
            compose.waitForIdle()
            compose.onNodeWithTag(scroller).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
            compose.waitForIdle()
            val last = compose.onNodeWithText("Report an issue").fetchSemanticsNode().boundsInRoot
            assertTrue("$size: the page ends ${bounds("briefing_reading_frame").bottom - last.bottom} above the window's bottom", last.bottom <= bounds("briefing_reading_frame").bottom - 48f)
        }
    }

    @Test fun `playback moving on opens the next story, and leaves Listen in view until the listener scrolls to the stories`() {
        state.value = edition().copy(isPlaying = true, currentPosition = 1_000)
        render()
        state.value = edition().copy(isPlaying = true, currentPosition = 4 * 75_000L + 1_000)
        compose.waitForIdle()
        assertEquals(4, openStory())
        compose.onNodeWithText("Pause").assertIsDisplayed()
    }

    @Test fun `in two panes playback moving on brings its story into view`() {
        window.value = BoxloreTestWindows.PHONE_LAND
        state.value = edition().copy(isPlaying = true, currentPosition = 1_000)
        render()
        compose.onNodeWithTag(BRIEFING_STORY_LIST_TAG).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 30f) }
        state.value = edition().copy(isPlaying = true, currentPosition = 5 * 75_000L + 1_000)
        // Someone who just scrolled is left alone for a few seconds.
        compose.waitUntil(LISTENER_SCROLL_HOLD_MS * 3) {
            compose.mainClock.advanceTimeBy(250)
            openStory() == 5
        }
        compose.waitForIdle()
        story(6).assertIsDisplayed()
    }

    @Test fun `a layout change while the listener is left alone still brings the next story into view`() {
        window.value = BoxloreTestWindows.PHONE_LAND
        state.value = edition().copy(isPlaying = true, currentPosition = 1_000)
        render()
        compose.onNodeWithTag(BRIEFING_STORY_LIST_TAG).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 30f) }
        state.value = edition().copy(isPlaying = true, currentPosition = 5 * 75_000L + 1_000)
        compose.waitForIdle()
        window.value = BoxloreTestWindows.GATE_599x479
        compose.waitUntil(LISTENER_SCROLL_HOLD_MS * 3) {
            compose.mainClock.advanceTimeBy(250)
            openStory() == 5
        }
        compose.waitForIdle()
        story(6).assertIsDisplayed()
    }

    @Test fun `with every story closed, the stories in view stay in view through a layout change`() {
        window.value = BoxloreTestWindows.PHONE_LAND
        render()
        story(1).performClick()
        compose.onNodeWithTag(BRIEFING_STORY_LIST_TAG).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
        compose.waitForIdle()
        compose.walkWindows(window, BoxloreTestWindows.GATE_599x479, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.GATE_599x479) { size ->
            compose.waitForIdle()
            assertEquals("$size: no story opened", null, openStory())
            story(4).assertIsDisplayed()
        }
    }

    @Test fun `another edition opens at its first story`() {
        render()
        story(3).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(2, openStory())
        state.value = edition().copy(briefing = edition().briefing.copy(region = "us", date = "2026-10-31"), selectedRegion = "us")
        compose.waitForIdle()
        assertEquals(0, openStory())
    }

    @Test fun `the open story stays open and in view through turning, folding and resizing`() {
        render()
        story(4).performScrollTo().performClick()
        compose.walkWindows(
            window,
            BoxloreTestWindows.TABLET,
            BoxloreTestWindows.TABLET_PORTRAIT,
            BoxloreTestWindows.PHONE,
            BoxloreTestWindows.PHONE_LAND,
            BoxloreTestWindows.PHONE,
            BoxloreTestWindows.W839,
            BoxloreTestWindows.W841,
            BoxloreTestWindows.GATE_599x479,
            BoxloreTestWindows.GATE_600x480,
            BoxloreTestWindows.GATE_599x479,
            BoxloreTestWindows.FOLD_FLAT,
            BoxloreTestWindows.PHONE,
        ) { size ->
            compose.waitForIdle()
            assertEquals("$size: the open story", 3, openStory())
            story(4).assertIsDisplayed()
        }
        assertTrue("No playback started", plays.isEmpty())
    }

    @Test fun `the blue page keeps white status icons in every layout`() {
        render()
        compose.walkWindows(window, BoxloreTestWindows.TABLET, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.PHONE) { size -> assertFalse("$size", lightStatusBars()) }
        state.value = BriefingUiState.Error("Couldn’t load this edition. Check your connection and try again.", "global")
        compose.waitForIdle()
        assertFalse(lightStatusBars())
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun story(number: Int) = compose.onNode(hasTestTag(BRIEFING_STORY_TAG) and hasText("Story title $number"))

    /** The one story that offers to close, by index, or null when all are closed. */
    private fun openStory(): Int? {
        val open = compose.onAllNodesWithTag(BRIEFING_STORY_TAG).fetchSemanticsNodes().withIndex().filter { (_, node) -> node.config.contains(SemanticsActions.Collapse) }
        assertTrue("One story open at a time", open.size <= 1)
        return open.firstOrNull()?.index
    }

    private fun lightStatusBars(): Boolean = compose.runOnIdle {
        WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView).isAppearanceLightStatusBars
    }

    private companion object {
        fun edition() = BriefingUiState.Success(
            briefing = Briefing(
                date = "2026-10-30",
                region = "global",
                title = "Energy markets, digital policy and the week ahead",
                script = (1..6).joinToString("\n\n") { "Story $it’s reporting in full, with enough words to fill a few lines of the card." },
                audioUrl = "https://example.invalid/audio",
                coverUrl = "",
            ),
            selectedRegion = "global",
            duration = 480_000,
            chapters = (0 until 6).map { Chapter(it * 75.0, "Story title ${it + 1}") },
        )
    }
}
