package cx.aswin.boxlore.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.center
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.WindowCompat
import cx.aswin.boxlore.core.designsystem.components.BOXLORE_SNACKBAR_TAG
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.SystemInsets
import cx.aswin.boxlore.core.testing.applyFakeSystemInsets
import cx.aswin.boxlore.core.testing.walkWindows
import cx.aswin.boxlore.feature.history.HISTORY_EMPTY_TAG
import cx.aswin.boxlore.feature.history.HISTORY_INSIGHTS_LOADING_TAG
import cx.aswin.boxlore.feature.history.HISTORY_TOP_BAR_TAG
import cx.aswin.boxlore.feature.history.HistoryTab
import cx.aswin.boxlore.feature.history.insights.INSIGHTS_HERO_TAG
import cx.aswin.boxlore.feature.history.insights.INSIGHTS_LIST_TAG
import cx.aswin.boxlore.feature.history.insights.LEFT_EPISODE_TAG
import cx.aswin.boxlore.feature.history.insights.MONTH_GRID_TAG
import cx.aswin.boxlore.feature.history.timeline.DAY_RAIL_TAG
import cx.aswin.boxlore.feature.history.timeline.TIMELINE_LIST_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Listening history's tabs, messages and pages across window sizes, with the boards' history. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1700dp-h1400dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HistoryTabsStateTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val history = HistoryHarness(compose)

    @Test fun `Insights keeps its scroll position when Timeline is opened and closed`() {
        history.window.value = cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout(400f, 890f)
        val vm = history.render(tab = HistoryTab.INSIGHTS)
        val list = compose.onNodeWithTag(INSIGHTS_LIST_TAG)
        list.performScrollToIndex(6)
        compose.waitForIdle()
        val scrolled = list.scroll()
        assertTrue(scrolled > 0f)

        history.select(HistoryTab.TIMELINE)
        history.select(HistoryTab.INSIGHTS)

        assertEquals(scrolled, compose.onNodeWithTag(INSIGHTS_LIST_TAG).scroll(), 1f)
        assertTrue(vm.selectedTab.value == HistoryTab.INSIGHTS)
    }

    @Test fun `Undo shows above the switcher at every size and brings the row back`() {
        val board = BoardHistory(empty = false)
        val vm = history.render(board)
        compose.mainClock.autoAdvance = false
        vm.removeHistoryItem("diginotar")
        frames()
        assertFalse("the removed row leaves the timeline", "episode_diginotar" in vm.timelineKeys())
        compose.walkWindows(
            history.window,
            BoxloreTestWindows.PHONE,
            BoxloreTestWindows.COVER_443,
            BoxloreTestWindows.COVER_475,
            BoxloreTestWindows.FOLD_FLAT,
            BoxloreTestWindows.COVER_443,
            BoxloreTestWindows.TABLET,
        ) { window ->
            frames()
            val message = snackbarCard()
            val switcher = history.switcher()
            assertTrue("$window: Undo ends at ${message.bottom}, the switcher starts at ${switcher.top}", message.bottom <= switcher.top)
            assertTrue("$window: Undo is inside the window", message.top >= 0f && message.bottom <= window.heightDp)
            if (window == BoxloreTestWindows.TABLET) {
                assertEquals(480f, message.width, 1f)
                assertEquals(window.widthDp / 2f, message.center.x, 1f)
            }
        }
        history.fontScale.value = 1.3f
        history.window.value = BoxloreTestWindows.COVER_475
        frames()
        assertTrue(snackbarCard().bottom <= history.switcher().top)

        compose.onNodeWithText("Undo").performClick()
        frames()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag(BOXLORE_SNACKBAR_TAG).assertDoesNotExist()
        assertEquals(listOf("diginotar"), board.restored)
        assertTrue("Undo puts the row back", "episode_diginotar" in vm.timelineKeys())
    }

    @Test fun `with no history both tabs show one empty page whose Explore button is always reachable`() {
        history.render(BoardHistory(empty = true), tab = HistoryTab.INSIGHTS)
        for (tab in listOf(HistoryTab.INSIGHTS, HistoryTab.TIMELINE)) {
            history.select(tab)
            compose.walkWindows(
                history.window,
                BoxloreTestWindows.COVER_443,
                BoxloreTestWindows.PHONE_LAND,
                BoxloreTestWindows.SPLIT_HALF,
                BoxloreTestWindows.COVER_475,
                BoxloreTestWindows.PHONE,
            ) { window ->
                compose.onNodeWithTag(HISTORY_EMPTY_TAG).assertExists()
                compose.onNodeWithTag(INSIGHTS_LIST_TAG).assertDoesNotExist()
                val explore = exploreAtEnd()
                assertTrue("$tab at $window: Explore sits under the switcher", explore.bounds().bottom <= history.switcher().top)
                assertEquals("$tab at $window: the selected tab changed", tab, history.viewModel.selectedTab.value)
            }
            // Large text on the cover still leaves Explore above the switcher.
            history.window.value = BoxloreTestWindows.COVER_475
            history.fontScale.value = 1.3f
            compose.waitForIdle()
            assertTrue(exploreAtEnd().bounds().bottom <= history.switcher().top)
            history.fontScale.value = 1f
            history.window.value = BoxloreTestWindows.PHONE
            compose.waitForIdle()
        }
        // On a phone the page fits: nothing to scroll.
        assertEquals(0f, emptyPage().maxScroll(), 0f)
        compose.onNodeWithText("Explore podcasts").performClick()
        assertEquals(1, history.explores.size)
    }

    @Test fun `the header fills the top of upright phones and is a card under the bar elsewhere`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(tab = HistoryTab.INSIGHTS)
        compose.walkWindows(
            history.window,
            BoxloreTestWindows.PHONE,
            BoxloreTestWindows.PHONE_LAND,
            BoxloreTestWindows.COVER_443,
            BoxloreTestWindows.SPLIT_HALF,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.TABLET,
            BoxloreTestWindows.PHONE,
        ) { window ->
            compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToIndex(0)
            compose.waitForIdle()
            val hero = compose.onNodeWithTag(INSIGHTS_HERO_TAG).bounds()
            val bar = compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds()
            assertEquals("$window: the bar keeps its height", 64f, bar.height, 0.5f)
            if (window.widthDp < 600f && window.heightDp >= 480f) {
                assertEquals("$window: the header starts at the window's top", 0f, hero.top, 0.5f)
                assertEquals("$window: the header runs edge to edge", window.widthDp, hero.width, 0.5f)
            } else {
                assertTrue("$window: the header (${hero.top}) starts under the bar (${bar.bottom})", hero.top >= bar.bottom)
                assertTrue("$window: the header stands in from the edge", hero.left >= 16f)
            }
            // Its title is said once: by the header, or by the bar.
            compose.onAllNodes(hasText("Listening history") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertCountEquals(1)
        }
        // A tabletop fold's lower half is short too, though the whole window isn't.
        history.window.value = BoxloreTestWindows.FOLD_TABLETOP
        history.pane.value = BoxloreLayoutBounds(0f, 336f, 932f, 650f)
        compose.waitForIdle()
        assertTrue(compose.onNodeWithTag(INSIGHTS_HERO_TAG).bounds().top >= compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds().bottom)
        assertEquals(HistoryTab.INSIGHTS, history.viewModel.selectedTab.value)
    }

    @Test fun `the bar says the title once the header's own has gone under it`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(tab = HistoryTab.INSIGHTS)
        val inBar = hasText("Listening history") and hasAnyAncestor(hasTestTag(HISTORY_TOP_BAR_TAG))
        compose.onNode(inBar).assertDoesNotExist()

        compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToKey("month")
        frames()
        compose.onNode(inBar).assertExists()

        compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToIndex(0)
        frames()
        compose.onNode(inBar).assertDoesNotExist()
    }

    @Test fun `in short windows the empty page shows Explore above the switcher without scrolling`() {
        history.window.value = BoxloreTestWindows.PHONE_LAND
        history.render(BoardHistory(empty = true), tab = HistoryTab.INSIGHTS)
        compose.walkWindows(history.window, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.COVER_LAND) { window ->
            for (tab in listOf(HistoryTab.INSIGHTS, HistoryTab.TIMELINE)) {
                history.select(tab)
                frames()
                val explore = compose.onNodeWithText("Explore podcasts").bounds()
                assertTrue("$tab at $window: Explore ends at ${explore.bottom}, the switcher starts at ${history.switcher().top}", explore.bottom <= history.switcher().top)
            }
        }
    }

    @Test fun `the header, bar and switcher are in place while the tab loads`() {
        val board = BoardHistory(empty = false, loading = true)
        history.window.value = BoxloreTestWindows.PHONE
        history.render(board, tab = HistoryTab.INSIGHTS, waitForTab = false)
        frames()
        // Loading shows the tab's skeleton under the header, with the switcher where it stays once the tab loads.
        compose.onNodeWithTag(HISTORY_INSIGHTS_LOADING_TAG).assertExists()
        val switcher = history.switcher().top
        val bar = compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds()
        board.finishLoading()
        history.select(HistoryTab.INSIGHTS)
        frames()
        assertEquals(bar, compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds())
        assertEquals(switcher, history.switcher().top, 0.5f)
    }

    @Test fun `on a sideways phone row menus and the switcher clear the cutout and side buttons`() {
        history.window.value = BoxloreTestWindows.PHONE_LAND
        history.render()
        WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
        compose.runOnUiThread { applyFakeSystemInsets(compose.activity, SystemInsets.SIDEWAYS_3_BUTTON) }
        compose.waitForIdle()
        val width = BoxloreTestWindows.PHONE_LAND.widthDp
        val rowMore = hasContentDescription("More options for", substring = true)
        compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(rowMore)
        val more = compose.onAllNodes(rowMore).onFirst().bounds()
        assertTrue("A row's More button ends at ${more.right}", more.right <= width - 48f)
        val switcher = history.switcher()
        assertTrue(switcher.left >= 32f && switcher.right <= width - 48f)
        assertEquals((32f + width - 48f) / 2f, switcher.center.x, 1f)
    }

    @Test fun `large tablets show Insights in two columns and the listener keeps their card`() {
        history.window.value = BoxloreTestWindows.COVER_443
        history.render(tab = HistoryTab.INSIGHTS)
        compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToKey("month")
        compose.walkWindows(history.window, BoxloreTestWindows.DESKTOP, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.DESKTOP, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.COVER_443) { window ->
            compose.waitForIdle()
            assertMonthInView(window)
        }
        // The window changes while Timeline is open: back on Insights, the same card is there.
        history.window.value = BoxloreTestWindows.DESKTOP
        compose.waitForIdle()
        history.select(HistoryTab.TIMELINE)
        history.window.value = BoxloreTestWindows.COVER_443
        compose.waitForIdle()
        history.select(HistoryTab.INSIGHTS)
        frames()
        assertMonthInView(BoxloreTestWindows.COVER_443)
        assertEquals(HistoryTab.INSIGHTS, history.viewModel.selectedTab.value)
    }

    @Test fun `the totals stand beside the header on large tablets and under it elsewhere`() {
        history.window.value = BoxloreTestWindows.DESKTOP
        history.render(tab = HistoryTab.INSIGHTS)
        compose.walkWindows(history.window, BoxloreTestWindows.DESKTOP, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.DESKTOP, BoxloreTestWindows.PHONE) { window ->
            compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToIndex(0)
            compose.waitForIdle()
            val hero = compose.onNodeWithTag(INSIGHTS_HERO_TAG).bounds()
            compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToKey("totals")
            val totals = compose.onNode(hasText("You listened for", substring = true)).fetchSemanticsNode().boundsInRoot
            if (window == BoxloreTestWindows.DESKTOP) assertTrue("$window: $totals beside $hero", totals.left > hero.right) else assertTrue("$window: $totals under $hero", totals.left < hero.right)
        }
    }

    @Test fun `with little listening timed, the header stays at its top as the window changes`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(port = BoardHistory(empty = false, timedDays = 2), tab = HistoryTab.INSIGHTS)
        compose.walkWindows(history.window, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.PHONE, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.PHONE) { window ->
            compose.waitForIdle()
            val list = compose.onNodeWithTag(INSIGHTS_LIST_TAG).fetchSemanticsNode()
            assertEquals("$window", 0f, list.config[SemanticsProperties.VerticalScrollAxisRange].value(), 0.5f)
        }
    }

    @Test fun `dragging the scroller brings a day to the bar's edge, not under it`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(port = BoardHistory(empty = false, olderDays = 25), tab = HistoryTab.TIMELINE)
        compose.walkWindows(history.window, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.PHONE) { window ->
            compose.mainClock.autoAdvance = false
            compose.onNodeWithTag(TIMELINE_LIST_TAG).performTouchInput { swipe(center, center - Offset(0f, 300f), durationMillis = 200) }
            compose.mainClock.advanceTimeBy(500)
            val thumb = compose.onNode(hasContentDescription("Scroll through your history"))
            thumb.performTouchInput { down(center) }
            // Each step brings another entry to the top: a month's name at some, a day at others.
            val days = (1..8).flatMap {
                thumb.performTouchInput { moveBy(Offset(0f, 20f)) }
                compose.mainClock.advanceTimeBy(50)
                compose.onAllNodesWithTag(DAY_RAIL_TAG).fetchSemanticsNodes().map { day -> day.positionInRoot.y }
            }
            val bar = compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds().bottom
            thumb.performTouchInput { up() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertTrue("$window: a day starts at the bar's edge ($bar): $days", days.any { it - bar in -1f..1f })
        }
    }

    @Test fun `a card scrolled partway keeps its place inside it across the column change and back`() {
        val oneColumn = cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout(800f, 640f)
        val twoColumns = cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout(1_100f, 640f)
        history.window.value = oneColumn
        history.render(tab = HistoryTab.INSIGHTS)
        val list = compose.onNodeWithTag(INSIGHTS_LIST_TAG)
        list.performScrollToKey("totals")
        // A slow drag, so the list stops where the finger does: partway into the card.
        list.performTouchInput { swipe(center, center - Offset(0f, 120f), durationMillis = 2_000) }
        compose.waitForIdle()
        fun titleAt() = compose.onNode(hasText("You listened for", substring = true)).fetchSemanticsNode().positionInRoot.y
        val start = titleAt()
        compose.walkWindows(history.window, twoColumns, oneColumn) { window ->
            compose.waitForIdle()
            assertEquals("$window keeps the place inside the card", start, titleAt(), 12f)
        }
    }

    /** The month's headline is just under the bar; in two columns it may start lower, beside the end of another card. */
    private fun assertMonthInView(window: cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout) {
        val bar = compose.onNodeWithTag(HISTORY_TOP_BAR_TAG).bounds().bottom
        val month = compose.onNode(hasText("The 28th was your big day")).bounds()
        assertTrue("$window: the month starts at ${month.top}, the bar ends at $bar", month.top - bar in 0f..(if (window == BoxloreTestWindows.DESKTOP) 240f else 80f))
    }

    @Test fun `the month's days stop growing on big screens and fill phones`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(tab = HistoryTab.INSIGHTS)
        compose.walkWindows(history.window, BoxloreTestWindows.PHONE, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE) { window ->
            compose.onNodeWithTag(INSIGHTS_LIST_TAG).performScrollToKey("month")
            val grid = compose.onNodeWithTag(MONTH_GRID_TAG).bounds().width
            if (window == BoxloreTestWindows.PHONE) assertTrue("$window grid is $grid wide", grid > window.widthDp - 80f) else assertTrue("$window grid is $grid wide", grid <= 480.5f)
        }
    }

    @Test fun `days, bars and what was left hanging open their pages`() {
        history.window.value = BoxloreTestWindows.PHONE
        history.render(tab = HistoryTab.INSIGHTS)
        val list = compose.onNodeWithTag(INSIGHTS_LIST_TAG)
        list.performScrollToKey("left_hanging")
        compose.onAllNodesWithTag(LEFT_EPISODE_TAG).onFirst().performClick()
        assertEquals(1, history.opens.size)
        compose.onAllNodes(hasContentDescription("Resume", substring = true)).onFirst().performClick()
        assertEquals(1, history.plays.size)

        list.performScrollToKey("month")
        compose.onNode(hasContentDescription("Oct 28", substring = true)).performClick()
        compose.waitForIdle()
        assertEquals(HistoryTab.TIMELINE, history.viewModel.selectedTab.value)
    }

    /** The snackbar's card: Material pads it 12dp inside the tagged node. */
    private fun snackbarCard() = compose.onNodeWithTag(BOXLORE_SNACKBAR_TAG).bounds().deflate(12f)

    private fun emptyPage() = compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag(HISTORY_EMPTY_TAG)))

    /** Explore after scrolling the empty page as far as it goes, as a listener would. */
    private fun exploreAtEnd(): SemanticsNodeInteraction {
        emptyPage().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
        compose.waitForIdle()
        return compose.onNodeWithText("Explore podcasts")
    }

    private fun cx.aswin.boxlore.feature.history.HistoryViewModel.timelineKeys(): List<String> =
        (timelineState.value as? cx.aswin.boxlore.feature.history.TimelineUiState.Ready)?.entries.orEmpty().map { it.key }

    private fun frames() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
            compose.waitForIdle()
        }
    }

    private fun SemanticsNodeInteraction.maxScroll(): Float = fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f

    private fun SemanticsNodeInteraction.scroll(): Float = fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: 0f
}
