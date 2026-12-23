package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** A list's first row in view, and the share of it that has scrolled away: the same row is taller in one layout than in another. */
internal data class ListSpot(val row: Int = 0, val share: Float = 0f) : Comparable<ListSpot> {
    override fun compareTo(other: ListSpot): Int = compareValuesBy(this, other, ListSpot::row, ListSpot::share)
}

/**
 * How far a list was read, kept while a folded, turned or resized window swaps the layout that shows
 * it. Layouts put different items above the rows, so the place counts the rows alone.
 */
@Stable
internal class ListPlace {
    var spot by mutableStateOf(ListSpot())
        private set
    private var shown by mutableStateOf(true)

    fun moveTo(next: ListSpot) {
        spot = next
    }

    /**
     * Whether any layout [shows] the list. Once none does the place is let go, and a list that is
     * still gliding while it fades out can't bring it back.
     */
    fun show(shows: Boolean) {
        shown = shows
        if (!shows) spot = ListSpot()
    }

    /** The place in a list with [above] items before its rows; at the very first row those show too. */
    fun index(above: Int): Int = if (spot == ListSpot()) 0 else spot.row + above

    /**
     * Keeps up with [list] until cancelled. A taller layout may run out of rows and show earlier ones
     * above the place; nobody scrolled there, so the place holds while the list rests at its end.
     */
    suspend fun follow(list: LazyListState, above: () -> Int) {
        takeUp(list, above)
        snapshotFlow { spotIn(list, above()).takeIf { shown } to list.canScrollForward }
            .collect { (now, hasMore) -> if (now != null && (hasMore || now > spot)) spot = now }
    }

    /** Scrolls a list that starts at the place's row past the share already read, once it is known how tall the row is here. */
    private suspend fun takeUp(list: LazyListState, above: () -> Int) {
        val start = spot
        if (start.share == 0f) return
        val row = start.row + above()
        val size = snapshotFlow { list.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }.firstOrNull { it.index == row }?.size ?: return
        if (!list.isScrollInProgress) list.requestScrollToItem(row, (size * start.share).roundToInt())
    }

    private fun spotIn(list: LazyListState, above: Int): ListSpot? {
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex } ?: return null
        val row = first.index - above
        return if (row < 0) ListSpot() else ListSpot(row, if (first.size > 0) list.firstVisibleItemScrollOffset.toFloat() / first.size else 0f)
    }
}

/**
 * A list with [above] items before its rows that starts at [place] and keeps it up to date, or a list
 * of its own without one. A list that is not [open] shows its first rows and leaves the place alone.
 */
@Composable
internal fun rememberPlacedListState(place: ListPlace?, above: Int = 0, open: Boolean = true): LazyListState {
    if (place == null) return rememberLazyListState()
    // The place is saved with the player. A list saved as well would bring back where its own layout last left it.
    val list = remember(place) { LazyListState(if (open) Snapshot.withoutReadObservation { place.index(above) } else 0) }
    val itemsAbove by rememberUpdatedState(above)
    var rollingBack by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, open) {
        if (open) {
            // Opened again before it had rolled all the way back.
            if (rollingBack) list.requestScrollToItem(0)
            rollingBack = false
            place.follow(list) { itemsAbove }
        } else {
            rollingBack = true
            list.animateScrollToItem(0)
            rollingBack = false
        }
    }
    return list
}
