package cx.aswin.boxlore.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.text.asString
import cx.aswin.boxlore.core.designsystem.text.currentLocale
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.text.LocaleFormats
import cx.aswin.boxlore.core.model.text.UiText
import cx.aswin.boxlore.core.playback.SameShowContinuationState
import cx.aswin.boxlore.feature.player.v2.logic.queueSourceLabel
import java.util.Locale
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

data class QueueSheetActions(
    val onPlayEpisode: (Episode) -> Unit,
    val onRemoveEpisode: (Episode) -> Unit,
    val onClose: () -> Unit,
    val onMove: (fromUiIndex: Int, toUiIndex: Int) -> Unit = { _, _ -> },
    val onDragEnd: (episodeId: String, fromUiIndex: Int, toUiIndex: Int) -> Unit = { _, _, _ -> },
    val onEnableSmartQueue: () -> Unit = {},
    val onAddSameShowEpisodes: () -> Unit = {},
    val onDismissSameShowBanner: () -> Unit = {},
    val onEpisodeInfoClick: (Episode) -> Unit = {},
)

/** Whether the queue offers more episodes of the show above its rows. */
internal val SameShowContinuationState.isOffered: Boolean get() = visible && availableCount > 0

data class QueueItemDisplay(
    val episode: Episode,
    val podcast: Podcast?,
    val sourceLabel: String? = null,
    val isDragging: Boolean = false,
    val dragHandleModifier: Modifier? = null
)

/**
 * Queue bottom sheet content: header with close button + drag-to-reorder queue list.
 *
 * Indices in [actions.onMove]/[actions.onDragEnd] are UI list indices — the currently playing episode
 * is hidden from this sheet, so callers must map them with QueueMath.uiIndexToQueueIndex.
 */
