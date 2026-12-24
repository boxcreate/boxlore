package cx.aswin.boxlore.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.servercards.LocalServerCardHost
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardHost
import cx.aswin.boxlore.core.designsystem.servercards.serverCardSlotTag
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.walkWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The hub's layers keep their order (Playlists last) on every window, and one layout keeps the hub
 * where it was when the window moves between phone and tablet sizes. Server cards lead the hub and
 * start in view when they arrive at its top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryHubOrderTest {
    @get:Rule val compose = createComposeRule()

    private val window = mutableStateOf(BoxloreWindowLayout(360f, 1500f))
    private val serverCards = mutableStateOf<Map<ServerCardPlace, List<ServerCard>>>(emptyMap())

    private fun showHub() {
        compose.setContent {
            val scope = rememberCoroutineScope()
            val host = ServerCardHost(serverCards, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> }, scope)
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalServerCardHost provides host) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.width(window.value.widthDp.dp).height(window.value.heightDp.dp)) {
                        LibraryContent(
                            uiState = LibraryUiState.Success(),
                            onNavigateToLiked = {},
                            onNavigateToSubscriptions = {},
                            onNavigateToDownloads = {},
                            onNavigateToHistory = {},
                            playlists = LibraryPlaylistsCard(onClick = {}),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `layers keep their order, under each other in tall windows and beside Subscriptions in wide ones`() {
        showHub()
        val order = listOf(LibraryHubKeys.LIKED, LibraryHubKeys.DOWNLOADS, LibraryHubKeys.HISTORY, LibraryHubKeys.PLAYLISTS)
        compose.walkWindows(window, BoxloreTestWindows.PHONE, BoxloreTestWindows.TABLET, BoxloreTestWindows.COVER_443, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.TABLET_PORTRAIT, BoxloreTestWindows.PHONE_SMALL) { step ->
            val hero = layer(LibraryHubKeys.SUBSCRIPTIONS)
            val others = order.map(::layer)
            others.zipWithNext { above, below -> assertEquals("${step.widthDp}dp", above.bottom, below.top, 0.5f) }
            if (step.widthDp > step.heightDp) {
                others.forEach { assertEquals("beside at ${step.widthDp}dp", hero.right, it.left, 0.5f) }
                assertEquals(0f, others.first().top, 0.5f)
            } else {
                assertEquals("under at ${step.widthDp}dp", hero.bottom, others.first().top, 0.5f)
                assertEquals(step.widthDp, others.first().width, 0.5f)
            }
        }
    }

    @Test
    fun `a tablet's layers share its height`() {
        window.value = BoxloreTestWindows.TABLET
        showHub()
        assertEquals(800f, layer(LibraryHubKeys.PLAYLISTS).bottom, 1f)
        assertEquals(800f, layer(LibraryHubKeys.SUBSCRIPTIONS).bottom, 1f)
    }

    @Test
    fun `the hub stays scrolled to Playlists while the window crosses the tablet size both ways`() {
        window.value = BoxloreTestWindows.COVER_443
        showHub()
        compose.onNode(hasScrollAction()).performTouchInput { repeat(3) { swipeUp() } }
        compose.onNodeWithText("Playlists").assertIsDisplayed()
        with(BoxloreTestWindows) {
            compose.walkWindows(window, GATE_600x480, W900_H479, GATE_600x480, COVER_443) {
                compose.onNodeWithText("Playlists").assertIsDisplayed()
            }
        }
    }

    @Test
    fun `an upright hinge falls between Subscriptions and the other layers`() {
        val space = LibraryLayersSpace(width = 750.dp, height = 832.dp, hinge = 375.dp)
        assertEquals(375.dp, libraryLayersPlan(space, 4).heroWidth)
        // A hinge too near an edge is ignored.
        assertTrue(libraryLayersPlan(space.copy(hinge = 90.dp), 4).heroWidth > 300.dp)
    }

    @Test
    fun `the last layer's name shows above the bar on short phones`() {
        val space = LibraryLayersSpace(width = 360.dp, height = 740.dp, topInset = 24.dp, bottomCover = 92.dp)
        val plan = libraryLayersPlan(space, 4)
        assertTrue(plan.heroMinHeight + plan.layerMinHeight * 3 + plan.lastLayerMinHeight <= space.height - space.bottomCover + 1.dp)
        // On regular phones, narrow ones included, Subscriptions keeps well over a third of the page.
        for ((width, height) in listOf(412.dp to 915.dp, 369.dp to 821.dp, 360.dp to 780.dp)) {
            val regular = libraryLayersPlan(space.copy(width = width, height = height, topInset = 36.dp), 4)
            assertTrue("$width x $height", regular.heroMinHeight + regular.layerMinHeight * 3 + regular.lastLayerMinHeight <= height - space.bottomCover + 1.dp)
            assertTrue("$width x $height: ${regular.heroMinHeight}", regular.heroMinHeight / height in 0.36f..0.48f)
        }
    }

    @Test
    fun `the narrowest and shortest split-screen panes still get a plan`() {
        for (width in listOf(180.dp, 220.dp, 244.dp, 320.dp, 530.dp)) {
            for (height in listOf(120.dp, 300.dp, 479.dp, 480.dp, 900.dp)) {
                val plan = libraryLayersPlan(LibraryLayersSpace(width, height, topInset = 24.dp, bottomCover = 92.dp, shortcuts = true), 4)
                assertTrue("$width x $height: $plan", plan.artRoom.height >= 0.dp && plan.layerMinHeight > 0.dp && plan.lastLayerMinHeight > 0.dp)
            }
        }
    }

    @Test
    fun `an unfolded phone keeps the phone's order until a hinge splits it`() {
        val flat = LibraryLayersSpace(width = 593.dp, height = 841.dp)
        assertTrue(!libraryLayersPlan(flat, 4).sideBySide)
        assertTrue(libraryLayersPlan(flat.copy(hinge = 296.dp), 4).sideBySide)
        assertTrue(libraryLayersPlan(LibraryLayersSpace(width = 841.dp, height = 673.dp), 4).sideBySide)
    }

    @Test
    fun `server cards arrive in view at the top, above Subscriptions, on phones and tablets`() {
        window.value = BoxloreTestWindows.COVER_443
        showHub()
        compose.runOnIdle { serverCards.value = mapOf(ServerCardPlace.LIBRARY to listOf(libraryCard)) }
        for (step in listOf(BoxloreTestWindows.COVER_443, BoxloreTestWindows.TABLET)) {
            compose.runOnIdle { window.value = step }
            compose.onNodeWithText("Your library, tidied").assertIsDisplayed()
            val slot = compose.onNodeWithTag(serverCardSlotTag(ServerCardPlace.LIBRARY)).fetchSemanticsNode().boundsInRoot
            assertTrue(slot.bottom <= layer(LibraryHubKeys.SUBSCRIPTIONS).top + 0.5f)
        }
    }

    /** A layer's place on the page, whether or not it is scrolled out of view. */
    private fun layer(key: String): Rect = compose.onNodeWithTag(LIBRARY_LAYER_TAG + key).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private val libraryCard = ServerCard(
        id = "tidied",
        rev = 1,
        place = ServerCardPlace.LIBRARY,
        color = ServerCardColor.SECONDARY,
        title = "Your library, tidied",
        body = null,
        image = null,
        buttons = emptyList(),
        dismissible = true,
    )
}
