package cx.aswin.boxlore.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import cx.aswin.boxlore.core.catalog.TranscriptSegment
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.BoxLoreLoader
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneBottomInset
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneTopInset
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import kotlinx.coroutines.delay

/**
 * How a player sets the lines of an inline transcript; without a [lineStyle] they are bold titles.
 * A player with several layouts keeps the [listState] itself, so the place outlives each of them.
 */
internal data class TranscriptLook(
    val lineStyle: TextStyle? = null,
    val contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
    val listState: LazyListState? = null,
)

internal val LocalTranscriptLook = staticCompositionLocalOf { TranscriptLook() }

@Composable
fun TranscriptView(
    transcript: List<TranscriptSegment>,
    positionFlow: kotlinx.coroutines.flow.Flow<Long>,
    colorScheme: ColorScheme,
    onSeek: (Long) -> Unit,
    isSyncEnabled: Boolean,
    onSyncEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    transcriptUrl: String? = null
) {
    val look = LocalTranscriptLook.current
    val positionMs by positionFlow.collectAsState(initial = 0L)
    val listState = look.listState ?: rememberLazyListState()
    var clickedIndex by remember { mutableStateOf<Int?>(null) }

    val activeIndex by remember(transcript, clickedIndex) {
        derivedStateOf {
            clickedIndex ?: transcript.indexOfFirst { positionMs >= it.startMs && positionMs <= it.endMs }
        }
    }

    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            onSyncEnabledChange(false)
        }
    }

    LaunchedEffect(positionMs) {
        clickedIndex?.let { idx ->
            val segment = transcript.getOrNull(idx)
            if (segment != null && positionMs >= segment.startMs && positionMs <= segment.endMs) {
                clickedIndex = null
            }
        }
    }

    LaunchedEffect(clickedIndex) {
        if (clickedIndex != null) {
            delay(1000)
            clickedIndex = null
        }
    }

    TranscriptScrollEffect(listState, activeIndex, isSyncEnabled)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (transcript.isEmpty()) {
            if (transcriptUrl != null) {
                // The same boxlore loader as the tablet transcript tab.
                BoxLoreLoader.Expressive(size = 40.dp)
            } else {
                Text(
                    text = stringResource(R.string.player_no_transcript),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.99f }
                    .drawWithContent {
                        drawContent()
                        val fadeHeight = 48.dp.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startY = 0f,
                                endY = fadeHeight
                            ),
                            blendMode = BlendMode.DstIn
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = size.height - fadeHeight,
                                endY = size.height
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    },
                contentPadding = look.contentPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(transcript) { index, segment ->
                    TranscriptSegmentItem(
                        segment = segment,
                        isActive = index == activeIndex,
                        colorScheme = colorScheme,
                        textStyle = look.lineStyle ?: MaterialTheme.typography.titleLarge.copy(fontWeight = GoogleSansWeight.bold),
                        following = isSyncEnabled,
                        onClick = {
                            onSeek(segment.startMs)
                            clickedIndex = index
                            onSyncEnabledChange(true)
                        }
                    )
                }
            }

            TranscriptSyncButton(
                isSyncEnabled = isSyncEnabled,
                colorScheme = colorScheme,
                onClick = { onSyncEnabledChange(true) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun TranscriptScrollEffect(
    listState: LazyListState,
    activeIndex: Int,
    isSyncEnabled: Boolean
) {
    LaunchedEffect(activeIndex, isSyncEnabled) {
        if (activeIndex != -1 && isSyncEnabled) {
            val layoutInfo = listState.layoutInfo
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            if (viewportHeight > 0) {
                val itemInfo = layoutInfo.visibleItemsInfo.find { it.index == activeIndex }
                val itemHeight = itemInfo?.size ?: 100
                val focusOffset = -(viewportHeight * 0.28f).toInt() + (itemHeight / 2)
                listState.animateScrollToItem(activeIndex, focusOffset)
            } else {
                val scrollIndex = (activeIndex - 2).coerceAtLeast(0)
                listState.animateScrollToItem(scrollIndex)
            }
        }
    }
}

@Composable
private fun TranscriptSegmentItem(
    segment: TranscriptSegment,
    isActive: Boolean,
    colorScheme: ColorScheme,
    textStyle: TextStyle,
    onClick: () -> Unit,
    following: Boolean = true
) {
    // Lines fade around the spoken one only while the transcript follows the audio; scrolled back to
    // read, every line is full-contrast text until the listener returns to following.
    val textColor by animateColorAsState(
        targetValue = when {
            isActive -> colorScheme.primary
            following -> colorScheme.onSurface
            else -> colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 300),
        label = "textColor"
    )

    val textScale by animateFloatAsState(
        targetValue = if (isActive) 1.03f else 1.0f,
        animationSpec = tween(durationMillis = 300),
        label = "textScale"
    )
    val textOpacity by animateFloatAsState(
        targetValue = transcriptLineOpacity(isActive, following),
        animationSpec = tween(durationMillis = 300),
        label = "textOpacity"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp)
            .graphicsLayer {
                scaleX = textScale
                scaleY = textScale
                alpha = textOpacity
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
    ) {
        Text(
            text = segment.text,
            style = textStyle,
            color = textColor
        )
    }
}

@Composable
private fun TranscriptSyncButton(
    isSyncEnabled: Boolean,
    colorScheme: ColorScheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !isSyncEnabled,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        FilledTonalButton(
            onClick = onClick,
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer
            ),
            elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.player_transcript_sync_scroll),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

/**
 * Keeps a full-screen layer to [visibleHeight] when its container runs past the screen's foot (the
 * player sheet's does), so controls pinned to the bottom stay on screen. Unspecified leaves it as is.
 */
fun Modifier.fitVisibleHeight(visibleHeight: Dp): Modifier = if (visibleHeight.isSpecified) height(visibleHeight) else this

@Composable
fun FullscreenTranscriptScreen(
    transcript: List<TranscriptSegment>,
    positionFlow: kotlinx.coroutines.flow.Flow<Long>,
    isPlaying: Boolean,
    isLoading: Boolean,
    durationMs: Long,
    seekBackwardMs: Long = 10_000L,
    seekForwardMs: Long = 30_000L,
    colorScheme: ColorScheme,
    isSyncEnabled: Boolean,
    onSyncEnabledChange: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    transcriptUrl: String? = null
) {
    TrackScreenView("player_transcript_fullscreen")
    val positionMs by positionFlow.collectAsState(initial = 0L)
    val containerColor = colorScheme.surface

    val reading: @Composable ColumnScope.() -> Unit = {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.player_close),
                    tint = colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.player_transcript),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = GoogleSansWeight.bold,
                color = colorScheme.onSurface
            )

            Spacer(modifier = Modifier.weight(1f))
        }

        // Transcript View (Expanded)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            TranscriptView(
                transcript = transcript,
                positionFlow = positionFlow,
                colorScheme = colorScheme,
                onSeek = onSeek,
                isSyncEnabled = isSyncEnabled,
                onSyncEnabledChange = onSyncEnabledChange,
                modifier = Modifier.fillMaxSize(),
                transcriptUrl = transcriptUrl
            )
        }
    }
    val controls: @Composable () -> Unit = {
        // Bottom controls (Pause/Play and Seek only)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainerHigh)
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Seek bar
            if (durationMs > 0) {
                Slider(
                    value = positionMs.toFloat(),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = colorScheme.primary,
                        activeTrackColor = colorScheme.primary,
                        inactiveTrackColor = colorScheme.primary.copy(alpha = 0.2f)
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(positionMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = GoogleSansWeight.semiBold),
                        color = colorScheme.primary.copy(alpha = 0.85f)
                    )
                    Text(
                        text = "-" + formatTime((durationMs - positionMs).coerceAtLeast(0)),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = GoogleSansWeight.semiBold),
                        color = colorScheme.primary.copy(alpha = 0.85f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            PlayerControls(
                isPlaying = isPlaying,
                isLoading = isLoading,
                colorScheme = colorScheme,
                controlTint = colorScheme.primary,
                onPlayPause = onPlayPause,
                onPrevious = { onSeek((positionMs - seekBackwardMs).coerceAtLeast(0L)) },
                onNext = { onSeek((positionMs + seekForwardMs).coerceAtMost(durationMs)) },
                seekBackwardSeconds = (seekBackwardMs / 1_000L).toInt(),
                seekForwardSeconds = (seekForwardMs / 1_000L).toInt(),
                height = 72.dp
            )
        }
    }
    val topInset = boxlorePaneTopInset()
    val container = modifier
        .fillMaxSize()
        .background(containerColor)
        .padding(top = topInset, bottom = boxlorePaneBottomInset())
        // Sideways phones: the close button and transport stay clear of side system buttons and cutouts.
        .boxloreHorizontalSafePadding()
    // Half-open on a table: the transcript fills the part above the hinge and the controls sit in the
    // middle of the part below it. One column either way, so the transcript keeps its place when the
    // fold opens or closes. The overlay starts at the top of its pane, so the split comes from layout,
    // not from where the overlay is while it slides in.
    // A hinge too near the bottom leaves the controls less than their own height: the window is then
    // laid out as if flat, so the controls keep their size and stay reachable.
    val hinge = LocalBoxloreWindowLayout.current.tabletopFold?.bounds
    val paneTop = LocalBoxlorePaneBounds.current?.top ?: 0f
    BoxWithConstraints(container) {
        val split = hinge?.let { fold ->
            val above = (fold.top - paneTop).dp - topInset
            TabletopSplit(above, fold.height.dp).takeIf { above > 0.dp && maxHeight - above - fold.height.dp >= TabletopControlsMinHeight }
        }
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().then(if (split != null) Modifier.height(split.reading) else Modifier.weight(1f)),
                content = reading
            )
            if (split != null) {
                Spacer(Modifier.height(split.hinge))
                Box(
                    Modifier.fillMaxWidth().weight(1f).background(colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) { controls() }
            } else {
                controls()
            }
        }
    }
}

/** The transcript's height above a tabletop hinge, and the hinge's own. */
private class TabletopSplit(val reading: Dp, val hinge: Dp)

/** The seekbar, its times and the transport row: the least room the controls need under a hinge. */
private val TabletopControlsMinHeight = 180.dp

/** How strongly a transcript line shows: dimmed around the spoken line only while following the audio. */
internal fun transcriptLineOpacity(isActive: Boolean, following: Boolean): Float = if (isActive || !following) 1f else 0.35f
