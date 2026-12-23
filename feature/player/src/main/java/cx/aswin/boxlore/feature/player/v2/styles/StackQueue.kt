package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.ArtworkCardColors
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.artworkCardColors
import cx.aswin.boxlore.core.designsystem.theme.cachedArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.designsystem.theme.loadArtworkPalette
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.feature.player.ListPlace
import cx.aswin.boxlore.feature.player.QueueEmptyState
import cx.aswin.boxlore.feature.player.QueueSheetActions
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.SameShowContinuationBanner
import cx.aswin.boxlore.feature.player.SameShowContinuationBannerDefaults
import cx.aswin.boxlore.feature.player.isOffered
import cx.aswin.boxlore.feature.player.queueReorderIndex
import cx.aswin.boxlore.feature.player.rememberPlacedListState
import cx.aswin.boxlore.feature.player.v2.logic.PLAYER_STYLE_MAX_WIDTH
import cx.aswin.boxlore.feature.player.v2.logic.queueSourceLabel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Where a layout of Stack keeps the queue: in its page, always open beside the player, or, too short for either, on a sheet. */
internal enum class StackQueuePlace { Page, Beside, Sheet }

/** The queue under the Stack player, and what can be done with it. */
internal data class StackQueueModel(
    val open: Boolean = false,
    val onOpenChange: (Boolean) -> Unit = {},
    val actions: QueueSheetActions = QueueSheetActions({}, {}, {}),
    val smartQueueEnabled: Boolean = true,
    /** Shown after the last card, such as a message from boxlore. */
    val after: @Composable () -> Unit = {},
    /** The layout on screen says where it keeps the queue. */
    val onPlace: (StackQueuePlace) -> Unit = {},
    /** How far the queue was read, kept when another layout takes it over. */
    val place: ListPlace? = null,
)

/** How the pile of cards lies: [peeks] cards of [rowHeight] show while it is closed; [beside] the player it stands on its own, under its name. */
internal data class StackPile(val peeks: Int, val rowHeight: Dp, val bottomInset: Dp, val beside: Boolean = false) {
    fun shows(index: Int, open: Boolean): Boolean = open || index < peeks

    /** The last card in view, or of the open queue's [size], runs on to the foot of the page. */
    fun runsOn(index: Int, open: Boolean, size: Int): Boolean = !beside && index == (if (open) size else minOf(peeks, size)) - 1
}

/** What the open queue's items were found to take, in dp, so the player can leave a short queue only the room it needs. */
@Stable
internal class StackQueueHeights(private val row: Float) {
    private val found = mutableStateMapOf<String, Float>()

    /** Notes the height the item is heading for, not each step of its way there. */
    fun of(key: String, density: Density): Modifier = Modifier.onSizeChanged { found[key] = it.height / density.density }

    /** An episode that has not been on screen yet counts as one plain row. */
    fun total(model: PlayerStyleModel, queue: StackQueueModel): Float {
        val lead = (if (queue.showsBanner(model)) found[STACK_CONTINUATION] ?: 0f else 0f) + (if (model.upNext.isEmpty()) found[STACK_EMPTY] ?: row else 0f)
        return lead + model.upNext.fold(0f) { sum, episode -> sum + (found[episode.id] ?: row) } + (found[STACK_AFTER] ?: AFTER_LEAST)
    }
}

private const val STACK_CONTINUATION = "stack_continuation"
private const val STACK_EMPTY = "stack_empty"
private const val STACK_AFTER = "stack_after"

/** The room round what follows the last card, there even when nothing does. */
private const val AFTER_LEAST = 24f

private fun StackQueueModel.showsBanner(model: PlayerStyleModel): Boolean = open && model.state.sameShowContinuation.isOffered

/** How far each card reaches up behind the one above it, so its colour fills that card's round corners. */
internal val STACK_CORNER = 44.dp

/**
 * The queue as overlapping cards: the player covers the first one's top, and each card the next one's.
 */
