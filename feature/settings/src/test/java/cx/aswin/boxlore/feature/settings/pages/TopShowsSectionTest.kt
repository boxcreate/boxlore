package cx.aswin.boxlore.feature.settings.pages

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.HomePinnedShows
import cx.aswin.boxlore.core.prefs.LibraryShowOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Library settings › Shows at the top of Library: the order, and the sheet that pins shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopShowsSectionTest {
    @get:Rule val compose = createComposeRule()

    private val window = mutableStateOf(BoxloreWindowLayout(360f, 740f))
    private val order = mutableStateOf(LibraryShowOrder.SMART)
    private val pins = mutableStateOf(listOf("f"))
    private val shows = ('a'..'g').map { PinnableShow("$it", "Show ${it.uppercase()}", "") }

    @Composable
    private fun page() {
        BoxLoreTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                val control = TopShowsControl(order.value, { order.value = it }, pins.value, shows) { pins.value = HomePinnedShows.toggle(pins.value, it).first }
                LibrarySettingsPage(LibraryDiscoveryPreferences("us", listOf("en"), {}, {}, topShows = control), onAddRssClick = {}, onBack = {})
            }
        }
    }

    private fun row(title: String) = compose.onNode(isToggleable() and hasText(title))

    private fun openPins() = compose.onNodeWithText("Pinned shows").performScrollTo().performClick()

    @Test
    fun `picking an order selects it`() {
        compose.setContent { page() }
        compose.onNodeWithText("Smart").assertIsSelected()
        compose.onNodeWithText("Recently updated").performScrollTo().performClick()
        assertEquals(LibraryShowOrder.LATEST, order.value)
        compose.onNodeWithText("Recently updated").assertIsSelected()
    }

    @Test
    fun `the sheet pins and unpins shows, and stops at the most Home takes`() {
        compose.setContent { page() }
        compose.onNodeWithText("1 pinned, always first").assertExists()
        openPins()
        row("Show F").assertIsOn()
        row("Show A").assertIsOff().performClick()
        assertEquals(listOf("f", "a"), pins.value)
        listOf("Show B", "Show C", "Show D").forEach { row(it).performClick() }
        row("Show E").assertIsNotEnabled()
        row("Show F").assertIsEnabled().performClick()
        assertEquals(listOf("a", "b", "c", "d"), pins.value)
        row("Show E").assertIsEnabled()
    }

    @Test
    fun `the open sheet survives phone, tablet, split and short windows, and recreation`() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { page() }
        openPins()
        listOf(BoxloreWindowLayout(599f, 900f), BoxloreWindowLayout(1280f, 800f), BoxloreWindowLayout(1280f, 479f), BoxloreWindowLayout(360f, 740f)).forEach { next ->
            compose.runOnIdle { window.value = next }
            compose.waitForIdle()
            row("Show F").assertIsDisplayed().assertIsOn()
        }
        restoration.emulateSavedInstanceStateRestore()
        row("Show F").assertIsDisplayed()
    }

    @Test
    fun `pinned shows lead the sheet in pin order, then the rest by name`() {
        assertEquals(listOf("d", "b", "a", "c", "e", "f", "g"), pinSheetOrder(shows.reversed(), listOf("d", "gone", "b")).map { it.id })
    }
}
