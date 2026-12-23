package cx.aswin.boxlore.feature.player.v2.logic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerStyleLayoutLogicTest {
    /** The page left on a 360 by 640 phone once its bars, the player's top row and the page's foot are taken. */
    private val smallPhone = PlayerStyleSpace(328f, 520f)

    /** The same for the upper half of a phone in split screen. */
    private val splitScreen = PlayerStyleSpace(380f, 334f)

    private fun total(look: PlayerLook, space: PlayerStyleSpace, section: PlayerStyleSection = PlayerStyleSection.Full): Float = when (look) {
        PlayerLook.SHAPES -> shapeBoardMetrics(space, section).total
        PlayerLook.HEADLINE -> headlineMetrics(space, section).total
        PlayerLook.STAGE -> stageMetrics(space, section).total
        PlayerLook.WHEEL -> wheelMetrics(space, section).total
        PlayerLook.STACK -> 0f
    }

    /** How far down the page the Play button ends. */
    private fun playEnd(look: PlayerLook, space: PlayerStyleSpace): Float = when (look) {
        PlayerLook.SHAPES -> shapeBoardMetrics(space, PlayerStyleSection.Full).run { coverRow + title + progress + cluster + gap * 3 }
        PlayerLook.HEADLINE -> headlineMetrics(space, PlayerStyleSection.Full).total
        PlayerLook.STAGE -> stageMetrics(space, PlayerStyleSection.Full).run { (if (compact) 0f else stage + gap) + title + progress + transport + gap * 2 }
        PlayerLook.WHEEL -> wheelMetrics(space, PlayerStyleSection.Full).run { total - wheelRegion * 0.28f }
        PlayerLook.STACK -> 0f
    }

    private val pages = PlayerLook.entries - PlayerLook.STACK

    @Test
    fun `every page fits a small phone, and only grows past one when the text is large`() {
        pages.forEach { look ->
            assertTrue(total(look, smallPhone) <= smallPhone.height + 0.5f, "$look needs ${total(look, smallPhone)}")
            assertTrue(total(look, smallPhone.copy(fontScale = 2f)).isFinite())
        }
    }

    @Test
    fun `Play stays in view in split screen`() {
        pages.forEach { look -> assertTrue(playEnd(look, splitScreen) <= splitScreen.height + 0.5f, "$look ends Play at ${playEnd(look, splitScreen)}") }
    }

    @Test
    fun `each half of an open book fits beside the other`() {
        val half = PlayerStyleSpace(360f, 640f)
        listOf(PlayerStyleSection.Heading, PlayerStyleSection.Transport).forEach { section ->
            pages.forEach { look -> assertTrue(total(look, half, section) <= half.height + 0.5f, "$look $section needs ${total(look, half, section)}") }
        }
    }

    @Test
    fun `parts get their least first, then grow together, then the gaps widen`() {
        val parts = listOf(FlexPart(100f, 200f), FlexPart(50f, 100f))
        assertEquals(listOf(100f, 50f), flexColumn(90f, parts).sizes)
        assertEquals(listOf(150f, 75f), flexColumn(233f, parts).sizes)
        val roomy = flexColumn(400f, parts, minGap = 8f, maxGap = 18f)
        assertEquals(listOf(200f, 100f), roomy.sizes)
        assertEquals(18f, roomy.gap)
    }

    @Test
    fun `the wheel leaves its corner buttons free`() {
        listOf(328f to 280f, 380f to 400f, 192f to 192f, 372f to 256f, 320f to 200f).forEach { (width, height) ->
            val wheel = wheelGeometry(width, height)
            val icon = wheel.target / 2f
            val fromMiddle = kotlin.math.hypot(wheel.width / 2f - icon, wheel.height / 2f - icon)
            assertTrue(fromMiddle - icon > wheel.diameter / 2f, "$width by $height")
            assertTrue(wheel.target >= MIN_TOUCH, "$width by $height")
            assertTrue(wheel.width <= width && wheel.height <= height, "$width by $height")
            // Each corner holds its icon, and neighbours never touch.
            assertTrue(wheel.cornerSide >= wheel.target && wheel.cornerSide * 2f < minOf(wheel.width, wheel.height), "$width by $height")
        }
    }

    @Test
    fun `Stack shows the player and at least one queued episode, without either covering the other`() {
        listOf(360f to 640f, 411f to 891f, 448f to 998f).forEach { (width, height) ->
            listOf(1f, 1.3f, 2f).forEach { scale ->
                val plan = stackPlan(StackFrame(width, height, topInset = 24f, bottomInset = 24f, fontScale = scale), queueSize = 8, queueHeight = 900f)
                assertTrue(plan.peeks >= 1)
                listOf(plan.closed, plan.open).forEach { it.assertTidy("$width by $height at $scale") }
                assertTrue(plan.open.height < plan.closed.height || plan.scrolls)
            }
        }
    }

    @Test
    fun `Stack peeks no more episodes than are queued, and scrolls when the window is too short`() {
        val phone = StackFrame(411f, 891f, topInset = 24f, bottomInset = 24f, fontScale = 1f)
        assertEquals(1, stackPlan(phone, queueSize = 1, queueHeight = 100f).peeks)
        assertFalse(stackPlan(phone, queueSize = 8, queueHeight = 800f).scrolls)
        assertTrue(stackPlan(phone.copy(height = 360f), queueSize = 8, queueHeight = 800f).scrolls)
    }

    @Test
    fun `Stack's open player leaves a short queue only the room it needs, and shrinks fully for a long one`() {
        listOf(360f to 640f, 411f to 891f, 448f to 998f).forEach { (width, height) ->
            listOf(1f, 1.3f, 2f).forEach { scale ->
                val frame = StackFrame(width, height, topInset = 24f, bottomInset = 24f, fontScale = scale)
                val smallest = stackPlan(frame, queueSize = 8, queueHeight = 5_000f).takeUnless { it.scrolls }?.open ?: return@forEach
                (1..8).forEach { size ->
                    val queue = size * frame.row * 1.2f
                    val plan = stackPlan(frame, size, queue)
                    val window = "$width by $height at $scale with $size"
                    plan.open.assertTidy(window)
                    assertEquals(maxOf(smallest.height, minOf(plan.closed.height, height - 24f - queue)), plan.open.height, 0.5f, window)
                }
            }
        }
    }

    private fun StackCard.assertTidy(window: String) {
        val below = if (titleBeside) listOfNotNull(cover, progress, transport) else listOfNotNull(cover, title, progress, transport)
        below.zipWithNext { above, next -> assertTrue(above.top + above.height <= next.top + 0.5f, "$window: $above over $next") }
        assertTrue(below.last().run { top + this.height } <= height + 0.5f, "$window: past the card's end")
        if (titleBeside) assertTrue(cover.left + cover.width < title.left, "$window: title over the cover")
    }

    @Test
    fun `the largest size that fits is found, or none`() {
        assertEquals(37f, largestFittingSize(20f, 60f) { it <= 37.4f })
        assertEquals(60f, largestFittingSize(20f, 60f) { true })
        assertNull(largestFittingSize(20f, 60f) { false })
    }
}