@Composable
internal fun StackQueueList(model: PlayerStyleModel, queue: StackQueueModel, pile: StackPile, modifier: Modifier, heights: StackQueueHeights = remember(pile.rowHeight) { StackQueueHeights(pile.rowHeight.value) }) {
    val episodes = model.upNext
    val showsBanner = queue.showsBanner(model)
    val density = LocalDensity.current
    // The pile's name is an item even where it is left out, so a place in the list means the same in every layout.
    val headerItems = if (showsBanner) 2 else 1
    val listState = rememberPlacedListState(queue.place, headerItems, queue.open)
    val dragStart = remember { mutableIntStateOf(-1) }
    var draggedId by remember { mutableStateOf<String?>(null) }
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        if (episodes.isNotEmpty()) queue.actions.onMove(queueReorderIndex(from.index, headerItems, episodes.size), queueReorderIndex(to.index, headerItems, episodes.size))
    }
    // While the last card is being moved, the one before it reaches the page's foot.
    val lying = episodes.size - if (draggedId != null && episodes.lastOrNull()?.id == draggedId) 1 else 0
    val padding = if (pile.beside) PaddingValues(bottom = pile.bottomInset + 24.dp) else PaddingValues(top = STACK_CORNER, bottom = pile.bottomInset)
    LazyColumn(modifier.fillMaxSize(), listState, padding, userScrollEnabled = queue.open) {
        stackLead(model, queue, pile, heights, density)
        itemsIndexed(episodes, key = { _, episode -> episode.id }) { index, episode ->
            val lifted = draggedId == episode.id
            // The upper card covers the lower one, and a card being moved covers them all. A card is solid
            // from the start: it comes out from under the others, and through a faint one the page would show.
            ReorderableItem(reorder, key = episode.id, modifier = Modifier.zIndex(if (lifted) LIFTED else -index.toFloat()), animateItemModifier = Modifier.animateItem(fadeInSpec = null)) { isDragging ->
                val look = StackRowLook(
                    colors = rememberQueueCardColors(episode, index, model),
                    height = pile.rowHeight,
                    open = queue.open,
                    lifted = isDragging,
                    reachesUp = index > 0 || !(pile.beside || showsBanner),
                    runsOn = pile.runsOn(index, queue.open, lying),
                    measured = if (queue.open) heights.of(episode.id, density) else Modifier,
                )
                val grip = Modifier.draggableHandle(
                    onDragStarted = {
                        dragStart.intValue = index
                        draggedId = episode.id
                    },
                    onDragStopped = {
                        val from = dragStart.intValue
                        dragStart.intValue = -1
                        draggedId = null
                        val to = model.upNext.indexOfFirst { it.id == episode.id }
                        if (from != -1 && to != -1) queue.actions.onDragEnd(episode.id, from, to)
                    },
                )
                StackQueueRow(episode, look.copy(grip = grip), queue.actions, if (pile.shows(index, queue.open)) Modifier else Modifier.clearAndSetSemantics {})
            }
        }
        if (queue.open) item(key = STACK_AFTER) { Box(heights.of(STACK_AFTER, density).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { queue.after() } }
    }
}

