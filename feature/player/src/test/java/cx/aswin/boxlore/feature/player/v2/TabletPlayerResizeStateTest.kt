package cx.aswin.boxlore.feature.player.v2

import android.app.Application
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import cx.aswin.boxlore.core.catalog.TranscriptSegment
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** One full player while its window turns, folds and shrinks: what was read stays on screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletPlayerResizeStateTest {
    @get:Rule val fixture = PhoneGoldenRule(PhoneGoldenConfiguration(1_280, 1_280, false))

    @Test
    fun `rotating a tablet keeps the Up next tab and how far its list is scrolled`() {
        val window = mutableStateOf(BoxloreTestWindows.TABLET_PORTRAIT)
        fixture.renderPlayerInWindow(window, queueSize = 30)
        fixture.compose.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(20)
        fixture.settlePlayer()
        fixture.compose.onNodeWithText("Queued 21").assertExists()
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.TABLET).forEach { layout ->
            fixture.compose.runOnIdle { window.value = layout }
            fixture.settlePlayer()
            fixture.compose.onNodeWithText("Up next").assertIsSelected()
            fixture.compose.onNodeWithText("Queued 21").assertExists()
        }
    }

    private val phone = BoxloreWindowLayout(412f, 892f)
    private val shortPhone = BoxloreWindowLayout(412f, 400f)
    private val store = PlayerPresentationStore(tabletUsed = true)

    /** Scrolls to [line] in the first window, then finds it in each of the [next] ones. */
    private fun keepsItsPlace(line: String, index: Int, window: MutableState<BoxloreWindowLayout>, vararg next: BoxloreWindowLayout) {
        fixture.compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        fixture.settlePlayer()
        next.forEach { layout ->
            fixture.compose.runOnIdle { window.value = layout }
            fixture.settlePlayer()
            fixture.settlePlayer()
            fixture.compose.onNodeWithText(line).assertIsDisplayed()
        }
    }

    @Test
    fun `Stack's open queue keeps its place on a tablet, on a sheet and back in the page`() {
        val window = mutableStateOf(phone)
        fixture.renderPlayerInWindow(window, queueSize = 60, store = store, style = FullPlayerStyle.STACK)
        fixture.compose.runOnIdle { store.ui.stackQueueOpen = true }
        fixture.settlePlayer()
        keepsItsPlace("Queued 25", index = 25, window, BoxloreTestWindows.TABLET_PORTRAIT, phone, shortPhone, phone, BoxloreTestWindows.TABLET, shortPhone)
        fixture.compose.runOnIdle { store.ui.showQueueSheet = false }
        fixture.settlePlayer()
        fixture.compose.runOnIdle { store.ui.showQueueSheet = true }
        fixture.settlePlayer()
        // On the page, and again at the top of the sheet over it.
        fixture.compose.onAllNodesWithText("Queued 1").assertCountEquals(2)
    }

    @Test
    fun `a queue that fits whole on a tablet or a sheet still goes back to its place`() {
        val small = BoxloreWindowLayout(412f, 600f)
        val window = mutableStateOf(small)
        fixture.renderPlayerInWindow(window, queueSize = 5, store = store, style = FullPlayerStyle.STACK)
        fixture.compose.runOnIdle { store.ui.stackQueueOpen = true }
        fixture.settlePlayer()
        fixture.compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        fixture.settlePlayer()
        fun spot() = fixture.compose.onNodeWithText("Queued 3").getUnclippedBoundsInRoot().top
        val scrolledTo = spot()
        listOf(BoxloreTestWindows.TABLET_PORTRAIT, shortPhone).forEach { roomier ->
            listOf(roomier, small).forEach { layout ->
                fixture.compose.runOnIdle { window.value = layout }
                fixture.settlePlayer()
                fixture.settlePlayer()
            }
            assertEquals("$roomier", scrolledTo, spot())
        }
        fixture.compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        fixture.settlePlayer()
        assertNotEquals(scrolledTo, spot())
    }

    @Test
    fun `Headline's transcript keeps its place on a tablet and back`() {
        val window = mutableStateOf(phone)
        val lines = List(80) { TranscriptSegment(it * 1_000L, it * 1_000L + 900L, "Spoken line ${it + 1}") }
        fixture.renderPlayerInWindow(window, store = store, style = FullPlayerStyle.HEADLINE, transcript = lines)
        fixture.compose.runOnIdle {
            store.ui.isSyncEnabled = false
            store.ui.showInlineTranscript = true
        }
        fixture.settlePlayer()
        keepsItsPlace("Spoken line 41", index = 40, window, BoxloreTestWindows.TABLET_PORTRAIT, phone, BoxloreTestWindows.TABLET, phone)
    }
}
