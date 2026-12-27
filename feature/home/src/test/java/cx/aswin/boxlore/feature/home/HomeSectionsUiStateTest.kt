package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.SaverScope
import cx.aswin.boxlore.feature.home.components.DailyBriefingCardState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Home's sections keep through process death, and what an app update does with an older saved layout. */
class HomeSectionsUiStateTest {
    private fun save(sections: HomeSectionsUiState): Any = with(HomeSectionsUiState.Saver) { SaverScope { true }.save(sections) }!!

    @Test
    fun `every section comes back where it was`() {
        val brief = HomeSectionsUiState.briefKey("in", "2026-12-24")
        val saved =
            save(
                HomeSectionsUiState(
                    dailyRail = LazyListState(1, 11),
                    offlineRail = LazyListState(2, 22),
                    briefKey = brief,
                    briefStep = DailyBriefingCardState.CONFIRM_DISMISS,
                    briefExpanded = true,
                    pinMenuShowId = "show-7",
                    heroIndex = 3,
                    heroPromoSlot = 4,
                    heroPromoAtEnd = true,
                ),
            )

        val restored = HomeSectionsUiState.Saver.restore(saved)!!

        assertEquals(1 to 11, restored.dailyRail.firstVisibleItemIndex to restored.dailyRail.firstVisibleItemScrollOffset)
        assertEquals(2 to 22, restored.offlineRail.firstVisibleItemIndex to restored.offlineRail.firstVisibleItemScrollOffset)
        assertEquals(DailyBriefingCardState.CONFIRM_DISMISS, restored.briefStep(brief))
        assertTrue(restored.briefExpanded(brief))
        assertEquals("show-7", restored.pinMenu.value)
        assertEquals(3, restored.heroIndex.intValue)
        assertEquals(4, restored.heroPromoSlot)
        // The slide being at the hero's end has no reader of its own, so the whole saved list is compared too.
        assertEquals(saved, save(restored))
    }

    @Test
    fun `an older saved layout is dropped instead of misread`() {
        val older = arrayListOf<Any?>(1, 11, 2, 22, arrayListOf("show-7"), arrayListOf(120), null, "NORMAL", false, true, null, 3, 4, true)

        assertNull(HomeSectionsUiState.Saver.restore(older))
    }
}
