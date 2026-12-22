package cx.aswin.boxlore.feature.player.v2

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the sheet once for the host's open request ([PlayerSheetLayout.expandTrigger]). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerSheetExternalExpansion(
    sheetState: AnchoredDraggableState<PlayerSheetValue>,
    expandTrigger: Long,
    onHandled: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val currentOnHandled by rememberUpdatedState(onHandled)
    LaunchedEffect(expandTrigger) {
        if (expandTrigger > 0L) {
            // The expansion runs in the sheet's own scope: clearing the request restarts this effect.
            scope.launch {
                try {
                    sheetState.animateTo(PlayerSheetValue.Expanded)
                } finally {
                    // Handled once it settles or a drag takes over. A sheet that leaves composition
                    // first keeps the request, so the sheet composed next opens the player instead.
                    if (scope.isActive) currentOnHandled(expandTrigger)
                }
            }
        }
    }
}

/**
 * Collapses the open sheet when the host sets [PlayerPresentationController.expanded] to false, as a link
 * opening a page does, so the page shows instead of opening hidden under the player. Each collapse runs in
 * its own job: Back, a drag or an open request taking the sheet over cuts that collapse short, never this
 * watch. The sheet still counts as open until whatever took over settles it, so the host's next close
 * applies too.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerSheetHostCollapse(sheetState: AnchoredDraggableState<PlayerSheetValue>, presentation: PlayerPresentationController?) {
    if (presentation == null) return
    val scope = rememberCoroutineScope()
    LaunchedEffect(sheetState, presentation) {
        snapshotFlow { presentation.expanded }.collect { expanded ->
            if (!expanded && sheetState.currentValue == PlayerSheetValue.Expanded) {
                scope.launch {
                    try {
                        sheetState.animateTo(PlayerSheetValue.Collapsed)
                    } catch (exception: CancellationException) {
                        // A sheet leaving composition keeps the host's close for the sheet composed next.
                        if (scope.isActive && sheetState.currentValue == PlayerSheetValue.Expanded) presentation.expanded = true
                        throw exception
                    }
                }
            }
        }
    }
}

/**
 * Back collapses the open sheet, following the gesture from its first movement. Its handler registers again each time the full
 * player starts to show, in the same frame and just before the full player's own handlers (transcript,
 * video). A page underneath that registered its Back while the sheet was closed, such as Settings or
 * Echo, would otherwise outrank it and close hidden under the player.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerSheetPredictiveBack(
    fullPlayerComposed: Boolean,
    enabled: Boolean,
    sheetState: AnchoredDraggableState<PlayerSheetValue>,
    collapsedTargetY: Float,
) {
    val openings = remember { FullPlayerOpenings() }
    key(openings.count(fullPlayerComposed)) {
        PredictiveBackHandler(enabled = enabled) { progress ->
            try {
                progress.collect { backEvent ->
                    val target = collapsedTargetY * BACK_PREVIEW_FRACTION * BackPreviewEasing.transform(backEvent.progress)
                    // Its own drag, so it stops a spring still settling the sheet (the player just opened, or a
                    // swipe was just let go). That spring would write its position over the preview every frame.
                    sheetState.anchoredDrag(MutatePriority.UserInput) { dragTo(target) }
                }
                sheetState.animateTo(PlayerSheetValue.Collapsed)
            } catch (exception: CancellationException) {
                withContext(NonCancellable) {
                    sheetState.animateTo(PlayerSheetValue.Expanded)
                }
                throw exception
            }
        }
    }
}

/** How far down a full back swipe pulls the open player before it is let go. */
private const val BACK_PREVIEW_FRACTION = 0.2f

/** Material's back-preview curve: most of the movement comes early, so the player answers the finger at once. */
private val BackPreviewEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/**
 * Counts the times the full player started to show. It is read while composing, so the new Back handler
 * registers in the frame the full player first composes; it never changes as the player closes, so a
 * collapse under way is never cut short.
 */
private class FullPlayerOpenings {
    private var shown = false
    private var openings = 0

    fun count(fullPlayerComposed: Boolean): Int {
        if (fullPlayerComposed && !shown) openings++
        shown = fullPlayerComposed
        return openings
    }
}
