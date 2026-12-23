package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.SameShowContinuationState
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What every expressive player must do, whichever way it looks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h892dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpressivePlayersTest {
    @get:Rule val compose = createComposeRule()

    private val hour = 3_600_000L
    private val calls = mutableListOf<String>()
    private val seeks = mutableListOf<Long>()
    private val queue = listOf(StyleEpisode) + (1..5).map { StyleEpisode.copy(id = "next$it", title = "Next episode $it") }
    private val paused = PlayerState(currentEpisode = StyleEpisode, currentPodcast = StylePodcast, duration = hour, position = hour / 2, queue = queue)
    private var look by mutableStateOf(PlayerLook.SHAPES)
    private var state by mutableStateOf(paused)
    private var queueOpen by mutableStateOf(false)
    private var pageWidth by mutableStateOf(412.dp)

    /** Stands for the open sheet the player is on: what a swipe down leaves over would close it. */
    private var sheetMoved = 0f
    private val sheet = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            sheetMoved += available.y.coerceAtLeast(0f)
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            sheetMoved += available.y.coerceAtLeast(0f)
            return Velocity.Zero
        }
    }

    private fun show(width: Int = 412, height: Int = 892, fontScale: Float = 1f, density: Float = 1f, rtl: Boolean = false, dark: Boolean = false, sideways: Boolean = false) {
        fun call(name: String): () -> Unit = { calls += name }
        pageWidth = width.dp
        val actions = PlayerStyleActions(
            onPlayPause = call("play"), onBack = call("back"), onForward = call("forward"), onSeek = { seeks += it }, onNext = call("next"), onQueue = call("queue"),
            onSpeed = call("speed"), onSleep = call("sleep"), onMore = call("more"), onLike = call("like"), onDownload = call("download"), onEpisode = call("episode"), onShow = call("show"),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                BoxLoreTheme(darkTheme = dark, dynamicColor = false) {
                    val top = PlayerStyleTop(onCollapse = call("minimize"), onShare = call("share"))
                    val stack = StackQueueModel(open = queueOpen, onOpenChange = { queueOpen = it })
                    Box(Modifier.requiredSize(pageWidth, height.dp).nestedScroll(sheet)) {
                        PlayerStyleFrame(PlayerStyleBindings(look, styleModel(state), actions, top, stack), PlayerStyleInsets(24.dp, 24.dp), sideways = sideways)
                    }
                }
            }
        }
    }

    private fun eachLook(check: (PlayerLook) -> Unit) = PlayerLook.entries.forEach {
        look = it
        calls.clear()
        seeks.clear()
        compose.waitForIdle()
        check(it)
    }

    @Test
    fun `every player has the main controls, and each does its own thing once`() {
        show()
        eachLook { look ->
            val buttons = listOf("Play" to "play", "Seek back 10 seconds" to "back", "Seek forward 30 seconds" to "forward", "Minimize player" to "minimize", "Share" to "share", "More options" to "more")
            // On the icon itself: the middle of a Wheel corner's box is already the wheel.
            buttons.forEach { (label, _) -> compose.onNodeWithContentDescription(label, useUnmergedTree = true).assertIsDisplayed().performClick() }
            compose.runOnIdle { assertEquals("$look", buttons.map { it.second }, calls) }
        }
    }

    @Test
    fun `a screen reader can move every player's position, but not while the length is unknown`() {
        show()
        val position = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        eachLook { look ->
            compose.onNode(position).performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
            compose.runOnIdle { assertEquals("$look", listOf(hour / 4), seeks) }
        }
        state = paused.copy(duration = 0L, position = 0L)
        eachLook { look ->
            compose.onNode(position).performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
            compose.runOnIdle { assertTrue("$look", seeks.isEmpty()) }
        }
    }

    @Test
    fun `waiting for the audio is announced on the play button`() {
        state = paused.copy(isLoading = true)
        show()
        compose.mainClock.autoAdvance = false
        PlayerLook.entries.forEach {
            look = it
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithContentDescription("Play").assert(hasStateDescription("Buffering"))
        }
    }

    @Test
    fun `large dark right-to-left text on a small phone keeps the controls within reach`() {
        show(width = 360, height = 640, fontScale = 2f, rtl = true, dark = true)
        eachLook { look ->
            listOf("Play", "Seek back 10 seconds", "Seek forward 30 seconds", "More options").forEach { label ->
                val button = compose.onNodeWithContentDescription(label)
                if (look != PlayerLook.STACK) button.performScrollTo()
                button.assertIsDisplayed()
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    fun `sideways, Play is on screen without scrolling`() {
        show(width = 800, height = 360, sideways = true)
        eachLook { look ->
            val play = compose.onNodeWithContentDescription("Play").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$look: $play", play.height >= 48f && play.bottom <= 336f)
        }
    }

    /** The shape turns while it plays; stopped mid-turn, its lobes would stick out of the button and be cut. */
    @Test
    fun `Play comes to rest level, whenever it is paused`() {
        look = PlayerLook.HEADLINE
        show()
        fun picture(playing: Boolean): IntArray {
            // Endless animations only run while the clock is moved by hand.
            compose.mainClock.autoAdvance = false
            state = paused.copy(isPlaying = playing)
            compose.runOnUiThread { Snapshot.sendApplyNotifications() }
            repeat(200) { compose.mainClock.advanceTimeByFrame() }
            compose.mainClock.autoAdvance = true
            return compose.onNodeWithContentDescription(if (playing) "Pause" else "Play").captureToImage().toPixelMap().buffer.copyOf()
        }
        val atRest = picture(playing = false)
        picture(playing = true)
        val stopped = picture(playing = false)
        // A quarter turn redraws a few edge pixels; a lobe out of place changes hundreds.
        val changed = stopped.indices.count { (stopped[it] xor atRest[it]) and 0x808080 != 0 }
        assertTrue("$changed pixels out of place", changed < 100)
    }

    @Test
    fun `a long Headline title keeps to a few lines while a readable size allows it`() {
        look = PlayerLook.HEADLINE
        show()
        val words = "Why everyone keeps talking about the quiet return of small town radio and what it says about how we listen to each other now that every voice we know lives in a phone and nobody waits for anything".split(" ")
        val walls = (12..words.size).filter { count ->
            val title = words.take(count).joinToString(" ")
            state = paused.copy(currentEpisode = StyleEpisode.copy(title = title))
            compose.waitForIdle()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            layouts.single().lineCount > 5
        }
        assertEquals("word counts that make more than five lines", emptyList<Int>(), walls)
    }

    /** Android 15 wraps a text that may end in "…" differently from one that may not, so both must agree on what fits. */
    @Test
    @Config(sdk = [35])
    fun `Headline's title is never cut short while a smaller size would show all of it`() {
        look = PlayerLook.HEADLINE
        val title = "5 Ways To Celebrate Your Year In Podcasting"
        state = paused.copy(currentEpisode = StyleEpisode.copy(title = title))
        show(density = 2.625f)
        val cut = (360..430).filter { width ->
            pageWidth = width.dp
            compose.waitForIdle()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(title).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            layouts.single().run { hasVisualOverflow || isLineEllipsized(lineCount - 1) }
        }
        assertEquals("page widths that cut the title", emptyList<Int>(), cut)
    }

    @Test
    fun `turning the wheel moves the episode once, when the finger lifts`() {
        look = PlayerLook.WHEEL
        show()
        // From the bottom, where half an hour is, a quarter turn on to the left.
        compose.onNodeWithContentDescription("Playback position").performTouchInput {
            val ring = width * 0.37f
            fun at(degrees: Double) = Offset(centerX + ring * sin(Math.toRadians(degrees)).toFloat(), centerY - ring * cos(Math.toRadians(degrees)).toFloat())
            down(at(180.0))
            (1..45).forEach { moveTo(at(180.0 + it * 2)) }
            up()
        }
        compose.runOnIdle {
            assertEquals(1, seeks.size)
            assertTrue("landed at ${seeks.single()}", seeks.single() in (hour * 3 / 4 - 30_000L)..(hour * 3 / 4 + 30_000L))
        }
    }

    @Test
    fun `swiping up opens the queue, and in Stack back down closes it`() {
        look = PlayerLook.STAGE
        show()
        compose.onNodeWithTag("player_style_page").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(listOf("queue"), calls) }

        look = PlayerLook.STACK
        compose.onNodeWithText("Up next · 5 episodes").performClick()
        compose.runOnIdle { assertTrue(queueOpen) }
        compose.onAllNodesWithContentDescription("Remove from queue").assertCountEquals(5)
        compose.onNodeWithText("Up next · 5 episodes").performClick()
        compose.runOnIdle { assertTrue(!queueOpen) }
    }

    /** The page is 892 high, with 24 for the system bar and 24 for what may follow the last card. */
    @Test
    fun `Stack's open queue ends at the foot of the page however few episodes it holds, with every one in view`() {
        look = PlayerLook.STACK
        queueOpen = true
        show()
        val long = queue.map { it.copy(title = "${it.title}, with a name that needs a second line in the open queue") }
        (3 downTo 1).forEach { count ->
            state = paused.copy(queue = long.take(count + 1))
            compose.waitForIdle()
            val last = compose.onNodeWithText(long[count].title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals("where the last of $count episodes ends", 844f, last.bottom, 1.5f)
            compose.onNodeWithText(long[1].title).assertIsDisplayed()
        }
    }

    @Test
    fun `an open queue counts the room after its last card before that has been on screen`() {
        var total = 0f
        compose.setContent { total = StackQueueHeights(72f).total(styleModel(paused), StackQueueModel(open = true)) }
        compose.runOnIdle { assertEquals(5 * 72f + 24f, total, 0f) }
    }

    /** The offer of more episodes grows a little on every frame, and each step asks the player for a new height. */
    @Test
    fun `Stack's player makes room while the offer above a short queue opens, not after it`() {
        look = PlayerLook.STACK
        queueOpen = true
        state = paused.copy(queue = queue.take(2), sameShowContinuation = SameShowContinuationState(true, StylePodcast.title, 3, queue.takeLast(3)))
        show()
        compose.waitForIdle()
        val handle = compose.onNodeWithText("Up next", substring = true)
        fun foot() = handle.fetchSemanticsNode().boundsInRoot.bottom
        val start = foot()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Preview", substring = true).performClick()
        val way = (1..90).map {
            compose.mainClock.advanceTimeByFrame()
            start - foot()
        }
        assertTrue("moved ${way.last()} in all", way.last() > 40f)
        assertTrue("moved ${way[19]} of ${way.last()} after a third of a second", way[19] > way.last() * 0.4f)
    }

    /** One swipe does one thing: what is left of it once the queue has closed must not close the player too. */
    @Test
    fun `the swipe that closes Stack's queue never moves the player, wherever it starts`() {
        look = PlayerLook.STACK
        show()
        listOf("Next episode 2", "Up next · 5 episodes").forEach { start ->
            queueOpen = true
            compose.waitForIdle()
            sheetMoved = 0f
            compose.onNodeWithText(start).performTouchInput {
                down(center)
                repeat(40) { moveBy(Offset(0f, 12f), delayMillis = 16) }
                up()
            }
            compose.runOnIdle {
                assertTrue("a swipe down from $start closes the queue", !queueOpen)
                assertEquals("left over for the player from $start", 0f, sheetMoved, 0.5f)
            }
        }
        // Up and back down in one go only opens it, and a short quick flick closes it too.
        sheetMoved = 0f
        compose.onNodeWithText("Up next · 5 episodes").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -12f), delayMillis = 16) }
            repeat(20) { moveBy(Offset(0f, 12f), delayMillis = 16) }
            up()
        }
        compose.runOnIdle { assertTrue("a swipe that turns back leaves the queue open", queueOpen) }
        compose.onNodeWithText("Next episode 2").performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, 14f), delayMillis = 8) }
            up()
        }
        compose.runOnIdle {
            assertTrue("a flick down closes the queue", !queueOpen)
            assertEquals("left over for the player", 0f, sheetMoved, 0.5f)
        }
        // With the queue closed, the next swipe is the player's own again.
        compose.onNodeWithText("Up next · 5 episodes").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 12f), delayMillis = 16) }
            up()
        }
        compose.runOnIdle { assertTrue("the next swipe moves the player: $sheetMoved", sheetMoved > 50f) }
    }
}
