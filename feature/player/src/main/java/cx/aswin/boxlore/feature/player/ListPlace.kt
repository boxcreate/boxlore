package cx.aswin.boxlore.feature.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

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

    /** Keeps up with [list] until cancelled. */
    suspend fun follow(list: LazyListState, above: () -> Int) {
        snapshotFlow { (list.firstVisibleItemIndex - above()).coerceAtLeast(0) }.collect { row = it }
    }

    suspend fun awaitReset() {
        snapshotFlow { row }.first { it == 0 }
    }
}

/** A list with [above] items before its rows, starting at [place]; without one it starts at the top. */
@Composable
internal fun rememberListStateAt(place: ListPlace?, above: Int = 0): LazyListState =
    rememberSaveable(place, saver = LazyListState.Saver) { LazyListState(place?.index(above) ?: 0) }

/** The same, for a list that also keeps [place] up to date for as long as it shows. */
@Composable
internal fun rememberPlacedListState(place: ListPlace?, above: Int = 0): LazyListState {
    val list = rememberListStateAt(place, above)
    val itemsAbove by rememberUpdatedState(above)
    LaunchedEffect(list, place) { place?.follow(list) { itemsAbove } }
    return list
}