/** What stands above the cards: the pile's name, the offer of more from this show, or word that nothing is queued. */
private fun LazyListScope.stackLead(model: PlayerStyleModel, queue: StackQueueModel, pile: StackPile, heights: StackQueueHeights, density: Density) {
    item(key = "stack_title") {
        if (pile.beside) {
            Text(upNextLabel(model.upNext.size), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp), color = model.colors.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = GoogleSansWeight.semiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (queue.showsBanner(model)) {
        item(key = STACK_CONTINUATION) {
            Box(heights.of(STACK_CONTINUATION, density).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                SameShowContinuationBanner(model.state.sameShowContinuation, queue.actions.onAddSameShowEpisodes, queue.actions.onDismissSameShowBanner, model.colors, Modifier.widthIn(max = PLAYER_STYLE_MAX_WIDTH.dp), queue.actions.onEpisodeInfoClick)
            }
        }
    }
    if (model.upNext.isEmpty()) {
        item(key = STACK_EMPTY) {
            if (queue.open) Box(heights.of(STACK_EMPTY, density)) { QueueEmptyState(queue.smartQueueEnabled, model.colors, queue.actions.onEnableSmartQueue) } else EmptyStackRow(model, pile.rowHeight) { queue.onOpenChange(true) }
        }
    }
}

private const val LIFTED = 10_000f

internal data class StackRowLook(
    val colors: ArtworkCardColors,
    val height: Dp,
    val open: Boolean,
    val lifted: Boolean = false,
    val reachesUp: Boolean = true,
    val runsOn: Boolean = false,
    /** Makes the card's grip start a move. */
    val grip: Modifier = Modifier,
    /** Finds the card's full height, before it has grown to it. */
    val measured: Modifier = Modifier,
)

/** One queued episode in its cover's colour. A tap plays it; with the queue open it can also be moved or removed. */
@Composable
internal fun StackQueueRow(episode: Episode, look: StackRowLook, actions: QueueSheetActions, modifier: Modifier = Modifier) {
    val ground by animateColorAsState(look.colors.ground, tween(320), label = "stackGround")
    val ink by animateColorAsState(look.colors.ink, tween(320), label = "stackInk")
    val runOn = if (look.open) OPEN_RUN_ON else RUN_ON
    val foot by animateDpAsState(if (look.runsOn) runOn else 0.dp, if (look.open && look.runsOn) spring(1f, 2_000f) else spring(0.9f, 300f), label = "stackFoot")
    val title = episode.title.replace("+", " ")
    val play = stringResource(R.string.minimal_play)
    val large = LocalDensity.current.fontScale >= LARGE_TEXT
    val titleLines = when {
        !look.open -> 1
        large -> 3
        else -> 2
    }
    Box(
        modifier.fillMaxWidth().stackCard(ground, look, foot)
            .expressiveClickable(shape = RoundedCornerShape(bottomStart = STACK_CORNER, bottomEnd = STACK_CORNER)) { actions.onPlayEpisode(episode) }
            .semantics { onClick(play, null) }
            .animateContentSize(spring(0.9f, 400f))
            .then(look.measured),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.widthIn(max = PLAYER_STYLE_MAX_WIDTH.dp).fillMaxWidth().heightIn(min = look.height).padding(start = 20.dp, end = if (look.open) 8.dp else 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            QueueCover(episode, MaterialTheme.colorScheme, Modifier.size(48.dp), coverShape(48.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = GoogleSansWeight.semiBold, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
                // Closed, the line has room for one: why boxlore chose it, or whose episode it is.
                val source = queueSourceLabel(episode)?.asString()
                QueueRowDetail(episode, source.takeUnless { look.open }, ink, onTwoLines = look.open && large)
                if (source != null && look.open) Text(source, color = ink.copy(alpha = 0.86f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (look.open) {
                Row {
                    IconButton({ actions.onRemoveEpisode(episode) }) { Icon(Icons.Rounded.Close, stringResource(R.string.player_remove_from_queue), Modifier.size(22.dp), tint = ink) }
                    Icon(Icons.Rounded.DragHandle, stringResource(R.string.player_reorder), look.grip.size(48.dp).padding(12.dp), tint = ink)
                }
            } else {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(28.dp), tint = ink)
            }
        }
    }
}

private val RUN_ON = 160.dp

/** Also covers the room of the card below while that one is being moved. */
private val OPEN_RUN_ON = 280.dp

/** "27 min · CrowdScience": the length always shows whole, and the show's name shortens. */
@Composable
private fun QueueRowDetail(episode: Episode, source: String?, ink: Color, onTwoLines: Boolean) {
    val length = SameShowContinuationBannerDefaults.formatDuration(episode.duration, currentLocale())
    val from = source ?: (episode.podcastTitle ?: stringResource(R.string.player_unknown_podcast)).replace("+", " ")
    val style = MaterialTheme.typography.bodyMedium
    if (onTwoLines) {
        Text(from, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (length.isNotBlank()) Text(length, color = ink, style = style, maxLines = 1)
        return
    }
    Row {
        if (length.isNotBlank()) Text("$length · ", color = ink, style = style, maxLines = 1, softWrap = false)
        Text(from, color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Paints the card with its round foot, reaching up behind the card above it. */
private fun Modifier.stackCard(ground: Color, look: StackRowLook, foot: Dp): Modifier {
    val path = Path()
    return drawBehind {
        val round = CornerRadius(STACK_CORNER.toPx())
        if (look.lifted) {
            drawRoundRect(ground, cornerRadius = CornerRadius(28.dp.toPx()))
            return@drawBehind
        }
        val above = if (look.reachesUp) STACK_CORNER.toPx() + 2f else 0f
        val head = if (look.reachesUp) CornerRadius.Zero else round
        path.rewind()
        path.addRoundRect(RoundRect(Rect(Offset(0f, -above), Size(size.width, size.height + above + foot.toPx())), head, head, round, round))
        drawPath(path, ground)
    }
}

@Composable
internal fun EmptyStackRow(model: PlayerStyleModel, height: Dp, onClick: () -> Unit) {
    val colors = model.colors
    Row(
        Modifier.fillMaxWidth().expressiveClickable(shape = RoundedCornerShape(0.dp), onClick = onClick).heightIn(min = height).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        Text(stringResource(R.string.player_queue_empty), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The colours of a queue card: its cover's, or the player's own quiet ones until (or unless) the cover has a colour. */
@Composable
internal fun rememberQueueCardColors(episode: Episode, index: Int, model: PlayerStyleModel): ArtworkCardColors {
    val url = episode.imageUrl?.takeIf { it.isNotBlank() } ?: episode.podcastImageUrl?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val seed by produceState(url?.let(::cachedArtworkPalette)?.seed, url) {
        value = url?.let { loadArtworkPalette(context, it)?.seed }
    }
    val scheme: ColorScheme = model.colors
    return remember(seed, scheme, model.isDark, index % 2) {
        seed?.let { artworkCardColors(Color(it), model.isDark, alternate = index % 2 == 1) }
            ?: ArtworkCardColors(if (index % 2 == 0) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest, scheme.onSurface)
    }
}
