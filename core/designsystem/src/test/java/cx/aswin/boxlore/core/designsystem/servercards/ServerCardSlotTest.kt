package cx.aswin.boxlore.core.designsystem.servercards

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardButton
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The slot follows the screen's column and is capped on wide windows; an empty place draws nothing.
 * A hidden card stays hidden as the window crosses the 600dp, 480dp and 840dp gates in both
 * directions, the other card stays, and Undo in the screen's snackbar brings it back. Buttons and
 * views report their card and place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServerCardSlotTest {
    @get:Rule val compose = createComposeRule()

    private val window = mutableStateOf(BoxloreWindowLayout(360f, 740f))
    private val cards = mutableStateOf(mapOf(ServerCardPlace.HOME_TOP to listOf(card("yir-2026", "Your year is ready"), card("tips", "Three new tips"))))
    private val opened = mutableListOf<Triple<String, ServerCardPlace, Int>>()
    private val viewed = mutableListOf<String>()
    private val snackbar = SnackbarHostState()

    private fun card(id: String, title: String) = ServerCard(
        id = id,
        rev = 1,
        place = ServerCardPlace.HOME_TOP,
        color = ServerCardColor.PRIMARY,
        title = title,
        body = "Two minutes, one story.",
        image = null,
        buttons = listOf(ServerCardButton("Open", "boxlore://yearinreview")),
        dismissible = true,
    )

    private fun show() {
        compose.setContent {
            val scope = rememberCoroutineScope()
            val host = remember {
                ServerCardHost(
                    cards = cards,
                    onOpen = { card, place, button -> opened += Triple(card.id, place, button) },
                    onDismiss = { card, place -> cards.value = cards.value.mapValues { (_, placed) -> placed.filterNot { it.id == card.id } }.also { assertEquals(ServerCardPlace.HOME_TOP, place) } },
                    onRestore = { card, _ -> cards.value = cards.value.mapValues { (_, placed) -> listOf(card) + placed } },
                    onViewed = { card, place -> viewed += "${card.id}@${place.wire}" },
                    undoScope = scope,
                )
            }
            BoxLoreTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalServerCardHost provides host, LocalServerCardSnackbarHost provides snackbar) {
                    Box(Modifier.width(window.value.widthDp.dp)) {
                        Column {
                            ServerCardSlot(ServerCardPlace.HOME_TOP)
                            ServerCardSlot(ServerCardPlace.EXPLORE)
                        }
                    }
                    SnackbarHost(snackbar)
                }
            }
        }
    }

    private fun slotWidth() = compose.onNodeWithTag(serverCardSlotTag(ServerCardPlace.HOME_TOP)).fetchSemanticsNode().size.width

    @Test
    fun `cards follow the column, cap on wide windows, report views and buttons, and an empty place draws nothing`() {
        show()
        assertEquals(360, slotWidth())
        compose.onNodeWithTag(serverCardSlotTag(ServerCardPlace.EXPLORE)).assertDoesNotExist()

        compose.runOnIdle { window.value = BoxloreWindowLayout(1280f, 800f) }
        compose.waitForIdle()
        assertEquals(SERVER_CARD_MAX_WIDTH_DP.toInt(), slotWidth())

        // TalkBack reads the title and body together.
        compose.onNode(hasText("Your year is ready") and hasText("Two minutes, one story.")).assertExists()
        compose.onAllNodes(hasText("Open"))[0].performClick()
        compose.runOnIdle {
            assertEquals(listOf(Triple("yir-2026", ServerCardPlace.HOME_TOP, 0)), opened)
            assertEquals(listOf("yir-2026@home_top", "tips@home_top"), viewed)
        }
        // A tall picture keeps its ratio inside the room it has: never cropped.
        assertEquals(400.dp to 200.dp, serverCardPictureSize(400.dp, 300.dp, 2f))
        assertEquals(300.dp to 300.dp, serverCardPictureSize(400.dp, 300.dp, 1f))
        // The player and Lore's deck keep their room: their cards draw no picture.
        assertTrue(ServerCardPlace.HOME_TOP.drawsPicture)
        assertFalse(ServerCardPlace.PLAYER.drawsPicture)
        assertFalse(ServerCardPlace.LORE.drawsPicture)
    }

    @Test
    fun `a card counts as viewed only once half of it is on screen, and a new rev counts again`() {
        val list = mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val host = remember {
                ServerCardHost(cards, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, { card, place -> viewed += "${card.id}@${card.rev}@${place.wire}" }, scope)
            }
            val state = rememberLazyListState().also { list.value = it }
            BoxLoreTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalServerCardHost provides host) {
                    // Only the first card fits below the spacer; the second is composed past the edge.
                    LazyColumn(Modifier.width(360.dp).height(VIEWPORT_DP.dp), state = state) {
                        item { Spacer(Modifier.height((VIEWPORT_DP - 200).dp)) }
                        item { ServerCardSlot(ServerCardPlace.HOME_TOP) }
                        item { Spacer(Modifier.height(VIEWPORT_DP.dp)) }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf("yir-2026@1@home_top"), viewed) }

        compose.runOnIdle { list.value!!.requestScrollToItem(1) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf("yir-2026@1@home_top", "tips@1@home_top"), viewed) }

        compose.runOnIdle { cards.value = mapOf(ServerCardPlace.HOME_TOP to cards.value.getValue(ServerCardPlace.HOME_TOP).map { if (it.id == "tips") it.copy(rev = 2) else it }) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("tips@2@home_top", viewed.last()) }
    }

    @Test
    fun `cards that arrive above a list's first item start in view at the top, and never move a scrolled list`() {
        val added = mutableStateOf(false)
        val state = mutableStateOf<androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState?>(null)
        compose.setContent {
            val grid = rememberLazyStaggeredGridState().also { state.value = it }
            // Read in composition, as screens decide their card rows, so the grid sees the change after it.
            val showCards = added.value
            KeepTopCardsInView(added = showCards, state = grid)
            LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(1), Modifier.fillMaxSize(), state = grid) {
                if (showCards) item(key = "cards", span = StaggeredGridItemSpan.FullLine) { Text("Your year is ready", Modifier.height(120.dp)) }
                items(30, key = { "row$it" }) { Text("Row $it", Modifier.height(200.dp)) }
            }
        }
        compose.runOnIdle { added.value = true }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, state.value!!.firstVisibleItemIndex) }
        compose.onNodeWithText("Your year is ready").assertExists()

        // Scrolled down, the list stays on what the listener was reading when cards come back.
        compose.runOnIdle { added.value = false }
        compose.runOnIdle { state.value!!.requestScrollToItem(5) }
        compose.waitForIdle()
        compose.runOnIdle { added.value = true }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("row5", state.value!!.layoutInfo.visibleItemsInfo.first().key) }
    }

    @Test
    fun `a hidden card stays hidden through every window change, and Undo brings it back`() {
        show()
        compose.onAllNodes(hasContentDescription("Hide this card")).assertCountEquals(2)
        compose.mainClock.autoAdvance = false
        // The first card's × comes first; the snackbar then has time to come in.
        compose.onAllNodes(hasContentDescription("Hide this card"))[0].performClick()
        compose.mainClock.advanceTimeBy(SNACKBAR_IN_MS)

        listOf(
            BoxloreWindowLayout(599f, 900f),
            BoxloreWindowLayout(600f, 900f),
            BoxloreWindowLayout(1280f, 479f),
            BoxloreWindowLayout(1280f, 800f),
            BoxloreWindowLayout(841f, 600f),
            BoxloreWindowLayout(839f, 1180f),
            BoxloreWindowLayout(360f, 740f),
        ).forEach { next ->
            compose.runOnIdle { window.value = next }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText("Your year is ready").assertDoesNotExist()
            compose.onNodeWithText("Three new tips").assertExists()
        }

        compose.onNodeWithText("Card hidden").assertExists()
        compose.onNodeWithText("Undo").performClick()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Your year is ready").assertExists()
    }

    private companion object {
        const val SNACKBAR_IN_MS = 500L

        // The test window's height: a card counts as on screen against the window, as in the app.
        const val VIEWPORT_DP = 1300
    }
}
