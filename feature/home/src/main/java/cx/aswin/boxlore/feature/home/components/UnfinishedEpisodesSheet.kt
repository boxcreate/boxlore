package cx.aswin.boxlore.feature.home.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxloreDropdownMenu
import cx.aswin.boxlore.core.designsystem.components.BoxloreInlineSnackbarHost
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.components.rememberBoxloreMenuState
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.core.playback.UnfinishedEpisode
import cx.aswin.boxlore.core.playback.UnfinishedTidyUpAction
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.TidyUpMessage
import cx.aswin.boxlore.feature.home.TidyUpSnack
import cx.aswin.boxlore.feature.home.UnfinishedTidyUpUi
import cx.aswin.boxlore.feature.home.logic.UnfinishedSwipeLogic
import kotlin.math.roundToInt

/** What the unfinished episodes list can do; each call goes to Home's tidy-up controller. */
@Immutable
internal data class UnfinishedListActions(
    val onClose: () -> Unit,
    val onAct: (episodeId: String, action: UnfinishedTidyUpAction, bySwipe: Boolean) -> Unit,
    val onMarkAll: () -> Unit,
    val onStartAllOver: () -> Unit,
    val onUndo: (snackId: Long) -> Unit,
    val onSnackDone: (snackId: Long) -> Unit,
)

/**
 * Every unfinished episode, oldest first: a sheet on phones and a centred dialog on wide windows
 * ([BoxloreModalBottomSheet] moves the content between them, so the list keeps its place). Swipe
 * right marks a row played, left archives it ("Not for me"); tap, long-press, right-click or a
 * TalkBack action offers the same plus Start over. Each row action shows a snackbar with Undo here;
 * the footer's buttons act on every row and close the list. [listState] and [snackbarHostState] live
 * above the sheet, so rotation and resizing keep the scroll and the pending Undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnfinishedEpisodesSheet(
    ui: UnfinishedTidyUpUi,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    actions: UnfinishedListActions,
) {
    TrackScreenView("unfinished_episodes")
    TidyUpSnackbarEffect(ui.listSnack, snackbarHostState, actions.onUndo, actions.onSnackDone)
    BoxloreModalBottomSheet(
        onDismissRequest = actions.onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        UnfinishedListHeader(ui, onClose = actions.onClose)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().testTag(UNFINISHED_LIST_TAG),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // The guide scrolls with the rows, so short windows keep room for the list.
            if (ui.showSwipeHint) item(key = SWIPE_GUIDE_KEY) { SwipeGuide(Modifier.padding(bottom = 12.dp).testTag(UNFINISHED_HINT_TAG)) }
            val count = ui.episodes.size
            itemsIndexed(ui.episodes, key = { _, episode -> episode.episodeId }) { index, episode ->
                UnfinishedRow(
                    episode = episode,
                    shape = segmentShape(index, count),
                    onAct = { action, bySwipe -> actions.onAct(episode.episodeId, action, bySwipe) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        // A row's snackbar sits inside the sheet, above its scrim, and above the footer so it never covers the buttons.
        BoxloreInlineSnackbarHost(snackbarHostState, Modifier.padding(horizontal = 12.dp))
        UnfinishedListFooter(count = ui.episodes.size, onStartAllOver = actions.onStartAllOver, onMarkAll = actions.onMarkAll)
    }
}

@Composable
private fun UnfinishedListHeader(ui: UnfinishedTidyUpUi, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag(UNFINISHED_SHEET_TAG)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = pluralStringResource(R.plurals.home_unfinished_title, ui.episodes.size, ui.episodes.size),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = GoogleSansWeight.semiBold,
                )
                Text(unfinishedDetailsText(ui.totalRemainingMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag(UNFINISHED_CLOSE_TAG)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.home_unfinished_close), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What each swipe does, in the colours of its swipe; Not for me says it archives and where archived episodes are. */
@Composable
private fun SwipeGuide(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SwipeGuideRow(
            icon = Icons.Rounded.Check,
            container = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary,
            title = stringResource(R.string.home_unfinished_hint_played),
        )
        SwipeGuideRow(
            icon = Icons.Rounded.ThumbDown,
            container = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
            title = stringResource(R.string.home_unfinished_hint_not_for_me),
            detail = stringResource(R.string.home_unfinished_hint_not_for_me_detail),
        )
    }
}

