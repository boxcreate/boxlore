package cx.aswin.boxlore.core.designsystem.component

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pages inside one screen slide as the app's own do, and keep their state only while they wait beneath another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w800dp-h800dp-mdpi")
class SlidingPagesTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var page by mutableStateOf("hub")
    private var overlay by mutableStateOf<String?>(null)
    private val clicks = mutableMapOf<String, (Int) -> Unit>()

    @Test
    fun `a swipe back between pages follows the finger, then opens the page it showed`() {
        pages()
        open("sound")
        swipeTo(0.4f)
        assertEquals(0.4f * WIDTH, left("sound")!!, 1f)
        assertEquals(-0.15f * WIDTH, left("hub")!!, 1f)
        dispatcher { dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals("sound", page)
        assertEquals(0f, left("sound"))
        assertEquals(null, left("hub"))

        swipeTo(0.6f)
        dispatcher { onBackPressed() }
        composeRule.waitForIdle()
        assertEquals("hub", page)
        assertEquals(0f, left("hub"))
        assertEquals(null, left("sound"))
    }

    @Test
    fun `a page opened while a cancelled swipe is still returning is the one that shows`() {
        pages()
        open("sound")
        swipeTo(0.6f)
        composeRule.mainClock.autoAdvance = false
        dispatcher { dispatchOnBackCancelled() }
        composeRule.mainClock.advanceTimeBy(64)
        composeRule.runOnUiThread { page = "theme" }
        composeRule.mainClock.advanceTimeBy(64)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0f, left("theme"))
        assertEquals(listOf(null, null), listOf(left("sound"), left("hub")))
        // And the next swipe back still follows the finger.
        swipeTo(0.4f)
        assertEquals(0.4f * WIDTH, left("theme")!!, 1f)
    }

    @Test
    fun `a page keeps its state beneath another and starts afresh once Back left it`() {
        pages()
        count("hub", 3)
        open("sound")
        count("sound", 5)
        dispatcher { onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub").assertTextEquals("3")
        open("sound")
        composeRule.onNodeWithTag("sound").assertTextEquals("0")
    }

    @Test
    fun `an overlay follows the finger over a screen that stays, and leaves once closed`() {
        composeRule.setContent {
            Box(Modifier.requiredSize(WIDTH.dp, 700.dp)) {
                val state = rememberPageOverlay(overlay)
                Box(Modifier.fillMaxSize().then(state.beneath()).testTag("screen"))
                PageOverlay(state, onBack = { overlay = null }) { Box(Modifier.fillMaxSize().testTag(it)) }
            }
        }
        composeRule.runOnIdle { overlay = "folder" }
        composeRule.waitForIdle()
        assertEquals(0f, left("folder"))
        swipeTo(0.5f)
        assertEquals(0.5f * WIDTH, left("folder")!!, 1f)
        assertEquals(-0.125f * WIDTH, left("screen")!!, 1f)
        dispatcher { dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(0f, left("folder"))
        dispatcher { onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(null, overlay)
        assertEquals(null, left("folder"))
        assertEquals(0f, left("screen"))
    }

    @Test
    fun `the page the app opened to follows the finger and comes to rest after Back`() {
        var backs = 0
        composeRule.setContent {
            Box(Modifier.requiredSize(WIDTH.dp, 700.dp)) {
                PredictiveBackWrapper(enabled = true, onBack = { backs++ }) { Box(Modifier.fillMaxSize().testTag("landing")) }
            }
        }
        swipeTo(0.5f)
        assertEquals(0.5f * WIDTH, left("landing")!!, 1f)
        dispatcher { onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, backs)
        assertEquals(0f, left("landing"))
    }

    @Test
    fun `letting go never jumps or turns back`() {
        listOf(0.05f, 0.4f, 0.95f).forEach { released ->
            val steps = (0..20).map { PageSlide.settle(released + (1f - released) * it / 20f, released) }
            assertEquals(released, steps.first(), 0.001f)
            assertEquals(1f, steps.last(), 0.001f)
            assertTrue("$steps", steps.zipWithNext().all { (before, after) -> after >= before })
        }
        assertEquals("under the finger, nothing is added", 0.3f, PageSlide.settle(0.3f, releasedAt = null), 0f)
    }

    private fun pages() = composeRule.setContent {
        Box(Modifier.requiredSize(WIDTH.dp, 700.dp)) {
            SlidingPages(page, backTo = "hub".takeIf { page != "hub" }, onBack = { page = "hub" }, move = { _, to -> if (to == "hub") PageMove.BACK else PageMove.OPEN }) { shown ->
                var count by rememberSaveable { mutableIntStateOf(0) }
                clicks[shown] = { count = it }
                Text("$count", Modifier.fillMaxSize().testTag(shown))
            }
        }
    }

    private fun open(name: String) {
        composeRule.runOnIdle { page = name }
        composeRule.waitForIdle()
    }

    private fun count(name: String, value: Int) {
        composeRule.runOnIdle { clicks.getValue(name)(value) }
        composeRule.waitForIdle()
    }

    private fun swipeTo(progress: Float) {
        dispatcher { dispatchOnBackStarted(backEvent(0f)) }
        composeRule.waitForIdle()
        dispatcher { dispatchOnBackProgressed(backEvent(progress)) }
        composeRule.waitForIdle()
    }

    private fun backEvent(progress: Float) = BackEventCompat(0f, 400f, progress, BackEventCompat.EDGE_LEFT)

    private fun dispatcher(action: OnBackPressedDispatcher.() -> Unit) = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.action() }

    private fun left(tag: String): Float? = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()?.positionInRoot?.x

    private companion object {
        const val WIDTH = 400f
    }
}
