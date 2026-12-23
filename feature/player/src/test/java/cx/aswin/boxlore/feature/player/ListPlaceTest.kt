package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One place in a list while layouts, with other items above rows of another height, take it over. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h400dp-mdpi")
class ListPlaceTest {
    private data class Layout(val above: Int, val rowHeight: Int)

    @get:Rule val compose = createComposeRule()

    private val place = ListPlace()
    private var layout by mutableStateOf(Layout(above = 0, rowHeight = 40))
    private var open by mutableStateOf(true)
    private lateinit var list: LazyListState

    /** As in the app, a layout that comes back is given what it had saved. */
    private fun show() = compose.setContent {
        val (above, rowHeight) = layout
        rememberSaveableStateHolder().SaveableStateProvider(above) {
            list = rememberPlacedListState(place, above, open)
            LazyColumn(Modifier.height(200.dp), list, PaddingValues(top = 20.dp)) {
                items(above) { Box(Modifier.size(0.dp)) }
                items(60) { Box(Modifier.size(rowHeight.dp)) }
            }
        }
    }

    private fun scrollBy(pixels: Float) = compose.runOnIdle { list.dispatchRawDelta(pixels) }

    private fun assertPlace(expected: ListSpot) = compose.runOnIdle { assertEquals(expected, place.spot) }

    private fun assertList(row: Int, offset: Int) = compose.runOnIdle { assertEquals(row to offset, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset) }

    @Test
    fun `another layout starts at the same point of the same row`() {
        show()
        scrollBy(20 * 40f + 30f)
        assertPlace(ListSpot(20, 0.75f))
        listOf(Layout(2, 20), Layout(0, 80), Layout(1, 40)).forEach { next ->
            layout = next
            assertList(row = 20 + next.above, offset = next.rowHeight * 3 / 4)
            assertPlace(ListSpot(20, 0.75f))
        }
        scrollBy(-20 * 40f)
        layout = Layout(2, 20)
        assertList(row = 2, offset = 15)
    }

    @Test
    fun `a list opened again while it rolls back starts at its first row`() {
        show()
        scrollBy(40 * 40f)
        assertList(row = 40, offset = 0)
        compose.mainClock.autoAdvance = false
        open = false
        compose.runOnUiThread { Snapshot.sendApplyNotifications() }
        repeat(6) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("${list.firstVisibleItemIndex}", list.firstVisibleItemIndex in 1..39)
        open = true
        compose.mainClock.autoAdvance = true
        assertList(row = 0, offset = 0)
        assertPlace(ListSpot())
    }

    @Test
    fun `a list still scrolling as it leaves does not bring its place back`() {
        show()
        scrollBy(20 * 40f)
        compose.runOnIdle { place.show(false) }
        scrollBy(5 * 40f)
        assertPlace(ListSpot())
        compose.runOnIdle { place.show(true) }
        assertPlace(ListSpot(25))
    }
}
