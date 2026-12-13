package cx.aswin.boxlore.feature.info

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.feature.info.logic.FeedItem

/**
 * Whether the jump pill's target row is on screen or above it, so the pill is not needed.
 * [targetJumpIndex] is the row's index among [feedItems], or -1 when there is none; the list puts
 * [rowsBefore] rows before them ([jumpRowsBefore]).
 */
@Composable
internal fun rememberJumpTargetVisible(listState: LazyListState, feedItems: List<FeedItem>, targetJumpIndex: Int, rowsBefore: Int = JUMP_ROWS_BEFORE): State<Boolean> =
    remember(feedItems, listState, targetJumpIndex, rowsBefore) {
        derivedStateOf {
            if (targetJumpIndex == -1 || feedItems.isEmpty()) {
                true
            } else {
                val listIndex = targetJumpIndex + rowsBefore
                val visibleItems = listState.layoutInfo.visibleItemsInfo
                if (visibleItems.isEmpty()) {
                    true
                } else {
                    val firstVisible = visibleItems.firstOrNull()?.index ?: 0
                    val lastVisible = visibleItems.lastOrNull()?.index ?: 0
                    listIndex in firstVisible..lastVisible || firstVisible >= listIndex
                }
            }
        }
    }

/** False while the list scrolls down and true again once it scrolls up, so the jump pill gets out of the way. */
@Composable
internal fun rememberListScrollingUp(listState: LazyListState): State<Boolean> {
    val scrollingUp = remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        var lastIndex = listState.firstVisibleItemIndex
        var lastOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (currentIndex, currentOffset) ->
                when {
                    currentIndex > lastIndex -> scrollingUp.value = false
                    currentIndex < lastIndex -> scrollingUp.value = true
                    currentOffset > lastOffset -> scrollingUp.value = false
                    currentOffset < lastOffset -> scrollingUp.value = true
                }
                lastIndex = currentIndex
                lastOffset = currentOffset
            }
    }
    return scrollingUp
}

/** The hero and the toolbar, always before the episode rows. */
internal const val JUMP_ROWS_BEFORE = 2

/** Rows before the episode rows: [JUMP_ROWS_BEFORE], plus the server card row while it shows (never while searching). */
internal fun jumpRowsBefore(serverCardShown: Boolean, searching: Boolean): Int =
    JUMP_ROWS_BEFORE + if (serverCardShown && !searching) 1 else 0

/** How far the page's snackbar rises above the bar and mini player: over the Jump pill or the selection bar. */
internal fun snackbarLift(jumpPillVisible: Boolean, selectionActive: Boolean): Dp = when {
    jumpPillVisible -> 56.dp
    selectionActive -> 72.dp
    else -> 0.dp
}
