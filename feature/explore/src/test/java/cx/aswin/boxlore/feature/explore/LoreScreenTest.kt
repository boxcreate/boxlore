package cx.aswin.boxlore.feature.explore

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.text.UiText
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.COVER_443
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.COVER_475
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.DESKTOP
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.FOLD_FLAT
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.FOLD_TABLETOP
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.GATE_599x479
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.GATE_600x480
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.PHONE
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.PHONE_LAND
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.PHONE_SMALL
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.SPLIT_HALF
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.TABLET
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.TABLET_PORTRAIT
import cx.aswin.boxlore.core.testing.BoxloreTestWindows.UPRIGHT_BOOK
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.feature.explore.lore.LORE_ARROW_DOWN_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_ARROW_UP_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_BACK_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_LOADING_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_NEXT_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_OPENED_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_QUESTION_TAG
import cx.aswin.boxlore.feature.explore.lore.LORE_SOURCE_TAG
import cx.aswin.boxlore.feature.explore.lore.LoreLook
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Lore page as listeners use it: turning, opening, playing and queueing questions in every window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoreScreenTest {
    @get:Rule val fixture = PhoneGoldenRule(PhoneGoldenConfiguration(1_600, 1_280, false))

    private val host = LoreDeckHost(fixture)

    @Test
    fun `swiping up moves on, swiping down goes back, and the arrows show which ways there are`() {
        host.render()
        for (window in listOf(PHONE, PHONE_LAND, TABLET)) {
            host.show(LearnUiState.Success(LoreDeckHost.cards()))
            host.moveTo(window)
            assertTrue("$window: up from the first question", host.exists(LORE_ARROW_UP_TAG))
            assertFalse("$window: nothing before the first question", host.exists(LORE_ARROW_DOWN_TAG))

            drag(up = 160f)
            host.assertQuestion(1)
            assertTrue("$window: both ways", host.exists(LORE_ARROW_UP_TAG) && host.exists(LORE_ARROW_DOWN_TAG))

            drag(up = -160f)
            host.assertQuestion(0)
        }
        assertEquals(3, host.calls("nextCuriosity"))
        assertEquals(3, host.calls("previousCuriosity"))
    }

    @Test
    fun `the episode and the buttons stay in place and in sight for the whole of a turn`() {
        host.render()
        for (window in listOf(PHONE, PHONE_LAND, TABLET)) {
            host.show(LearnUiState.Success(LoreDeckHost.cards()))
            host.moveTo(window)
            val resting = assertControlsShow("$window at rest")
            whileDragging { moveUp ->
                repeat(TURN_STEPS) { step ->
                    moveUp(45f)
                    assertEquals("$window, step $step of a swipe", resting, assertControlsShow("$window, step $step of a swipe"))
                }
            }
            host.settle()
            host.assertQuestion(1)
            host.described(R.string.lore_action_add_to_queue).performClick()
            assertEquals("the buttons now belong to the next question", "episode-1", host.queuedEpisodes.last())

            host.node(LORE_NEXT_TAG).performClick()
            repeat(TURN_STEPS) { step ->
                fixture.compose.mainClock.advanceTimeBy(80)
                assertEquals("$window, step $step after the button", resting, assertControlsShow("$window, step $step after the button"))
            }
            host.settle()
            host.assertQuestion(2)
        }
    }

    @Test
    fun `the navigation bar wears the question's colours and follows a swipe to the next one's`() {
        fun bar() = host.navigation.movingColorsFor(LoreDeckHost.ENTRY)!!().primary
        fun shapeOf(look: LoreLook) = look.palette(dark = false).shape
        host.render()
        assertEquals(shapeOf(LoreLook.Why), bar())

        whileDragging { moveUp ->
            moveUp(180f)
            assertTrue("halfway between the two", bar() != shapeOf(LoreLook.Why) && bar() != shapeOf(LoreLook.How))
        }
        host.settle()
        assertEquals(shapeOf(LoreLook.How), bar())
        assertNull("nothing but the bar wears them", host.navigation.colorsFor(LoreDeckHost.ENTRY))

        host.show(LearnUiState.CaughtUp())
        assertEquals(shapeOf(LoreLook.Other), bar())
    }

    @Test
    fun `a short drag puts the question back, and pulling down on the first one checks for new ones`() {
        host.render()
        val refreshes = host.calls("refresh")
        drag(up = 50f)
        host.assertQuestion(0)
        assertEquals(0, host.calls("nextCuriosity"))

        drag(up = -400f)
        assertEquals(0, host.calls("previousCuriosity"))
        assertEquals(refreshes + 1, host.calls("refresh"))
    }

    @Test
    fun `the next button and screen reader actions turn the page once each`() {
        host.render()
        host.node(LORE_NEXT_TAG).performClick()
        // Pressed again while the page is still turning: that finishes the turn, it doesn't start another.
        fixture.compose.mainClock.advanceTimeBy(120)
        fixture.compose.onAllNodes(hasTestTag(LORE_NEXT_TAG))[0].performClick()
        host.settle()
        host.assertQuestion(1)
        assertEquals(1, host.calls("nextCuriosity"))

        val actions = host.question().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf(host.string(R.string.lore_next_question), host.string(R.string.lore_previous_question)), actions.map { it.label })
        fixture.compose.runOnUiThread { actions.last().action() }
        host.settle()
        host.assertQuestion(0)
        assertEquals(1, host.question().fetchSemanticsNode().config[SemanticsActions.CustomActions].size)
    }

    @Test
    fun `tapping a question turns it over to its hint, and its button, a tap or Back turn it back`() {
        host.render()
        val ways = listOf<() -> Unit>(
            { host.node(LORE_BACK_TAG).performClick() },
            { host.node(LORE_OPENED_TAG).performClick() },
            { fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() } },
        )
        for (turnBack in ways) {
            host.question().performClick()
            host.settle()
            host.node(LORE_OPENED_TAG).assertTextContains(HINT)
            assertFalse("the question isn't repeated", host.shows(LORE_QUESTION_TAG))
            assertTrue("the episode and the buttons stay", host.shows(LORE_SOURCE_TAG) && host.shows(LORE_NEXT_TAG))

            // It stays turned over through every window, also those that show the question side.
            for ((window, pane) in Windows + Windows.first()) {
                host.moveTo(window, pane)
                val turned = window !in NeverTurned
                assertEquals("$window", turned, host.exists(LORE_OPENED_TAG))
                assertEquals("$window", !turned, host.shows(LORE_QUESTION_TAG))
            }

            turnBack()
            host.settle()
            assertFalse(host.exists(LORE_OPENED_TAG))
            host.assertQuestion(0)
        }
        assertTrue(host.openedEpisodes.isEmpty())
    }

    @Test
    fun `tapping a question opens its episode where the hint already shows, or there is none`() {
        host.render()
        host.moveTo(TABLET)
        host.question().performClick()
        host.settle()
        host.moveTo(PHONE)
        host.show(LearnUiState.Success(LoreDeckHost.cards(explanation = null)))
        host.question().performClick()
        host.settle()
        assertFalse(host.exists(LORE_OPENED_TAG))
        assertEquals(listOf("episode-0", "episode-0"), host.openedEpisodes)
    }

    @Test
    fun `the row with the question names its episode first and opens it`() {
        host.render()
        for (window in listOf(PHONE, PHONE_LAND, TABLET)) {
            host.moveTo(window)
            host.openedEpisodes.clear()
            val texts = host.node(LORE_SOURCE_TAG).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            assertEquals("$window", "How we find our way", texts.first())
            assertTrue("$window: $texts", texts.last().endsWith("Curious world"))
            host.node(LORE_SOURCE_TAG).performClick()
            host.settle()
            assertEquals("$window", listOf("episode-0"), host.openedEpisodes)
        }
    }

    @Test
    fun `swiping turns the page the same way from a hint, and lands on the question's own side`() {
        host.render()
        for ((up, lands) in listOf(160f to 1, -160f to 0)) {
            host.question().performClick()
            host.settle()
            drag(up = up, tag = LORE_OPENED_TAG)
            assertFalse(host.exists(LORE_OPENED_TAG))
            host.assertQuestion(lands)
        }
        assertEquals(1, host.calls("nextCuriosity"))
        assertEquals(1, host.calls("previousCuriosity"))
    }

    @Test
    fun `a long pull on a hint goes back without checking for new ones`() {
        host.render()
        drag(up = 160f)
        host.question().performClick()
        host.settle()
        val refreshes = host.calls("refresh")
        drag(up = -650f, tag = LORE_OPENED_TAG)
        host.assertQuestion(0)
        assertEquals(refreshes, host.calls("refresh"))

        drag(up = 160f)
        host.assertQuestion(1)
    }

    @Test
    fun `a hint never scrolls and leaves its way back in reach, on every phone and text size`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(explanation = LONGEST_HINT))
        host.render(miniPlayer = true)
        host.question().performClick()
        for (scale in listOf(1f, 1.3f, 2f)) {
            host.fontScale.floatValue = scale
            for (window in listOf(PHONE, PHONE_SMALL)) {
                host.moveTo(window)
                val label = "$window text=$scale"
                host.node(LORE_OPENED_TAG).assertTextContains(LONGEST_HINT)
                val ranges = fixture.compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
                    .map { it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() }
                if (window == PHONE || scale < 2f) assertTrue("$label scrolls by $ranges", ranges.all { it == 0f })
                val (back, hint, play) = listOf(host.node(LORE_BACK_TAG), host.node(LORE_OPENED_TAG), host.described(R.string.lore_play_episode)).map(host::bounds)
                assertTrue("$label: way back $back", back.inside(host.rootBounds()) && back.height >= 47.5.dp)
                assertTrue("$label: the hint clears Play ($hint, $play)", hint.bottom <= play.top + 0.5.dp)
            }
        }
    }

    @Test
    fun `a deck that keeps or brings back the question just left can still be turned`() {
        host.render()
        drag(up = 160f)
        host.assertQuestion(1)
        host.show(LearnUiState.Success(LoreDeckHost.cards()))
        host.assertQuestion(0)

        host.moveOn = { host.state.value = LearnUiState.Success(LoreDeckHost.cards(explanation = "Another hint.")) }
        drag(up = 160f)
        host.assertQuestion(0)

        host.moveOn = host::toNext
        drag(up = 160f)
        host.assertQuestion(1)
    }

    @Test
    fun `a new deck that arrives while a page turns keeps its first question`() {
        host.render()
        drag(up = 160f, settles = false)
        fixture.compose.mainClock.advanceTimeBy(48)
        host.show(LearnUiState.Success(LoreDeckHost.cards().drop(2)))
        host.assertQuestion(2)
        assertEquals(0, host.calls("nextCuriosity"))

        drag(up = 160f)
        host.assertQuestion(3)
    }

    @Test
    fun `queueing stays on the question and counts once the player holds it, and the episode playing here can be paused`() {
        host.render()
        host.described(R.string.lore_action_add_to_queue).performClick()
        host.settle()
        assertEquals(listOf("episode-0"), host.queuedEpisodes)
        assertEquals(1, host.calls("askToQueue"))
        assertEquals("the app may still be asking about the queue already there", emptySet<String>(), host.heldByPlayer())
        host.queue("episode-0")
        assertEquals(setOf("episode-0"), host.heldByPlayer())
        host.described(R.string.lore_history_queued).assertIsNotEnabled()
        host.assertQuestion(0)

        host.play("episode-0", positionMs = 60_000, durationMs = 3_600_000)
        host.described(R.string.lore_pause_episode).assertExists()
        host.described(R.string.lore_action_add_to_queue).assertIsNotEnabled()
        host.play("another")
        host.described(R.string.lore_action_add_to_queue).assertIsEnabled()
        host.described(R.string.lore_play_episode).assertExists()
    }

    @Test
    fun `the question and its buttons stay whole and in reach through every window and text size`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(question = { if (it == 1) LONG_QUESTION else LoreDeckHost.questionAt(it) }))
        host.render(miniPlayer = true)
        host.node(LORE_NEXT_TAG).performClick()
        host.settle()
        for (scale in listOf(1f, 1.3f, 2f, 1f)) {
            host.fontScale.floatValue = scale
            for ((window, pane) in Windows + Windows.reversed()) {
                host.moveTo(window, pane)
                val label = "$window pane=$pane text=$scale"
                host.question().assertTextContains(LONG_QUESTION)
                val root = host.rootBounds()
                for (id in listOf(R.string.lore_play_episode, R.string.lore_action_add_to_queue, R.string.lore_next_question, R.string.lore_history)) {
                    val button = host.bounds(host.described(id).assertHasClickAction())
                    assertTrue("$label: ${host.string(id)} $button inside $root", button.inside(root))
                    assertTrue("$label: ${host.string(id)} is 48dp", button.width >= 47.5.dp && button.height >= 47.5.dp)
                }
                val question = host.bounds(host.question())
                assertTrue("$label: the question has room ($question)", question.inside(root) && question.height > 60.dp)
                val play = host.bounds(host.described(R.string.lore_play_episode))
                assertTrue("$label: the question clears Play ($question, $play)", question.bottom <= play.top + 0.5.dp || question.right <= play.left + 0.5.dp)
            }
        }
        assertEquals("no window change turned the page", 1, host.calls("nextCuriosity"))
        assertEquals(0, host.calls("previousCuriosity"))
    }

    @Test
    fun `reading positions survive windows that have no use for them`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(question = { LONG_QUESTION }, explanation = "A long hint of the answer. ".repeat(80)))
        host.render()

        // A question set on the page, by way of a window where it fits in its shape.
        host.fontScale.floatValue = 2f
        host.moveTo(SPLIT_HALF)
        val question = scrollDown()
        host.fontScale.floatValue = 1f
        host.moveTo(PHONE)
        host.fontScale.floatValue = 2f
        host.moveTo(SPLIT_HALF)
        assertEquals(question, scrolling().position, 0.5f)

        // The details beside the shape, by way of windows with no room or too little for them.
        host.fontScale.floatValue = 1f
        host.moveTo(TABLET)
        val beside = scrollDown()
        for (window in listOf(PHONE, PHONE_LAND)) {
            host.moveTo(window)
            host.moveTo(TABLET)
            assertEquals("by way of $window", beside, scrolling().position, 0.5f)
        }
    }

    @Test
    fun `a cover scrolled out of its place fades out before the next one shows`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(explanation = "A long hint of the answer. ".repeat(80)))
        host.render()
        host.moveTo(TABLET)
        val cover = host.bounds(host.node(LORE_SOURCE_TAG))
        scrollDown()
        val (x, y) = (cover.left + 100.dp).value.toInt() to (cover.top + 20.dp).value.toInt()

        fun artwork() = host.node(LoreDeckHost.ROOT).captureToImage().toPixelMap()[x, y]
        whileDragging { moveUp ->
            moveUp(200f)
            assertTrue("no second cover over what the listener scrolled to", artwork().red > 0.3f)
        }
        host.settle()
        host.assertQuestion(1)
        assertTrue("the next cover is in its place", apart(artwork(), Color(0xFF146478)) < 0.05f)
    }

    @Test
    fun `a hint that took the episode's place leaves before the next episode shows`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(question = { listOf("Why", "How", "What")[it % 3] + " now?" }, explanation = LONGEST_HINT))
        host.fontScale.floatValue = 2f
        host.render()
        host.moveTo(PHONE_SMALL)
        val row = host.bounds(host.node(LORE_SOURCE_TAG))
        host.question().performClick()
        host.settle()

        whileDragging(LORE_OPENED_TAG) { moveUp ->
            moveUp(HALF_TURN)
            val pixels = host.node(LoreDeckHost.ROOT).captureToImage().toPixelMap()
            val middle = ((row.top + row.bottom) / 2).value.toInt()
            val cover = pixels[(row.left + 28.dp).value.toInt(), middle]
            val page = pixels[2, middle]
            assertTrue("$cover on $page", apart(cover, page) < 0.05f)
        }
        host.settle()
        host.question().assertTextContains("How now?")
    }

    @Test
    fun `arrows leave when large text needs their room`() {
        host.state.value = LearnUiState.Success(LoreDeckHost.cards(question = { LONG_QUESTION }))
        host.render()
        assertTrue(host.exists(LORE_ARROW_UP_TAG))
        host.fontScale.floatValue = 2f
        host.settle()
        assertFalse(host.exists(LORE_ARROW_UP_TAG))
        host.fontScale.floatValue = 1f
        host.settle()
        assertTrue(host.exists(LORE_ARROW_UP_TAG))
    }

    @Test
    fun `caught up and failed pages keep their buttons in reach above the mini player`() {
        host.playerState.value = PlayerState(currentEpisode = Episode(id = "playing", title = "Playing", description = "", audioUrl = ""))
        host.state.value = LearnUiState.CaughtUp()
        host.render(miniPlayer = true)
        for (scale in listOf(1f, 2f)) {
            host.fontScale.floatValue = scale
            for ((window, pane) in Windows) {
                host.moveTo(window, pane)
                host.show(LearnUiState.CaughtUp())
                host.question().assertTextContains(host.string(R.string.lore_caught_up))
                val refreshes = host.calls("refresh")
                val opened = host.historyOpened
                tap(host.string(R.string.lore_check_new_cards))
                tap(host.string(R.string.lore_open_history))
                host.show(Failed)
                tap(host.string(R.string.explore_try_again))
                assertEquals("$window text=$scale", refreshes + 2, host.calls("refresh"))
                assertEquals("$window text=$scale", opened + 1, host.historyOpened)
            }
        }
    }

    @Test
    fun `the header stays in one place through every state, and loading is announced`() {
        host.render()
        for (window in listOf(PHONE, PHONE_LAND, TABLET, TABLET_PORTRAIT, DESKTOP)) {
            host.moveTo(window)
            val states = listOf(LearnUiState.Loading, LearnUiState.Success(LoreDeckHost.cards()), LearnUiState.CaughtUp(), Failed)
            val headers = (states + states.reversed()).map { state ->
                host.show(state)
                if (state == LearnUiState.Loading) {
                    host.node(LORE_LOADING_TAG).assertExists()
                    fixture.compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)).assertExists()
                }
                host.bounds(host.node(LORE_DECK_HEADER_TAG))
            }
            headers.forEach { assertEquals("$window header", headers.first(), it) }
        }
    }

    /** Holds a finger on the question for [checks], and lifts it even when one fails, so that failure is what the test reports. */
    private fun whileDragging(tag: String = LORE_QUESTION_TAG, checks: (moveUp: (Float) -> Unit) -> Unit) {
        val question = host.node(tag)
        question.performTouchInput { down(center) }
        try {
            checks { by ->
                question.performTouchInput { moveBy(Offset(0f, -by)) }
                fixture.compose.mainClock.advanceTimeByFrame()
            }
        } finally {
            question.performTouchInput { up() }
        }
    }

    /** The episode's cover and every button stand out from the page behind them; returns where they are. */
    private fun assertControlsShow(moment: String): List<DpRect> {
        val pixels = host.node(LoreDeckHost.ROOT).captureToImage().toPixelMap()
        val play = host.bounds(host.described(R.string.lore_play_episode))
        val queue = host.bounds(host.described(R.string.lore_action_add_to_queue))
        val next = host.bounds(host.node(LORE_NEXT_TAG))
        val episode = host.bounds(host.node(LORE_SOURCE_TAG))

        // The test window is one pixel to a dp.
        fun at(x: Dp, y: Dp) = pixels[x.value.toInt(), y.value.toInt()]
        val between = (play.right + queue.left) / 2
        val middle = (play.top + play.bottom) / 2
        val page = at(between, middle)
        mapOf(
            "Play" to at(play.left + 10.dp, middle),
            "Queue" to at((queue.left + queue.right) / 2, queue.top + 8.dp),
            "Next" to at(next.left + next.width * 0.18f, middle),
            "Cover" to at(episode.left + 28.dp, episode.top + minOf(episode.height / 2, 45.dp)),
        ).forEach { (name, colour) -> assertTrue("$name shows: $moment, $colour on $page", apart(colour, page) > 0.05f) }
        return listOf(play, queue, next, episode)
    }

    private fun apart(a: Color, b: Color): Float = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

    /** A steady drag of [up] dp over the shape, held still at the end so its speed doesn't count. */
    private fun drag(up: Float, tag: String = LORE_QUESTION_TAG, settles: Boolean = true) {
        host.node(tag).performTouchInput {
            down(center)
            repeat(DRAG_STEPS) {
                advanceEventTime(16)
                moveBy(Offset(0f, -up.dp.toPx() / DRAG_STEPS))
            }
            repeat(4) {
                advanceEventTime(50)
                move()
            }
            up()
        }
        if (settles) host.settle()
    }

    /** Scrolls the one thing on the page that can, and says how far it went. */
    private fun scrollDown(): Float {
        val node = scrolling()
        fixture.compose.runOnUiThread { node.config[SemanticsActions.ScrollBy].action?.invoke(0f, 40f) }
        host.settle()
        return scrolling().position.also { assertTrue("scrolled to $it", it > 0f) }
    }

    private fun scrolling(): SemanticsNode =
        fixture.compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
            .single { it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f }

    private val SemanticsNode.position: Float get() = config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun tap(text: String) {
        val node = fixture.compose.onNodeWithText(text)
        val button = host.bounds(node)
        assertTrue("$text $button sits inside ${host.rootBounds()}", button.inside(host.rootBounds()))
        node.performClick()
        host.settle()
    }

    private fun DpRect.inside(root: DpRect) =
        top >= root.top - 0.5.dp && bottom <= root.bottom + 0.5.dp && left >= root.left - 0.5.dp && right <= root.right + 0.5.dp

    private val DpRect.width get() = right - left
    private val DpRect.height get() = bottom - top

    private companion object {
        const val DRAG_STEPS = 12
        const val TURN_STEPS = 5

        /** In dp: the question being left has gone by then, and the next one has yet to come. */
        const val HALF_TURN = 145f
        const val LONG_QUESTION = "Why did a single faulty relay in a quiet substation leave fifty million people in the dark for days, and what did it teach engineers?"
        const val HINT = "Discover how memory and attention shape the places we call home."

        /** As long as Lore writes them: one sentence of 24 words. */
        const val LONGEST_HINT = "Follow the engineers who spent thirteen years untangling one faulty relay, and discover how a single forgotten switch left fifty million people without any electricity."
        val Failed = LearnUiState.Error(UiText.res(R.string.explore_load_failed_hint))

        /** Wide windows show the hint beside the shape, and a split-screen half has no room to turn it. */
        val NeverTurned = listOf(PHONE_LAND, SPLIT_HALF, FOLD_FLAT, FOLD_TABLETOP, GATE_599x479, GATE_600x480, TABLET)

        /** Phones, a split-screen half, folds with the lower half of a tabletop, both gates and tablets. */
        val Windows = listOf(
            PHONE to null,
            PHONE_SMALL to null,
            PHONE_LAND to null,
            SPLIT_HALF to null,
            COVER_443 to null,
            COVER_475 to null,
            UPRIGHT_BOOK to null,
            FOLD_FLAT to null,
            FOLD_TABLETOP to BoxloreLayoutBounds(80f, 336f, 932f, 650f),
            GATE_599x479 to null,
            GATE_600x480 to null,
            TABLET to null,
            TABLET_PORTRAIT to null,
        )
    }
}
