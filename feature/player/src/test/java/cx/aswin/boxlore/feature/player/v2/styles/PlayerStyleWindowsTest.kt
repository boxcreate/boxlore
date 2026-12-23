package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.TranscriptSegment
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.feature.player.LocalTranscriptLook
import cx.aswin.boxlore.feature.player.TranscriptLook
import cx.aswin.boxlore.feature.player.v2.ClosedQueuePlaceEffect
import cx.aswin.boxlore.feature.player.v2.FullPlayerUiState
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** One open player while its window changes: turned, split, and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w900dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerStyleWindowsTest {
    private val animations = object : MotionDurationScale {
        override var scaleFactor by mutableFloatStateOf(1f)
    }

    @get:Rule val compose = createComposeRule(effectContext = animations)

    private val upright = BoxloreWindowLayout(412f, 892f)
    private val sideways = BoxloreWindowLayout(892f, 412f)
    private val split = BoxloreWindowLayout(412f, 400f)
    private val hour = 3_600_000L
    private val state = PlayerState(
        currentEpisode = StyleEpisode,
        currentPodcast = StylePodcast,
        duration = hour,
        position = hour / 2,
        queue = listOf(StyleEpisode) + (1..40).map { StyleEpisode.copy(id = "next$it", title = "Next episode $it") },
        currentTranscript = (1..60).map { TranscriptSegment(it * 1_000L, it * 1_000L + 900L, "Spoken line $it") },
    )
    private var ui by mutableStateOf(FullPlayerUiState())
    private val seeks = mutableListOf<Long>()
    private var look by mutableStateOf(PlayerLook.STACK)
    private var window by mutableStateOf(upright)

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalBoxloreWindowLayout provides window, LocalTranscriptLook provides TranscriptLook(place = ui.transcriptPlace)) {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                val model = styleModel(state).copy(showsTranscript = look == PlayerLook.HEADLINE, followsTranscript = false)
                val actions = PlayerStyleActions(onSeek = { seeks += it }, onQueue = { ui.showQueueSheet = true })
                val queue = StackQueueModel(open = ui.opensStackQueue, onOpenChange = { ui.stackQueueOpen = it }, onPlace = { ui.stackQueuePlace = it }, place = ui.queuePlace)
                FoldedSurfaceEffect(look, ui)
                ClosedQueuePlaceEffect(ui)
                Box(Modifier.requiredSize(window.widthDp.dp, window.heightDp.dp)) {
                    PhonePlayerStyle(PlayerStyleBindings(look, model, actions, queue = queue), object : NestedScrollConnection {})
                }
            }
        }
    }

    private fun turnTo(next: BoxloreWindowLayout) {
        window = next
        compose.waitForIdle()
    }

    private fun keepsItsPlace(line: String, index: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        listOf(upright, sideways, upright, sideways).forEach {
            turnTo(it)
            compose.onNodeWithText(line).assertIsDisplayed()
        }
    }

    @Test
    fun `turning the phone keeps the place in the transcript`() {
        look = PlayerLook.HEADLINE
        show()
        keepsItsPlace("Spoken line 41", index = 40)
    }

    @Test
    fun `turning the phone keeps the place in Stack's open queue, and its closed queue starts at the top`() {
        ui.stackQueueOpen = true
        show()
        keepsItsPlace("Next episode 25", index = 25)
        ui.stackQueueOpen = false
        turnTo(upright)
        compose.onNodeWithText("Next episode 1").assertIsDisplayed()
    }

    @Test
    fun `on its side, Stack shows its queue for every episode that plays`() {
        turnTo(sideways)
        show()
        repeat(2) {
            compose.runOnIdle { assertTrue(ui.showsQueue) }
            ui = FullPlayerUiState()
        }
    }

    @Test
    fun `turning the phone while a finger holds the position lets go of it without moving`() {
        show()
        PlayerLook.entries.forEach {
            look = it
            turnTo(upright)
            compose.onNodeWithContentDescription("Playback position").performTouchInput {
                down(centerRight.copy(x = width * 0.87f))
                moveBy(Offset(-60f, 0f))
                moveBy(Offset(-20f, 60f))
            }
            turnTo(sideways)
            compose.onNodeWithContentDescription("Playback position").assert(hasStateDescription("30:00"))
            compose.onRoot().performTouchInput { cancel() }
            compose.runOnIdle { assertEquals("$it", emptyList<Long>(), seeks) }
        }
    }

    @Test
    fun `on its side, swiping up opens the queue`() {
        turnTo(sideways)
        show()
        (PlayerLook.entries - PlayerLook.STACK).forEach {
            look = it
            ui.showQueueSheet = false
            compose.waitForIdle()
            compose.onNodeWithTag("player_style_start").performTouchInput { swipeUp() }
            compose.runOnIdle { assertTrue("$it", ui.showQueueSheet) }
        }
    }

    @Test
    fun `in a short window Stack's whole queue opens on a sheet, and moves back into the page with room for it`() {
        turnTo(split)
        show()
        fun assertOnSheet(sheet: Boolean) = compose.runOnIdle { assertEquals(sheet to !sheet, ui.showQueueSheet to ui.stackQueueOpen) }
        compose.onNodeWithText("Up next · 40 episodes").performScrollTo().performClick()
        assertOnSheet(true)
        listOf(upright to false, split to true, sideways to false, split to true).forEach { (next, sheet) ->
            turnTo(next)
            assertOnSheet(sheet)
        }
        ui.showQueueSheet = false
        repeat(2) { compose.onNodeWithTag("stack_page").performTouchInput { swipeUp() } }
        assertOnSheet(true)
    }

    @Test
    fun `turning shapes stop and start with the system's animations`() {
        lateinit var turn: FloatState
        compose.mainClock.autoAdvance = false
        compose.setContent { turn = rememberTurn(running = true, periodMillis = 10_000) }
        fun turned(scale: Float): Boolean {
            animations.scaleFactor = scale
            compose.runOnUiThread { Snapshot.sendApplyNotifications() }
            repeat(5) { compose.mainClock.advanceTimeByFrame() }
            val before = turn.floatValue
            repeat(20) { compose.mainClock.advanceTimeByFrame() }
            return turn.floatValue != before
        }
        assertEquals(listOf(true, false, true), listOf(1f, 0f, 1f).map(::turned))
    }
}
