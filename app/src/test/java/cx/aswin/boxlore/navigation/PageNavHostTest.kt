package cx.aswin.boxlore.navigation

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import cx.aswin.boxlore.core.designsystem.component.PageMove
import cx.aswin.boxlore.core.designsystem.component.PageSlide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which way every page slides, and that a back swipe moves it with the finger. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1000dp-mdpi")
class PageNavHostTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var navController: NavHostController
    private val size = mutableStateOf(DpSize(400.dp, 800.dp))

    @Test
    fun `whatever opens comes from the right and goes back the way it came`() {
        render()
        // Each of these used to come in from the left, or leave the way it hadn't come.
        listOf(
            "home" to "settings",
            "library" to "library/subscriptions",
            "library/history" to "episode/1",
            "episode/1" to "podcast/1",
            "podcast/1" to "podcast/2",
            "learn" to "learn/history",
            "library/history" to ExploreTabRoutePattern,
        ).forEach { (from, to) ->
            reset(from)
            midway({ navigate(to) }) {
                assertTrue("$to opens from the right: ${left(to)}", left(to)!! > 0f)
                assertTrue("$from moves aside only a little: ${left(from)}", left(from)!! in -0.25f * width..-1f)
            }
            midway({ popBackStack() }) {
                assertTrue("$to leaves to the right: ${left(to)}", left(to)!! > 0f)
                assertTrue("$from comes back from beneath: ${left(from)}", left(from)!! in -0.25f * width..-1f)
            }
            assertEquals(0f, left(from))
        }
    }

    @Test
    fun `tabs slide side by side in the order of the bar`() {
        render()
        midway({ navigateBottomNavTab("library", activeTab = "home") }) { assertSideBySide(leaving = "home", entering = "library", toTheRight = true) }
        midway({ navigateBottomNavTab("explore", activeTab = "library") }) { assertSideBySide(leaving = "library", entering = ExploreTabRoutePattern, toTheRight = false) }
        midway({ navigateBottomNavTab("home", activeTab = "explore") }) { assertSideBySide(leaving = ExploreTabRoutePattern, entering = "home", toTheRight = false) }
        // From a show opened over Home, Library is still to the right.
        midway({ navigate("podcast/1") }) {}
        midway({ navigateBottomNavTab("library", activeTab = "home") }) { assertSideBySide(leaving = "podcast/1", entering = "library", toTheRight = true) }
    }

    @Test
    fun `a back swipe moves the page with the finger, at any window size and after a resize`() {
        render()
        reset("library", then = "podcast/1")
        swipeTo(0.5f)
        assertEquals("under the finger", 0.5f * width, left("podcast/1")!!, 1f)
        assertEquals("half uncovered", -0.125f * width, left("library")!!, 1f)
        size.value = DpSize(900.dp, 700.dp)
        composeRule.waitForIdle()
        assertEquals("still half way in a wider window", 0.5f * width, left("podcast/1")!!, 1f)

        composeRule.mainClock.autoAdvance = false
        dispatcher { onBackPressed() }
        val seen = generateSequence { composeRule.mainClock.advanceTimeByFrame().let { left("podcast/1") } }.takeWhile { it < 0.99f * width }.take(60).toList()
        assertTrue("carries on from the finger: $seen", seen.first() >= 0.5f * width - 1f)
        assertTrue("and never turns back: $seen", seen.zipWithNext().all { (before, after) -> after >= before })
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals("library", navController.currentDestination?.route)
        assertEquals(0f, left("library"))
        assertEquals(null, left("podcast/1"))
    }

    @Test
    fun `a swipe called off puts both pages back`() {
        render()
        reset("library", then = "podcast/1")
        swipeTo(0.7f)
        dispatcher { dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals("podcast/1", navController.currentDestination?.route)
        assertEquals(0f, left("podcast/1"))
        assertEquals(null, left("library"))
        midway({ popBackStack() }) { assertTrue("a button still slides after it", left("podcast/1")!! > 0f) }
    }

    @Test
    fun `a page that opens in place is there at once and still slides away`() {
        render()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { navController.navigate("in_place") }
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        assertEquals(0f, left("in_place"))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        midway({ popBackStack() }) { assertTrue(left("in_place")!! > 0f) }
    }

    @Test
    fun `the page the app opened to gives way to Home like a tab`() {
        val library = PagePlace("library", isTab = false)
        assertEquals(PageMove.PREVIOUS, pageMove(library, PagePlace("home", isTab = true), goingBack = false, fromStays = false))
    }

    @Test
    fun `going back before a page has finished opening turns it round from where it is`() {
        render()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { navController.navigate("podcast/1") }
        composeRule.mainClock.advanceTimeBy(PageSlide.DURATION_MILLIS / 4L)
        val partWay = left("podcast/1")!!
        assertTrue("part way in: $partWay", partWay in 1f..width - 1f)
        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("no jump", partWay, left("podcast/1")!!, 0.2f * width)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0f, left("home"))
        assertEquals(null, left("podcast/1"))
    }

    private val width get() = size.value.width.value

    private fun render() {
        composeRule.setContent {
            Box(Modifier.requiredSize(size.value)) {
                navController = rememberNavController()
                PageNavHost(navController, startDestination = "home") {
                    PAGES.forEach { route -> page(route) { Box(Modifier.fillMaxSize().testTag(route)) } }
                    page("in_place", opensInPlace = { true }) { Box(Modifier.fillMaxSize().testTag("in_place")) }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun reset(route: String, then: String? = null) {
        composeRule.runOnUiThread {
            navController.popBackStack("home", inclusive = false)
            if (route != "home") navController.navigate(route)
            then?.let { navController.navigate(it) }
        }
        composeRule.waitForIdle()
    }

    /** Runs [go], checks its pages part way with [check], then lets them finish. */
    private fun midway(go: NavHostController.() -> Unit, check: () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { navController.go() }
        composeRule.mainClock.advanceTimeBy(PageSlide.DURATION_MILLIS / 4L)
        check()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    private fun assertSideBySide(leaving: String, entering: String, toTheRight: Boolean) {
        val gap = left(entering)!! - left(leaving)!!
        assertEquals("$leaving to $entering", if (toTheRight) width else -width, gap, 1f)
    }

    private fun swipeTo(progress: Float) {
        dispatcher { dispatchOnBackStarted(backEvent(0f)) }
        composeRule.waitForIdle()
        dispatcher { dispatchOnBackProgressed(backEvent(progress)) }
        composeRule.waitForIdle()
    }

    private fun backEvent(progress: Float) = BackEventCompat(0f, 400f, progress, BackEventCompat.EDGE_LEFT)

    private fun dispatcher(action: OnBackPressedDispatcher.() -> Unit) = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.action() }

    /** Where the page's left edge is, from the window's; null when it isn't composed. */
    private fun left(tag: String): Float? = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()?.positionInRoot?.x

    private companion object {
        val PAGES = listOf(
            "home", ExploreTabRoutePattern, "library", "learn", "learn/history", "library/subscriptions", "library/history",
            "settings", "podcast/1", "podcast/2", "episode/1",
        )
    }
}
