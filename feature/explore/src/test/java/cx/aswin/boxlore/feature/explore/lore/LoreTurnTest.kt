package cx.aswin.boxlore.feature.explore.lore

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
}
