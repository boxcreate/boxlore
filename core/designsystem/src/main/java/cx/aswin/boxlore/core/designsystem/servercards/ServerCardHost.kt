package cx.aswin.boxlore.core.designsystem.servercards

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardPlace
import kotlinx.coroutines.CoroutineScope

/**
 * What [ServerCardSlot] reads, provided once by the app's root for every window: the cards each
 * place shows now, and what a card's buttons, × and views do. Callbacks name the place the card was
 * drawn in.
 *
 * @property onOpen a button was tapped: `button` is its position, 0 for the main one.
 * @property onDismiss the × was tapped: the card hides everywhere at once.
 * @property onRestore Undo was tapped after [onDismiss].
 * @property onViewed the card was drawn; the host reports it at most once per card, rev and place a day.
 * @property undoScope outlives the screens, so an Undo offer survives its card's list item going away.
 */
@Stable
class ServerCardHost(
    private val cards: State<Map<ServerCardPlace, List<ServerCard>>>,
    val onOpen: (card: ServerCard, place: ServerCardPlace, button: Int) -> Unit,
    val onDismiss: (card: ServerCard, place: ServerCardPlace) -> Unit,
    val onRestore: (card: ServerCard, place: ServerCardPlace) -> Unit,
    val onViewed: (card: ServerCard, place: ServerCardPlace) -> Unit,
    val undoScope: CoroutineScope,
) {
    /** The cards [place] shows now, in order. Reading it in composition follows changes. */
    fun cardsFor(place: ServerCardPlace): List<ServerCard> = cards.value[place].orEmpty()
}

/** Provided by the app's root; null in previews, tests and any window without the app shell. */
val LocalServerCardHost = staticCompositionLocalOf<ServerCardHost?> { null }

/**
 * The snackbar host of the screen around a slot, where it already has one: hiding a card there
 * offers Undo. Without one a card just hides.
 */
val LocalServerCardSnackbarHost = staticCompositionLocalOf<SnackbarHostState?> { null }

/**
 * Whether [place] has a card to draw now, for lists that add the slot as its own item only then, so
 * an empty place takes no room and no list gap.
 */
@Composable
fun hasServerCards(place: ServerCardPlace): Boolean = LocalServerCardHost.current?.cardsFor(place)?.isNotEmpty() == true
