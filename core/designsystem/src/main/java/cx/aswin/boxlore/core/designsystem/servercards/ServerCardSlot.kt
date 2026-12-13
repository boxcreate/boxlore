package cx.aswin.boxlore.core.designsystem.servercards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R
import cx.aswin.boxlore.core.designsystem.layout.boxloreReadingColumn
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The cards boxlore's server put in [place], drawn in order ([ServerCard]); nothing, taking no room,
 * when there are none or no [LocalServerCardHost]. Each card follows the screen's content column and
 * is capped at [SERVER_CARD_MAX_WIDTH_DP] on wide windows. In the player a card stays calm: neutral
 * colours and no picture. Lore draws no picture either ([drawsPicture]), so its deck keeps the room.
 *
 * The × hides the card everywhere at once; where the screen has a snackbar host
 * ([LocalServerCardSnackbarHost]) a short Undo follows.
 */
@Composable
fun ServerCardSlot(place: ServerCardPlace, modifier: Modifier = Modifier) {
    val host = LocalServerCardHost.current ?: return
    val cards = host.cardsFor(place)
    if (cards.isEmpty()) return
    val snackbar = LocalServerCardSnackbarHost.current
    val hidden = stringResource(R.string.server_card_hidden)
    val undo = stringResource(R.string.server_card_undo)
    Column(
        modifier.boxloreReadingColumn(SERVER_CARD_MAX_WIDTH_DP).testTag(serverCardSlotTag(place)),
        verticalArrangement = Arrangement.spacedBy(SERVER_CARD_GAP),
    ) {
        cards.forEach { card ->
            key(card.id) {
                LaunchedEffect(card.id, card.rev, place) { host.onViewed(card, place) }
                ServerCardView(
                    card = card,
                    calm = place == ServerCardPlace.PLAYER,
                    picture = place.drawsPicture,
                    onButton = { button -> host.onOpen(card, place, button) },
                    onDismiss = {
                        host.onDismiss(card, place)
                        snackbar?.let { offerUndo(host.undoScope, it, hidden, undo) { host.onRestore(card, place) } }
                    },
                )
            }
        }
    }
}

/**
 * Shows "Card hidden" with Undo on [snackbar], in [scope] so it outlives the card's own list item. It
 * gives up after [UNDO_WAIT_MS] in case the screen and its snackbar host went away meanwhile.
 */
private fun offerUndo(scope: CoroutineScope, snackbar: SnackbarHostState, message: String, undo: String, onUndo: () -> Unit) {
    scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = withTimeoutOrNull(UNDO_WAIT_MS) { snackbar.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short) }
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}

/**
 * A lazy list keeps its first item's key in place when an item is added above it, so cards that
 * arrive above a screen's first item would start off screen. Call it where [added] decides that
 * item: when the cards come while the list sits at its very top ([atTop], read without watching the
 * scroll), [showTop] runs in the same frame, before the list measures the new item.
 */
@Composable
fun KeepTopCardsInView(added: Boolean, atTop: () -> Boolean, showTop: () -> Unit) {
    val before = remember { AddedBefore(added) }
    if (added && !before.added && Snapshot.withoutReadObservation(atTop)) showTop()
    SideEffect { before.added = added }
}

private class AddedBefore(var added: Boolean)

/** Whether cards in this place draw their picture: not in the player or above Lore's deck. */
val ServerCardPlace.drawsPicture: Boolean get() = this != ServerCardPlace.PLAYER && this != ServerCardPlace.LORE

/** The test tag of [place]'s slot. */
fun serverCardSlotTag(place: ServerCardPlace): String = "server_cards_${place.wire}"

/** A card's widest on wide windows, as other Home cards are capped. */
const val SERVER_CARD_MAX_WIDTH_DP = 640f

private val SERVER_CARD_GAP = 12.dp

/** A short snackbar lasts 4 s; past this the screen has gone. */
private const val UNDO_WAIT_MS = 8_000L
