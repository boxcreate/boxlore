package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import cx.aswin.boxlore.feature.home.components.TidyUpSnackbarEffect
import cx.aswin.boxlore.feature.home.components.UnfinishedCardUi
import cx.aswin.boxlore.feature.home.components.UnfinishedEpisodesSheet
import cx.aswin.boxlore.feature.home.components.UnfinishedListActions
import cx.aswin.boxlore.feature.home.components.UnfinishedQuestionSheet

/** The card [controller] wants on Home, or null when it is hidden. */
@Composable
internal fun rememberUnfinishedCard(controller: UnfinishedTidyUpController, ui: UnfinishedTidyUpUi): UnfinishedCardUi? =
    remember(controller, ui.showCard, ui.episodes, ui.totalRemainingMs) {
        if (!ui.showCard) {
            null
        } else {
            UnfinishedCardUi(
                episodes = ui.episodes,
                totalRemainingMs = ui.totalRemainingMs,
                onReview = controller::openList,
                onMarkAll = { controller.markAllPlayed(TidyUpSource.CARD) },
                onHide = controller::hideCard,
            )
        }
    }

/**
 * The tidy-up's sheets and Home snackbar: the unfinished episodes list, the one-time question and
 * the Undo snackbar on [homeSnackbar]. Its list scroll and in-list snackbar live here, above the
 * sheet, so they survive the sheet becoming a dialog and back; the list itself and the pending Undo
 * live in [controller], which outlives rotation.
 */
@Composable
internal fun UnfinishedTidyUpHost(
    controller: UnfinishedTidyUpController,
    ui: UnfinishedTidyUpUi,
    homeSnackbar: SnackbarHostState,
    listState: LazyListState = rememberLazyListState(),
) {
    val listSnackbar = remember { SnackbarHostState() }
    // A list opened again starts at the top; rotating an open list keeps its place.
    LaunchedEffect(ui.listOpen) { if (!ui.listOpen) listState.scrollToItem(0) }
    TidyUpSnackbarEffect(ui.homeSnack, homeSnackbar, controller::undo, controller::snackDone)
    if (ui.listOpen) {
        val actions = remember(controller) {
            UnfinishedListActions(
                onClose = controller::closeList,
                onAct = controller::act,
                onMarkAll = { controller.markAllPlayed(TidyUpSource.LIST) },
                onStartAllOver = controller::startAllOver,
                onUndo = controller::undo,
                onSnackDone = controller::snackDone,
            )
        }
        UnfinishedEpisodesSheet(ui, listState, listSnackbar, actions)
    }
    ui.question?.let { question ->
        UnfinishedQuestionSheet(question, onUndo = controller::undoFromQuestion, onAnswer = controller::answerQuestion)
    }
}