@Composable
@Suppress("LongParameterList")
fun QueueSheetContent(
    queue: List<Episode>,
    currentPodcast: Podcast?,
    colorScheme: ColorScheme,
    actions: QueueSheetActions,
    modifier: Modifier = Modifier,
    smartQueueEnabled: Boolean = true,
    sameShowContinuation: SameShowContinuationState = SameShowContinuationState.HIDDEN,
    showHeader: Boolean = true,
    scrollContinuation: Boolean = false,
    lazyListState: LazyListState = rememberLazyListState(),
) {
    val dragStartIndex = remember { mutableIntStateOf(-1) }
    val showContinuation = sameShowContinuation.isOffered
    val headerItems = if (scrollContinuation && showContinuation) 1 else 0

    Column(modifier = modifier.boxloreCardWidth(BoxloreCardFamily.Episode).fillMaxWidth()) {
        QueueSheetHeader(showHeader, queue.size, colorScheme, actions.onClose)

        if (showContinuation && !scrollContinuation) {
            SameShowContinuationBanner(
                state = sameShowContinuation,
                onAddEpisodes = actions.onAddSameShowEpisodes,
                onDismiss = actions.onDismissSameShowBanner,
                colorScheme = colorScheme,
                onEpisodeClick = actions.onEpisodeInfoClick,
            )
        }

        if (queue.isEmpty() && !scrollContinuation) {
            QueueEmptyState(
                smartQueueEnabled = smartQueueEnabled,
                colorScheme = colorScheme,
                onEnableSmartQueue = actions.onEnableSmartQueue,
                compact = !showHeader,
            )
        } else {
            val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
                if (queue.isNotEmpty()) actions.onMove(queueReorderIndex(from.index, headerItems, queue.size), queueReorderIndex(to.index, headerItems, queue.size))
            }
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                if (scrollContinuation && showContinuation) {
                    item(key = "tablet_queue_continuation", contentType = "continuation") {
                        SameShowContinuationBanner(sameShowContinuation, actions.onAddSameShowEpisodes, actions.onDismissSameShowBanner, colorScheme, onEpisodeClick = actions.onEpisodeInfoClick)
                    }
                }
                if (queue.isEmpty()) {
                    item(key = "tablet_queue_empty", contentType = "empty") {
                        QueueEmptyState(smartQueueEnabled, colorScheme, actions.onEnableSmartQueue, compact = !showHeader)
                    }
                }
                itemsIndexed(
                    items = queue,
                    key = { _, episode -> episode.id }
                ) { index, episode ->
                    ReorderableItem(reorderableState, key = episode.id) { isDragging ->
                        QueueItemRow(
                            display = QueueItemDisplay(
                                episode = episode,
                                podcast = currentPodcast,
                                sourceLabel = queueSourceLabel(episode)?.asString(),
                                isDragging = isDragging,
                                dragHandleModifier = Modifier.draggableHandle(
                                    onDragStarted = { dragStartIndex.intValue = index },
                                    onDragStopped = {
                                        val from = dragStartIndex.intValue
                                        dragStartIndex.intValue = -1
                                        val to = queue.indexOfFirst { it.id == episode.id }
                                        if (from != -1 && to != -1) actions.onDragEnd(episode.id, from, to)
                                    }
                                )
                            ),
                            colorScheme = colorScheme,
                            onClick = { actions.onPlayEpisode(episode) },
                            onRemove = { actions.onRemoveEpisode(episode) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueSheetHeader(visible: Boolean, count: Int, colorScheme: ColorScheme, onClose: () -> Unit) {
    if (visible) {
            // Header: "Up Next" + Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_queue_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = GoogleSansWeight.bold,
                    color = colorScheme.onSurface
                )

                Spacer(modifier = Modifier.weight(1f))

                Text(
                    text = pluralStringResource(R.plurals.player_queue_episode_count, count, count),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.width(12.dp))

                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.player_close_queue),
                        tint = colorScheme.onSurface
                    )
                }
            }

            HorizontalDivider(
                color = colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
}

@Composable
internal fun QueueEmptyState(
    smartQueueEnabled: Boolean,
    colorScheme: ColorScheme,
    onEnableSmartQueue: () -> Unit,
    compact: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = if (compact) 16.dp else 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.player_queue_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = colorScheme.onSurfaceVariant,
        )
        if (!smartQueueEnabled) {
            Text(
                text = stringResource(R.string.player_smart_queue_off),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
            FilledTonalButton(
                onClick = onEnableSmartQueue,
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                ),
            ) {
                Text(
                    text = stringResource(R.string.player_turn_on),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = GoogleSansWeight.medium,
                )
            }
        }
    }
}

@Composable
fun QueueItemRow(
    display: QueueItemDisplay,
    colorScheme: ColorScheme,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val episode = display.episode
    val podcast = display.podcast
    val dragShape = MaterialTheme.shapes.large
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            // A dragged row lifts as a solid rounded card; at rest the row is the sheet itself.
            .then(
                if (display.isDragging) {
                    Modifier.shadow(6.dp, dragShape).background(colorScheme.surfaceContainerHighest, dragShape)
                } else {
                    Modifier
                }
            )
            .expressiveClickable { onClick() }
            .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OptimizedImage(
            proxyWidth = 160,
            fallbackUrls = listOf(episode.podcastImageUrl, podcast?.imageUrl, podcast?.fallbackImageUrl),
            url = episode.imageUrl?.takeIf { it.isNotBlank() }
                ?: episode.podcastImageUrl?.takeIf { it.isNotBlank() }
                ?: podcast?.imageUrl,
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title.replace("+", " "),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = GoogleSansWeight.medium,
                color = colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val showName = (episode.podcastTitle ?: podcast?.title ?: stringResource(R.string.player_unknown_podcast)).replace("+", " ")
            val length = SameShowContinuationBannerDefaults.formatDuration(episode.duration, currentLocale())
            // Only the show name shortens, so the episode length always shows in full.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = showName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (length.isNotBlank()) {
                    Text(
                        text = " · $length",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            display.sourceLabel?.let { sourceLabel ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.player_remove_from_queue),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        display.dragHandleModifier?.let { dragHandleModifier ->
            Icon(
                Icons.Rounded.DragHandle,
                contentDescription = stringResource(R.string.player_reorder),
                tint = colorScheme.onSurfaceVariant,
                modifier = dragHandleModifier
                    .size(48.dp)
                    .padding(12.dp)
            )
        }
    }
}

object SameShowContinuationBannerDefaults {
    fun buttonText(availableCount: Int): UiText =
        UiText.plural(R.plurals.player_same_show_add_next, availableCount, availableCount)

    fun titleText(podcastTitle: String): UiText = if (podcastTitle.isNotBlank()) {
        UiText.res(R.string.player_same_show_title, podcastTitle)
    } else {
        UiText.res(R.string.player_same_show_title_fallback)
    }

    val explanationText: UiText = UiText.res(R.string.player_same_show_explanation)

    fun previewToggleText(availableCount: Int, isExpanded: Boolean): UiText = if (isExpanded) {
        UiText.res(R.string.player_same_show_hide_preview)
    } else {
        UiText.plural(R.plurals.player_same_show_preview, availableCount, availableCount)
    }

    /** An episode's length, such as "45 min" or "1 hr, 15 min"; blank when unknown. */
    fun formatDuration(seconds: Int, locale: Locale): String =
        if (seconds <= 0) "" else LocaleFormats.duration(seconds.toLong(), locale)
}

@Composable
private fun SameShowContinuationBannerHeader(
    podcastTitle: String,
    colorScheme: ColorScheme,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = SameShowContinuationBannerDefaults.titleText(podcastTitle).asString(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = GoogleSansWeight.bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            modifier =
            Modifier
                .weight(1f)
                .basicMarquee(),
        )
        Spacer(modifier = Modifier.width(8.dp))
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.player_dismiss),
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SameShowContinuationPreviewList(
    episodes: List<Episode>,
    colorScheme: ColorScheme,
    modifier: Modifier = Modifier,
    onEpisodeClick: (Episode) -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        episodes.forEach { episode ->
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        color = colorScheme.surfaceContainerHighest,
                        shape = MaterialTheme.shapes.medium,
                    )
                    .expressiveClickable { onEpisodeClick(episode) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OptimizedImage(
            proxyWidth = 160,
            fallbackUrls = listOf(episode.podcastImageUrl),
                    url = episode.imageUrl?.takeIf { it.isNotBlank() }
                        ?: episode.podcastImageUrl?.takeIf { it.isNotBlank() },
                    contentDescription = null,
                    modifier =
                    Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(colorScheme.surfaceVariant),
                    contentScale = ContentScale.Crop,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = episode.title.replace("+", " "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = GoogleSansWeight.medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                val duration = SameShowContinuationBannerDefaults.formatDuration(episode.duration, currentLocale())
                if (duration.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = duration,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SameShowContinuationAccordionToggle(
    availableCount: Int,
    isExpanded: Boolean,
    colorScheme: ColorScheme,
    onToggle: () -> Unit,
) {
    FilledTonalButton(
        onClick = onToggle,
        shape = CircleShape,
        colors =
        ButtonDefaults.filledTonalButtonColors(
            containerColor = colorScheme.surfaceContainerHighest,
            contentColor = colorScheme.primary,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = SameShowContinuationBannerDefaults.previewToggleText(availableCount, isExpanded).asString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = GoogleSansWeight.semiBold,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun SameShowContinuationBanner(
    state: SameShowContinuationState,
    onAddEpisodes: () -> Unit,
    onDismiss: () -> Unit,
    colorScheme: ColorScheme,
    modifier: Modifier = Modifier,
    onEpisodeClick: (Episode) -> Unit = {},
) {
    if (!state.visible || state.availableCount <= 0) return

    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val buttonText = SameShowContinuationBannerDefaults.buttonText(state.availableCount).asString()

    Surface(
        modifier =
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        shape = cx.aswin.boxlore.feature.player.v2.PlayerCardShape,
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            SameShowContinuationBannerHeader(
                podcastTitle = state.podcastTitle,
                colorScheme = colorScheme,
                onDismiss = onDismiss,
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = SameShowContinuationBannerDefaults.explanationText.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(12.dp))
            SameShowContinuationAccordionToggle(
                availableCount = state.availableCount,
                isExpanded = isExpanded,
                colorScheme = colorScheme,
                onToggle = { isExpanded = !isExpanded },
            )

            // Accordion preview content (full card width)
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                SameShowContinuationPreviewList(
                    episodes = state.nextEpisodes.take(state.availableCount),
                    colorScheme = colorScheme,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    onEpisodeClick = onEpisodeClick,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onAddEpisodes,
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                ),
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = buttonText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = GoogleSansWeight.bold,
                )
            }
        }
    }
}

/** Presentation-only rows do not change the queue indices delivered to the existing owner. */
internal fun queueReorderIndex(lazyIndex: Int, headerItems: Int, queueSize: Int): Int =
    (lazyIndex - headerItems).coerceIn(0, (queueSize - 1).coerceAtLeast(0))
