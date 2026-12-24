package cx.aswin.boxlore.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the hub's layers close in on each other as the page scrolls. */
class LibraryFoldTest {
    private val fold = LibraryFold(listOf(80f, 20f, 20f, 20f))

    private fun moved(scroll: Int) = (0..4).map { fold.moved(it, scroll) }

    @Test
    fun `the first layer waits, the last follows the finger, and those between spread the rest`() {
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), moved(0))
        assertEquals(listOf(0f, 40f, 50f, 60f, 70f), moved(70))
        assertEquals(listOf(0f, 80f, 100f, 120f, 140f), moved(140))
        // Closed: from here on they move as one page.
        assertEquals(listOf(60f, 140f, 160f, 180f, 200f), moved(200))
    }

    @Test
    fun `no layer ever moves back or gets ahead of the one after it`() {
        (0..300).map(::moved).zipWithNext { before, after -> before.zip(after).forEach { (a, b) -> assertTrue(b >= a) } }
        (0..300).forEach { scroll -> moved(scroll).zipWithNext { above, below -> assertTrue(below >= above) } }
        // Without room to close, it is a plain page.
        assertEquals(35f, LibraryFold(emptyList()).moved(0, 35), 0f)
    }

    @Test
    fun `the status bar takes the layer that is under it, wherever the fold has put it`() {
        val starts = listOf(0, 320, 420, 520, 620)
        assertEquals(listOf(0, 0, 1, 4), listOf(0, 319, 320, 900).map { fold.layerAt(it, 0, starts) })
        // Closed, the second layer starts at 240, the third at 320.
        assertEquals(listOf(0, 1, 2), listOf(239, 240, 320).map { fold.layerAt(it, 140, starts) })
    }
}
