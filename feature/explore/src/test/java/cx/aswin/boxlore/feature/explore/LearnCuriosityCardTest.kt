package cx.aswin.boxlore.feature.explore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LearnCuriosityCardTest {
    @Test
    fun `blank episode artwork does not hide valid show artwork`() {
        assertEquals(listOf("feed"), loreArtworkSources("  ", " feed "))
        assertEquals(listOf("same"), loreArtworkSources("same", "same"))
        assertEquals(emptyList<String>(), loreArtworkSources(null, ""))
    }

    @Test
    fun `episode length rounds up to whole minutes and is left out when unknown`() {
        assertEquals(60, loreDurationMinutes(3_600))
        assertEquals(1, loreDurationMinutes(1))
        assertEquals(2, loreDurationMinutes(61))
        assertEquals(35_791_395, loreDurationMinutes(Int.MAX_VALUE))
        assertEquals(null, loreDurationMinutes(0))
        assertEquals(null, loreDurationMinutes(-5))
    }
}