@Composable
private fun SwipeGuideRow(icon: ImageVector, container: Color, content: Color, title: String, detail: String? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = GoogleSansWeight.medium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UnfinishedListFooter(count: Int, onStartAllOver: () -> Unit, onMarkAll: () -> Unit) {
    TidyUpButtonPair(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 20.dp),
        secondary = {
            FilledTonalButton(
                onClick = onStartAllOver,
                modifier = Modifier.heightIn(min = 52.dp).testTag(UNFINISHED_START_ALL_OVER_TAG),
                contentPadding = FOOTER_BUTTON_PADDING,
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.home_unfinished_start_all_over), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        primary = {
            Button(
                onClick = onMarkAll,
                modifier = Modifier.heightIn(min = 52.dp).testTag(UNFINISHED_LIST_MARK_ALL_TAG),
                contentPadding = FOOTER_BUTTON_PADDING,
            ) {
                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(pluralStringResource(R.plurals.home_unfinished_mark_all_count, count, count), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

/**
 * One row that follows a sideways drag: past 40% of its width it slides out and acts (right: played,
 * left: not for me); let go before and it springs back. The offset is state only while dragging, so
 * the row measures the same in every window (a dialog measures its content more than once a frame).
 */
@Composable
private fun UnfinishedRow(
    episode: UnfinishedEpisode,
    shape: Shape,
    onAct: (UnfinishedTidyUpAction, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { delta -> dragX += delta }
    val width = remember { IntArray(1) }
    val latestAct by rememberUpdatedState(onAct)
    val menu = rememberBoxloreMenuState(episode.episodeId)
    val markPlayed = stringResource(R.string.home_unfinished_mark_played)
    val startOver = stringResource(R.string.home_unfinished_start_over)
    val notForMe = stringResource(R.string.home_unfinished_not_for_me)
    Box(
        modifier = modifier
            .clip(shape)
            .testTag("$UNFINISHED_ROW_TAG_PREFIX${episode.episodeId}")
            .onSizeChanged { width[0] = it.width }
            .draggable(
                orientation = Orientation.Horizontal,
                state = dragState,
                onDragStopped = {
                    val widthPx = width[0].toFloat()
                    val action = UnfinishedSwipeLogic.actionFor(dragX, widthPx)
                    val target = when (action) {
                        null -> 0f
                        else -> if (dragX > 0f) widthPx else -widthPx
                    }
                    // The settle runs as a drag, so a new swipe cancels it and owns the row; only a
                    // settle that finishes acts.
                    dragState.drag(MutatePriority.Default) { animate(dragX, target) { value, _ -> dragBy(value - dragX) } }
                    if (action != null) latestAct(action, true)
                },
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(markPlayed) {
                        latestAct(UnfinishedTidyUpAction.MARK_PLAYED, false)
                        true
                    },
                    CustomAccessibilityAction(startOver) {
                        latestAct(UnfinishedTidyUpAction.START_OVER, false)
                        true
                    },
                    CustomAccessibilityAction(notForMe) {
                        latestAct(UnfinishedTidyUpAction.NOT_FOR_ME, false)
                        true
                    },
                )
            },
    ) {
        SwipeBackground(dragX, shape, Modifier.matchParentSize())
        // Absolute, so a drag to the right is Played in right-to-left layouts too, as the hint says.
        Box(Modifier.absoluteOffset { IntOffset(dragX.roundToInt(), 0) }) {
            UnfinishedRowContent(episode, shape, onOpenMenu = menu::open)
            BoxloreDropdownMenu(menu, anchorAlignment = Alignment.End) {
                item(markPlayed, onClick = { latestAct(UnfinishedTidyUpAction.MARK_PLAYED, false) }, leadingIcon = Icons.Rounded.Check)
                item(startOver, onClick = { latestAct(UnfinishedTidyUpAction.START_OVER, false) }, leadingIcon = Icons.Rounded.RestartAlt)
                item(notForMe, onClick = { latestAct(UnfinishedTidyUpAction.NOT_FOR_ME, false) }, leadingIcon = Icons.Rounded.ThumbDown)
            }
        }
    }
}

@Composable
private fun UnfinishedRowContent(episode: UnfinishedEpisode, shape: Shape, onOpenMenu: () -> Unit) {
    val now = remember { System.currentTimeMillis() }
    val locale = currentLocale()
    val ago = LocaleFormats.relativeTime(episode.lastPlayedAt, now, locale)
    val details = episode.remainingMs?.let { stringResource(R.string.home_unfinished_row_details, tidyUpDurationText(it), ago) } ?: ago
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            .expressiveClickable(shape = shape, onLongClickLabel = stringResource(R.string.home_unfinished_row_actions), onLongClick = onOpenMenu, onClick = onOpenMenu)
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OptimizedImage(
            url = episode.imageUrl,
            fallbackUrls = listOf(episode.podcastImageUrl),
            proxyWidth = 160,
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(episode.title, style = MaterialTheme.typography.titleSmall, fontWeight = GoogleSansWeight.semiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(episode.podcastName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SwipeBackground(dragX: Float, shape: Shape, modifier: Modifier) {
    when {
        dragX > 0f -> SwipeHint(
            label = stringResource(R.string.home_unfinished_played),
            icon = Icons.Rounded.Check,
            alignEnd = false,
            container = MaterialTheme.colorScheme.primary,
            content = MaterialTheme.colorScheme.onPrimary,
            shape = shape,
            modifier = modifier,
        )
        dragX < 0f -> SwipeHint(
            label = stringResource(R.string.home_unfinished_not_for_me),
            icon = Icons.Rounded.ThumbDown,
            alignEnd = true,
            container = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = shape,
            modifier = modifier,
        )
    }
}

@Composable
private fun SwipeHint(label: String, icon: ImageVector, alignEnd: Boolean, container: Color, content: Color, shape: Shape, modifier: Modifier) {
    Row(
        modifier = modifier.background(container, shape).padding(horizontal = 22.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!alignEnd) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = GoogleSansWeight.semiBold, color = content, modifier = Modifier.padding(horizontal = 8.dp))
        if (alignEnd) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
    }
}

/** One segment of the rounded list: large outer corners on the first and last rows, small ones between. */
internal fun segmentShape(index: Int, count: Int): Shape {
    val outer = 22.dp
    val inner = 6.dp
    val first = index == 0
    val last = index == count - 1
    return RoundedCornerShape(
        topStart = if (first) outer else inner,
        topEnd = if (first) outer else inner,
        bottomStart = if (last) outer else inner,
        bottomEnd = if (last) outer else inner,
    )
}

/** Shows [snack] on [hostState] with Undo, briefly when a question follows; reports Undo or its end once. Shown again after a rotation until one happens. */
@Composable
internal fun TidyUpSnackbarEffect(snack: TidyUpSnack?, hostState: SnackbarHostState, onUndo: (Long) -> Unit, onDone: (Long) -> Unit) {
    val message = snack?.let { tidyUpMessageText(it) }
    val undoLabel = stringResource(R.string.home_unfinished_undo)
    val latestUndo by rememberUpdatedState(onUndo)
    val latestDone by rememberUpdatedState(onDone)
    LaunchedEffect(snack?.id) {
        val shown = snack ?: return@LaunchedEffect
        val duration = if (shown.brief) SnackbarDuration.Short else SnackbarDuration.Long
        val result = hostState.showSnackbar(message.orEmpty(), actionLabel = undoLabel, duration = duration)
        if (result == SnackbarResult.ActionPerformed) latestUndo(shown.id) else latestDone(shown.id)
    }
}

@Composable
private fun tidyUpMessageText(snack: TidyUpSnack): String = when (snack.message) {
    TidyUpMessage.MARKED_ALL -> pluralStringResource(R.plurals.home_unfinished_marked_all, snack.count, snack.count)
    TidyUpMessage.STARTED_OVER_ALL -> pluralStringResource(R.plurals.home_unfinished_started_over_all, snack.count, snack.count)
    TidyUpMessage.AUTO_MARKED -> pluralStringResource(R.plurals.home_unfinished_auto_marked, snack.count, snack.count)
    TidyUpMessage.MARKED_ONE -> stringResource(R.string.home_unfinished_marked_one)
    TidyUpMessage.ARCHIVED_ONE -> stringResource(R.string.home_unfinished_archived_one)
    TidyUpMessage.STARTED_OVER_ONE -> stringResource(R.string.home_unfinished_started_over_one)
}

private const val SWIPE_GUIDE_KEY = "swipe_guide"

/** A little tighter than Material's default, so the footer's two buttons share a row on 360dp phones. */
private val FOOTER_BUTTON_PADDING = PaddingValues(start = 12.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)

internal const val UNFINISHED_SHEET_TAG = "home_unfinished_sheet"
internal const val UNFINISHED_LIST_TAG = "home_unfinished_list"
internal const val UNFINISHED_HINT_TAG = "home_unfinished_hint"
internal const val UNFINISHED_CLOSE_TAG = "home_unfinished_close"
internal const val UNFINISHED_START_ALL_OVER_TAG = "home_unfinished_start_all_over"
internal const val UNFINISHED_LIST_MARK_ALL_TAG = "home_unfinished_list_mark_all"
internal const val UNFINISHED_ROW_TAG_PREFIX = "home_unfinished_row_"
