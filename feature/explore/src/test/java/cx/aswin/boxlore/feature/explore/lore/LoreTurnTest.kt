package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.UserInput
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LoreTurnTest {
    private val page = LoreTurnPage("question", span = 400f, commit = 88f, hasBack = true)

    @Test
    fun `a drag turns the page once it is long enough or flicked`() {
        assertEquals(LoreWay.Next, loreWayFor(travel = 90f, velocity = 0f, page))
        assertEquals(LoreWay.Back, loreWayFor(travel = -90f, velocity = 0f, page))
        assertEquals(null, loreWayFor(travel = 80f, velocity = 0f, page))
        assertEquals(LoreWay.Next, loreWayFor(travel = 30f, velocity = 2_000f, page))
        assertEquals(LoreWay.Back, loreWayFor(travel = -30f, velocity = -2_000f, page))
    }

    @Test
    fun `a finger on its way back changes its mind`() {
        assertEquals(null, loreWayFor(travel = 200f, velocity = -2_000f, page))
        assertEquals(null, loreWayFor(travel = -200f, velocity = 2_000f, page))
    }

    @Test
    fun `the first question has nothing to go back to`() {
        assertEquals(null, loreWayFor(travel = -200f, velocity = -2_000f, page.copy(hasBack = false)))
    }

    @Test
    fun `a drag that scrolls the text stops at its end, and only the next one turns the page`() = runBlocking {
        var turning = false
        val turned = mutableListOf<Float>()
        val guard = LoreScrollGuard(
            turning = { turning },
            turnBy = { delta ->
                turned += delta
                delta
            },
        )
        val step = Offset(0f, -10f)
        val flick = Velocity(0f, -900f)

        // The text moves, then runs out: what is left of this drag and its speed goes no further.
        assertEquals(Offset.Zero, guard.onPostScroll(consumed = step, available = Offset.Zero, source = UserInput))
        assertEquals(step, guard.onPostScroll(consumed = Offset.Zero, available = step, source = UserInput))
        turning = true
        assertEquals(Offset.Zero, guard.onPreScroll(step, UserInput))
        turning = false
        assertEquals(flick, guard.onPostFling(Velocity.Zero, flick))

        // A drag that starts at the end is left for the page, and once it turns the page it does nothing else.
        assertEquals(Offset.Zero, guard.onPostScroll(consumed = Offset.Zero, available = step, source = UserInput))
        turning = true
        assertEquals(step, guard.onPreScroll(step, UserInput))
        assertEquals(listOf(step.y), turned)
        assertEquals(Velocity.Zero, guard.onPostFling(Velocity.Zero, flick))
    }
}
