package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

/**
 * How far a list was read, kept while a folded, turned or resized window swaps the layout that shows
 * it. Layouts put different items above the rows, so the place counts the rows alone.
 */
@Stable
internal class ListPlace {
    var row by mutableIntStateOf(0)
        private set

    fun reset() {
        row = 0
    }

    /** Where the place is in a list with [above] items before its rows; at the first row those show too. */
    fun index(above: Int): Int = if (row == 0) 0 else row + above

    /**
     * Keeps up with [list] until cancelled. A taller layout may run out of rows and show earlier ones
     * above the place; nobody scrolled there, so the place holds while the list rests at its end.
     */
    suspend fun follow(list: LazyListState, above: () -> Int) {
        snapshotFlow { (list.firstVisibleItemIndex - above()).coerceAtLeast(0) to list.canScrollForward }
            .collect { (first, hasMore) -> if (hasMore || first > row) row = first }
    }
}

/**
 * A list with [above] items before its rows that starts at [place] and keeps it up to date, or starts
 * at the top without one. A list that is not [open] shows its first rows and leaves the place alone.
 */
@Composable
internal fun rememberPlacedListState(place: ListPlace?, above: Int = 0, open: Boolean = true): LazyListState {
    val list = rememberSaveable(place, saver = LazyListState.Saver) { LazyListState(place?.index(above).takeIf { open } ?: 0) }
    val itemsAbove by rememberUpdatedState(above)
    var wasOpen by remember(list) { mutableStateOf(open) }
    LaunchedEffect(list, place, open) {
        val closes = wasOpen && !open
        wasOpen = open
        if (open) place?.follow(list) { itemsAbove }
        if (closes) list.animateScrollToItem(0)
    }
    return list
}
