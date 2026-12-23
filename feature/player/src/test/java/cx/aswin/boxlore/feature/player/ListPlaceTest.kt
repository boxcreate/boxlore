package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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

/** One place in a list of 40-pixel rows while layouts, with other items above the rows, take it over. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h400dp-mdpi")
class ListPlaceTest {
    @get:Rule val compose = createComposeRule()

    private val place = ListPlace()
    private var above by mutableIntStateOf(0)
    private var open by mutableStateOf(true)
    private lateinit var list: LazyListState

    private fun show() = compose.setContent {
        key(above) {
            list = rememberPlacedListState(place, above, open)
            LazyColumn(Modifier.height(200.dp), list) {
                items(above) { Box(Modifier.size(10.dp)) }
                items(60) { Box(Modifier.size(40.dp)) }
            }
        }
    }

    private fun scrollBy(pixels: Float) = compose.runOnIdle { list.dispatchRawDelta(pixels) }

    private fun assertPlace(expected: ListSpot) = compose.runOnIdle { assertEquals(expected, place.spot) }

    private fun assertList(row: Int, offset: Int) = compose.runOnIdle { assertEquals(row to offset, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset) }

    @Test
    fun `another layout starts at the same point of the same row`() {
        show()
        scrollBy(20 * 40f + 15f)
        assertPlace(ListSpot(20, 15))
        above = 2
        assertList(row = 22, offset = 15)
        assertPlace(ListSpot(20, 15))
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
