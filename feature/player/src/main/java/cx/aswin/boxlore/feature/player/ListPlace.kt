package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot

/** A list's first row in view, and how many pixels of it have scrolled away. */
internal data class ListSpot(val row: Int = 0, val offset: Int = 0) : Comparable<ListSpot> {
    override fun compareTo(other: ListSpot): Int = compareValuesBy(this, other, ListSpot::row, ListSpot::offset)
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
    fun inList(above: Int): ListSpot = if (spot == ListSpot()) spot else spot.copy(row = spot.row + above)

    /**
     * Keeps up with [list] until cancelled. A taller layout may run out of rows and show earlier ones
     * above the place; nobody scrolled there, so the place holds while the list rests at its end.
     */
    suspend fun follow(list: LazyListState, above: () -> Int) {
        snapshotFlow {
            val row = list.firstVisibleItemIndex - above()
            val now = if (row < 0) ListSpot() else ListSpot(row, list.firstVisibleItemScrollOffset)
            now.takeIf { shown } to list.canScrollForward
        }.collect { (now, hasMore) -> if (now != null && (hasMore || now > spot)) spot = now }
    }
}

/**
 * A list with [above] items before its rows that starts at [place] and keeps it up to date, or starts
 * at the top without one. A list that is not [open] shows its first rows and leaves the place alone.
 */
@Composable
internal fun rememberPlacedListState(place: ListPlace?, above: Int = 0, open: Boolean = true): LazyListState {
    val list = rememberSaveable(place, saver = LazyListState.Saver) {
        val start = Snapshot.withoutReadObservation { place?.takeIf { open }?.inList(above) } ?: ListSpot()
        LazyListState(start.row, start.offset)
    }
    val itemsAbove by rememberUpdatedState(above)
    var rollingBack by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, place, open) {
        if (open) {
            // Opened again before it had rolled all the way back.
            if (rollingBack) list.scrollToItem(0)
            rollingBack = false
            place?.follow(list) { itemsAbove }
        } else {
            rollingBack = true
            list.animateScrollToItem(0)
            rollingBack = false
        }
    }
    return list
}
