package cx.aswin.boxlore.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFold
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.LocalTabletDetailNavigation
import cx.aswin.boxlore.navigation.TabletDetailNavigation
import cx.aswin.boxlore.navigation.openAppLink
import cx.aswin.boxlore.navigation.tabletLinkTargets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletPlayerReflowTest {
    @get:Rule val fixture = PhoneGoldenRule(PhoneGoldenConfiguration(1_600, 1_400, false))
    private val window = mutableStateOf(
        BoxloreWindowLayout(
            673f,
            841f,
            listOf(BoxloreFold(BoxloreFoldState.HalfOpened, BoxloreFoldOrientation.Horizontal, BoxloreLayoutBounds(0f, 410f, 673f, 431f), true, true)),
        ),
    )
    private val episode = TestFixtures.episode(title = "A curious journey", imageUrl = PhoneGoldenRule.ARTWORK_URL)

    // Mirrors the app shell: a notification's request reaches the players until one reports it handled.
    private val openRequest = mutableLongStateOf(0L)
    private val handledRequest = mutableLongStateOf(0L)
    private val handled = mutableListOf<Long>()

    @Test
    fun `tabletop plays in the upper half, docks below and goes full screen across the hinge`() {
        render()
        // Playing in tabletop, the player takes the upper half and browsing the lower half.
        val upper = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        assertEquals(0f, upper.top, 1f)
        assertEquals(410f, upper.bottom, 1f)
        assertEquals(431f, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.top, 1f)
        // Full screen spans the window: artwork above the hinge, transport below it.
        fixture.compose.onNodeWithContentDescription("Open full-screen player").performClick()
        advance()
        val art = fixture.compose.onNodeWithTag("tablet_player_artwork_region", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val controls = fixture.compose.onNodeWithTag("tablet_player_controls_region", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$art", art.bottom <= 410f)
        assertTrue("$controls", controls.top >= 431f)
        val collapse = fixture.compose.activity.getString(cx.aswin.boxlore.feature.player.R.string.minimal_collapse)
        fixture.compose.onNodeWithContentDescription(collapse).performClick()
        advance()
        assertEquals(upper, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)
        // Docked, it becomes the mini player and browsing uses the whole window; reopened, it returns to the upper half.
        fixture.compose.onNodeWithContentDescription(collapse).performClick()
        advance()
        assertEquals(0f, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.top, 1f)
        fixture.compose.onNodeWithText(episode.title).performClick()
        advance()
        assertEquals(upper, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun `context fullscreen opens immersive bounds and minimize returns to its pane`() {
        window.value = BoxloreWindowLayout(1_280f, 800f)
        render()
        val pane = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        assertTrue(pane.width in 360f..520f)
        fixture.compose.onNodeWithContentDescription("Open full-screen player").performClick()
        advance()
        val immersive = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        assertEquals(0f, immersive.left, 1f)
        assertEquals(1_280f, immersive.width, 1f)
        fixture.compose.onNodeWithContentDescription(fixture.compose.activity.getString(cx.aswin.boxlore.feature.player.R.string.minimal_collapse)).performClick()
        advance()
        assertEquals(pane.width, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
    }

    @Test
    fun `a docked player returns to its pane when reopened in either orientation`() {
        window.value = BoxloreWindowLayout(1_280f, 800f)
        render()
        val pane = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        val collapse = fixture.compose.activity.getString(cx.aswin.boxlore.feature.player.R.string.minimal_collapse)
        fun dock() {
            fixture.compose.onNodeWithContentDescription(collapse).performClick()
            advance()
            assertEquals(1_200f, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
        }
        dock()
        fixture.compose.onNodeWithText(episode.title).performClick()
        advance()
        assertEquals(pane, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)

        dock()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(840f, 1_280f) }
        advance()
        fixture.compose.onNodeWithText(episode.title).performClick()
        advance()
        fixture.compose.onNodeWithTag("tablet_player_artwork_region", useUnmergedTree = true).assertExists()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        assertEquals(pane, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun `an open request from outside opens the player once across window changes`() {
        window.value = BoxloreWindowLayout(1_280f, 800f)
        render()
        val pane = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        fixture.compose.runOnIdle { openRequest.longValue = 1_000L }
        advance()
        assertEquals(1_280f, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
        fixture.compose.onNodeWithContentDescription(fixture.compose.activity.getString(cx.aswin.boxlore.feature.player.R.string.minimal_collapse)).performClick()
        advance()

        // The phone layout drops the tablet player and the docked portrait sheet composes its own; neither reopens it.
        listOf(BoxloreWindowLayout(599f, 841f), BoxloreWindowLayout(1_280f, 800f), BoxloreWindowLayout(840f, 1_280f), BoxloreWindowLayout(1_280f, 800f)).forEach { layout ->
            fixture.compose.runOnIdle { window.value = layout }
            advance()
            if (layout.usesSplitLayout) {
                assertEquals(pane, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)
            } else if (layout.usesTabletLayout) {
                fixture.compose.onNodeWithTag("tablet_player_artwork_region", useUnmergedTree = true).assertDoesNotExist()
            }
        }
        assertEquals(listOf(1_000L), handled)

        fixture.compose.runOnIdle { openRequest.longValue = 2_000L }
        advance()
        assertEquals(1_280f, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
        assertEquals(listOf(1_000L, 2_000L), handled)
    }

    @Test
    fun `a link from full screen shows its page, and a narrower window then docks the player closed`() {
        window.value = BoxloreWindowLayout(1_280f, 800f)
        var pageBacks = 0
        lateinit var navigation: TabletDetailNavigation
        render {
            navigation = requireNotNull(LocalTabletDetailNavigation.current)
            NavHost(navigation.primary, "home") {
                composable("home") { Text("Browsing") }
                composable("settings?page={page}", arguments = listOf(navArgument("page") { defaultValue = "hub" })) {
                    // Settings' own Back.
                    BackHandler {
                        pageBacks++
                        navigation.primary.popBackStack()
                    }
                    Text("Settings page")
                }
            }
        }
        val pane = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
        fixture.compose.onNodeWithContentDescription("Open full-screen player").performClick()
        advance()
        assertEquals(1_280f, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
        fixture.compose.runOnUiThread { assertTrue(openAppLink("settings?page=privacy", LinkOrigin.Trusted, tabletLinkTargets({ navigation }, { false }, {}))) }
        advance()
        // The page shows, and the docked player a narrower window brings stays closed over it.
        assertTrue(!navigation.immersive)
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(840f, 1_280f) }
        advance()
        fixture.compose.onNodeWithTag("tablet_player_artwork_region", useUnmergedTree = true).assertDoesNotExist()
        fixture.compose.onNodeWithText("Settings page").assertIsDisplayed()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        assertEquals(pane, fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot)
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        assertEquals(1, pageBacks)
    }

    @Test
    fun `the first player frame already shows the current episode`() {
        window.value = BoxloreWindowLayout(1_280f, 800f)
        fixture.compose.mainClock.autoAdvance = false
        render(advanceAfter = false)
        fixture.compose.onNodeWithText(episode.title, useUnmergedTree = true).assertExists()
    }

    private fun render(advanceAfter: Boolean = true, browsing: @Composable () -> Unit = { Text("Browsing") }) {
        fixture.prepare()
        fixture.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.width(window.value.widthDp.dp).height(window.value.heightDp.dp)) {
                        val request = OpenPlayerRequest(openRequest.longValue.takeIf { it != handledRequest.longValue } ?: 0L) { handledId ->
                            handled += handledId
                            handledRequest.longValue = handledId
                        }
                        TabletShellCapture("home", episode, TestFixtures.podcast(imageUrl = PhoneGoldenRule.ARTWORK_URL), true, browsing, request)
                    }
                }
            }
        }
        if (advanceAfter) advance()
    }

    private fun advance() {
        Snapshot.sendApplyNotifications()
        fixture.compose.mainClock.advanceTimeByFrame()
        fixture.compose.mainClock.advanceTimeBy(1_600)
        fixture.compose.waitForIdle()
    }
}
