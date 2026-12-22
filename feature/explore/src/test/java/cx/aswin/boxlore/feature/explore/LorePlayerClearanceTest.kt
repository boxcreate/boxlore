package cx.aswin.boxlore.feature.explore

import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.component.NavigationStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LorePlayerClearanceTest {
    @Test
    fun `only floating player space is reclaimed`() {
        assertEquals(156.dp, lorePlayerClearance(156.dp, NavigationStyle.Floating, true, 0f))
        assertEquals(84.dp, lorePlayerClearance(156.dp, NavigationStyle.Floating, true, 1f))
        assertEquals(156.dp, lorePlayerClearance(156.dp, NavigationStyle.Classic, true, 1f))
        assertEquals(84.dp, lorePlayerClearance(84.dp, NavigationStyle.Floating, false, 1f))
    }
}
