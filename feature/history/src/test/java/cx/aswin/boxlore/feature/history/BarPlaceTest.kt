package cx.aswin.boxlore.feature.history

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** When the bar takes the header's colour, shows the title, and stands on the page. */
class BarPlaceTest {
    @Test
    fun theBarFollowsTheHeaderUnderIt() {
        val place = { offset: Int? -> BarPlace.of(scrolled = false, offset = offset, size = 600, barPx = 100, titlePx = 40) }

        assertEquals(BarPlace.HEADER, place(0))
        assertEquals(BarPlace.HEADER, place(-39))
        // The header's own title is under the bar now.
        assertEquals(BarPlace.HEADER_SCROLLED, place(-40))
        assertEquals(BarPlace.HEADER_SCROLLED, place(-499))
        // The header's foot has reached the bar's.
        assertEquals(BarPlace.PAGE, place(-500))
        assertEquals(BarPlace.PAGE, BarPlace.of(scrolled = true, offset = null, size = 0, barPx = 100, titlePx = 40))
        // Before the list is measured, a page opens at its header.
        assertEquals(BarPlace.HEADER, place(null))
    }
}
