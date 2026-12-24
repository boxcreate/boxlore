@file:Suppress("TooManyFunctions") // The Block collection's small parts.

package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselItemDrawInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.artworkUrls
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.logic.HomePlaybackStateLogic

enum class HeroGridMode { Resume, NewEpisodes }

@Composable
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList") // Existing collection API plus an independent artwork playback action.
fun HeroGridCard(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    currentPlayingPodcastId: String? = null,
    currentPlayingEpisodeId: String? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
    onPlaybackClick: (Podcast) -> Unit = onCellClick,
    carouselItemDrawInfo: CarouselItemDrawInfo? = null,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    artworkColorFilter: (@Composable (Podcast) -> ColorFilter?)? = null,
) {
    val displayItems = items.take(4)
    // Block cards use the theme's hero roles; other styles' short cards pass their own tones, and Duotone a filter for each cover.
    val foreground = contentColor.takeOrElse { heroContentColor() }
    val container = containerColor.takeOrElse { heroContainerColor() }
    val block = blockTiles().takeIf { containerColor == Color.Unspecified }
    Card(
        shape = HomeHeroStyle.CardShape,
        colors = CardDefaults.cardColors(containerColor = if (block != null) Color.Transparent else container, contentColor = foreground),
        modifier = modifier.boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Block draws its collections as locked tiles too; a short card keeps the plain rows on one colour.
            val tiles = block?.takeIf { maxHeight >= ShortHeroHeight }
            // Material's minSize includes an off-screen anchor; visible peeks start at 40dp.
            val minimumPeekWidth = with(LocalDensity.current) { 40.dp.toPx() }
            // In the carousel the reveal also hides the words while the tablet row's edge cuts the card.
            val reveal = LocalHeroPeekReveal.current
            val contentAlpha = { reveal?.alpha ?: HeroPeekMotion.contentAlpha(carouselItemDrawInfo.expansion(minimumPeekWidth)) }
            val contentVisible by remember(carouselItemDrawInfo, minimumPeekWidth, reveal) {
                derivedStateOf { carouselItemDrawInfo == null || contentAlpha() > 0f }
            }
            val fades = Modifier.graphicsLayer { alpha = contentAlpha() }.then(if (contentVisible) Modifier else Modifier.clearAndSetSemantics {})
            val header: @Composable (Modifier) -> Unit = { HeroGridHeader(title, displayItems.size, foreground, it) }
            if (tiles != null) {
                BlockCollection(
                    items = displayItems,
                    mode = mode,
                    tiles = tiles,
                    playing = HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying),
                    enabled = contentVisible,
                    words = fades,
                    onCellClick = onCellClick,
                    onPlaybackClick = onPlaybackClick,
                    header = header,
                )
            } else {
                Column(Modifier.fillMaxSize().background(container).padding(18.dp).then(fades)) {
                    header(Modifier)
                    Spacer(Modifier.height(12.dp))
                    HeroCollectionRows(displayItems, foreground, Modifier.weight(1f)) { index, podcast, cellModifier, twoColumns ->
                        val nowPlaying = HomePlaybackStateLogic.isHeroItemPlaying(
                            itemEpisodeId = podcast.latestEpisode?.id,
                            itemPodcastId = podcast.id,
                            currentPlayingEpisodeId = currentPlayingEpisodeId,
                            currentPlayingPodcastId = currentPlayingPodcastId,
                            isPlaying = isPlaying,
                        )
                        HeroCollectionRow(
                            podcast = podcast,
                            mode = mode,
                            onClick = onCellClick,
                            onPlaybackClick = onPlaybackClick,
                            nowPlaying = nowPlaying,
                            count = displayItems.size,
                            tag = "home_hero_collection_$index",
                            modifier = cellModifier,
                            twoColumns = twoColumns,
                            enabled = contentVisible,
                            foreground = foreground,
                            artworkColorFilter = artworkColorFilter?.invoke(podcast),
                        )
                    }
                }
            }
            if (carouselItemDrawInfo != null) {
                HeroPeekTitle(title, tiles?.onPlay ?: foreground, { HeroPeekMotion.peekAlpha(carouselItemDrawInfo.expansion(minimumPeekWidth)) }, contentVisible, Modifier.align(Alignment.Center).padding(horizontal = 18.dp))
                HeroCollectionPeekCount(displayItems.size, foreground, { HeroPeekMotion.peekAlpha(carouselItemDrawInfo.expansion(minimumPeekWidth)) }, contentVisible, Modifier.align(Alignment.TopCenter).padding(top = 28.dp))
            } else {
                HeroPeekLabel(title, displayItems.size, container, foreground)
            }
        }
    }
}

@Composable
private fun HeroGridHeader(title: String, count: Int, foreground: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HeroCollectionHeading(title, foreground, Modifier.weight(1f))
        val countDescription = pluralStringResource(R.plurals.home_hero_episode_count, count, count)
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = foreground.copy(alpha = 0.8f),
            modifier = Modifier.testTag("home_hero_collection_count").semantics { contentDescription = countDescription },
        )
    }
}

/**
 * Block's collection: the heading's tile over one tile an episode, each with its cover flush at the
 * start, Play on the cover's corner, then the title over progress and time. The tiles stay while the
 * card peeks; [words] fades what is on them.
 */
@Composable
@Suppress("LongParameterList")
private fun BlockCollection(
    items: List<Podcast>,
    mode: HeroGridMode,
    tiles: BlockTiles,
    playing: HeroPlayingState,
    enabled: Boolean,
    words: Modifier,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    header: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(BlockGap)) {
        Box(Modifier.fillMaxWidth().clip(BlockTileShape).background(tiles.title).then(words).padding(horizontal = 20.dp, vertical = 14.dp)) { header(Modifier) }
        HeroTileGrid(items.size, HeroCollectionLayout.Rows, BlockGap, Modifier.weight(1f)) { index, _, cell ->
            val tile = rememberHeroTile(items[index], index, mode, playing, onCellClick, onPlaybackClick)
            Box(cell.clip(BlockTileShape).background(tiles.play).then(words)) { BlockEpisode(tile, mode, tiles, items.size, enabled) }
        }
    }
}

@Composable
private fun BlockEpisode(tile: HeroTile, mode: HeroGridMode, tiles: BlockTiles, count: Int, enabled: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag(tile.tag).expressiveClickable(enabled = enabled, shape = BlockTileShape, onClick = tile.open)) {
        val art = minOf(maxHeight, maxWidth * 0.4f)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BlockEpisodeCover(tile, tiles, enabled, Modifier.width(art).fillMaxHeight())
            Column(Modifier.weight(1f).padding(end = 14.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HeroTileTitle(tile, tiles.onPlay, if (count <= 2) HeroWideTileSteps else BlockEpisodeSteps, Modifier.weight(1f, fill = false))
                HeroCollectionMetadata(tile.podcast, mode, tiles.onPlay, tile.playing, tile.tag)
            }
        }
    }
}

/** Block's covers are Play themselves: the whole cover plays or pauses, with a button in its corner to say so. */
@Composable
private fun BlockEpisodeCover(tile: HeroTile, tiles: BlockTiles, enabled: Boolean, modifier: Modifier) {
    val label = stringResource(if (tile.playing) R.string.home_hero_pause else R.string.home_hero_play)
    val action = if (tile.podcast.latestEpisode == null) {
        Modifier
    } else {
        Modifier.semantics {
            contentDescription = label
            role = Role.Button
        }.expressiveClickable(enabled = enabled, shape = BlockTileShape, onClick = tile.play)
    }
    Box(modifier.testTag("${tile.tag}_artwork").then(action)) {
        OptimizedImage(
            url = tile.podcast.imageUrl,
            fallbackUrls = tile.podcast.artworkUrls(),
            proxyWidth = 400,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(BlockTileShape),
        )
        if (tile.podcast.latestEpisode != null) {
            Box(Modifier.align(Alignment.BottomEnd).size(CollectionPlayTarget).testTag("${tile.tag}_play"), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp).background(tiles.title, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(heroPlayIcon(hasEpisode = true, pause = tile.playing), null, Modifier.size(22.dp), tint = tiles.onTitle)
                }
            }
        }
    }
}

private val BlockEpisodeSteps = listOf(HeroTitleStep(17, 20, 2), HeroTitleStep(15, 18, 2), HeroTitleStep(14, 17, 3))

/** The regular header stays in place while the independent vertical preview fades away. */
@Composable
private fun HeroCollectionHeading(title: String, foreground: Color, modifier: Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = GoogleSansWeight.bold),
        color = foreground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize, stepSize = 1.sp),
        modifier = modifier.testTag("home_hero_collection_heading").semantics { heading() },
    )
}

/**
 * What a card without a picture at its middle shows while it peeks: its [title] running up a plain
 * [container], under the number of episodes for a collection. Nothing outside the carousel.
 */
@Composable
internal fun BoxScope.HeroPeekLabel(title: String, count: Int?, container: Color, foreground: Color) {
    val peek = heroPeekContent()
    val reveal = peek.reveal ?: return
    Box(Modifier.matchParentSize().graphicsLayer { alpha = reveal.peekAlpha }.background(container))
    // A single card is already named for screen readers by its own tap.
    val said = if (count == null) Modifier.clearAndSetSemantics { testTag = "home_hero_peek_title" } else Modifier
    HeroPeekTitle(title, foreground, { reveal.peekAlpha }, peek.shown, Modifier.align(Alignment.Center).padding(horizontal = 18.dp).then(said))
    if (count != null) HeroCollectionPeekCount(count, foreground, { reveal.peekAlpha }, peek.shown, Modifier.align(Alignment.TopCenter).padding(top = 28.dp))
}

@Composable
private fun HeroPeekTitle(title: String, foreground: Color, peekAlpha: () -> Float, contentVisible: Boolean, modifier: Modifier) {
    val minimumPeekWidth = with(LocalDensity.current) { 40.dp.toPx() }
    val peekInset = with(LocalDensity.current) { 12.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Text(
        title,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = GoogleSansWeight.semiBold, letterSpacing = 0.3.sp),
        color = foreground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize, stepSize = 1.sp),
        modifier = modifier.testTag("home_hero_collection_peek")
            .then(if (contentVisible) Modifier.clearAndSetSemantics {} else Modifier.semantics { heading() })
            .graphicsLayer {
                alpha = peekAlpha()
                rotationZ = if (rtl) 90f else -90f
                scaleX = minOf(1f, (minimumPeekWidth - peekInset).coerceAtLeast(1f) / size.height.coerceAtLeast(1f))
                scaleY = scaleX
            },
    )
}

@Composable
private fun HeroCollectionPeekCount(count: Int, foreground: Color, peekAlpha: () -> Float, contentVisible: Boolean, modifier: Modifier) {
    val description = pluralStringResource(R.plurals.home_hero_episode_count, count, count)
    Text(
        count.toString(),
        style = MaterialTheme.typography.labelLarge,
        color = foreground.copy(alpha = 0.75f),
        modifier = modifier.testTag("home_hero_collection_peek_count")
            .then(if (contentVisible) Modifier.clearAndSetSemantics {} else Modifier.semantics { contentDescription = description })
            .graphicsLayer { alpha = peekAlpha() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun CarouselItemDrawInfo?.expansion(minimumPeekWidth: Float): Float =
    if (this == null) 1f else HeroPeekMotion.expansion(size, maxOf(minSize, minimumPeekWidth), maxSize)

@Composable
@Suppress("LongParameterList") // Row state and independent navigation/playback targets stay local to Home.
private fun HeroCollectionRow(
    podcast: Podcast,
    mode: HeroGridMode,
    onClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    nowPlaying: Boolean,
    count: Int,
    tag: String,
    modifier: Modifier,
    twoColumns: Boolean,
    enabled: Boolean,
    foreground: Color,
    artworkColorFilter: ColorFilter?,
) {
    val currentPodcast by rememberUpdatedState(podcast)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentPlaybackClick by rememberUpdatedState(onPlaybackClick)
    BoxWithConstraints(modifier) {
        // A short hero (sideways phones, split-screen halves) leaves rows too low for the artwork and two
        // lines of words: the row keeps a square cover and its title, and drops the progress line.
        // Two to a line, a row keeps a Play-sized cover and one title line beside it.
        val compact = twoColumns || maxHeight < CollectionRowCompactHeight
        val padding = if (compact) 4.dp else 10.dp
        val artworkSize = if (twoColumns) CollectionPlayTarget else collectionArtworkSize(count, maxWidth, maxHeight, compact, padding)
        Row(
            Modifier.fillMaxSize().testTag(tag)
                .expressiveClickable(enabled = enabled, shape = HomeHeroStyle.CollectionArtworkShape) { currentOnClick(currentPodcast) }
                // Compact rows let the cover's Play target take the row's full height (at least 48dp).
                .padding(vertical = if (compact) 0.dp else padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val playbackLabel = stringResource(if (nowPlaying) R.string.home_hero_pause else R.string.home_hero_play)
            val artworkAction = if (podcast.latestEpisode != null) {
                Modifier.semantics {
                    contentDescription = playbackLabel
                    role = Role.Button
                }.expressiveClickable(enabled = enabled, shape = HomeHeroStyle.CollectionArtworkShape) { currentPlaybackClick(currentPodcast) }
            } else {
                Modifier
            }
            // On compact rows the cover keeps its drawn size; the target around it is at least 48dp each way.
            val target = if (compact) {
                Modifier.width(maxOf(artworkSize, CollectionPlayTarget)).fillMaxHeight()
            } else {
                Modifier.size(artworkSize)
            }
            Box(target.testTag("${tag}_artwork").then(artworkAction), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.size(artworkSize)) {
                OptimizedImage(
                    url = podcast.imageUrl,
                    fallbackUrls = podcast.artworkUrls(),
                    proxyWidth = 400,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = artworkColorFilter,
                    modifier = Modifier.fillMaxSize().clip(HomeHeroStyle.CollectionArtworkShape),
                )
                if (podcast.latestEpisode != null) {
                    HeroCollectionPlayback(
                        nowPlaying,
                        Modifier.align(Alignment.BottomEnd).testTag("${tag}_play"),
                    )
                }
            }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                HeroCollectionTitle(podcast, count, foreground, "${tag}_title", maxLines = if (compact) 1 else null)
                if (!compact) HeroCollectionMetadata(podcast, mode, foreground, nowPlaying, tag)
            }
        }
    }
}

@Composable
private fun HeroCollectionPlayback(playing: Boolean, modifier: Modifier) {
    Box(
        modifier.size(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(32.dp).background(Color.Black.copy(alpha = 0.62f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun HeroCollectionTitle(podcast: Podcast, count: Int, foreground: Color, tag: String, maxLines: Int? = null) {
    Text(
        podcast.latestEpisode?.title?.ifEmpty { podcast.title } ?: podcast.title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontSize = if (count <= 2) 18.sp else 15.sp,
            lineHeight = if (count <= 2) 22.sp else 18.sp,
            fontWeight = GoogleSansWeight.bold,
        ),
        color = foreground,
        maxLines = maxLines ?: if (count <= 2) 3 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun HeroCollectionMetadata(podcast: Podcast, mode: HeroGridMode, foreground: Color, playing: Boolean, tag: String) {
    val resume = mode == HeroGridMode.Resume
    val progress = HomeHeroStyle.progress(podcast)
    val minutes = HomeHeroStyle.minutes(podcast, resume)
    val showProgress = resume && progress > 0f
    if (!showProgress && minutes == null) return
    Row(
        Modifier.fillMaxWidth().testTag("${tag}_metadata"),
        horizontalArrangement = Arrangement.spacedBy(HeroMetadataGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showProgress) {
            HeroProgress(progress, foreground, foreground.copy(alpha = 0.2f), modifier = Modifier.weight(1f).testTag("${tag}_progress"), playing = playing)
        }
        HeroMetadataTime(heroTimeOptions(podcast, resume), foreground.copy(alpha = 0.85f), "${tag}_time", beside = showProgress)
    }
}

/**
 * The time at the end of a collection tile's progress line: the fullest of [times] that leaves the line
 * [HeroLeastProgress] when it sits [beside] one, and the shortest shrunk to fit, so it isn't cut mid-number.
 */
@Composable
internal fun RowScope.HeroMetadataTime(times: List<String>, color: Color, tag: String, beside: Boolean) {
    if (times.isEmpty()) return
    val style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
    Box(if (beside) Modifier.heroLeavesProgress() else Modifier.weight(1f)) { HeroFitLine(times, style, color, tag, minSize = 9.sp) }
}

/** Keeps [HeroLeastProgress] of the row, and the gap after it, free for the progress line before this one. */
private fun Modifier.heroLeavesProgress() = layout { measurable, constraints ->
    val most = (constraints.maxWidth - (HeroLeastProgress + HeroMetadataGap).roundToPx()).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = most))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private val HeroLeastProgress = 24.dp

/** Between a collection tile's progress line and its time. */
internal val HeroMetadataGap = 8.dp

/** Collection rows lower than this (a short hero) show a square cover and one title line. */
private val CollectionRowCompactHeight = 64.dp

/** The smallest Play target a collection row's cover may have, and so the lowest row a short hero shows. */
internal val CollectionPlayTarget = 48.dp

/** Rows between collection rows. */
private val CollectionDivider = 1.dp

/**
 * How many columns [count] collection rows take in [height]. Portrait phones and tablets stack every
 * row; a short hero (sideways phones, split-screen halves) that can't keep each row's Play cover a
 * full [CollectionPlayTarget] tall lays the rows out two to a line, so every episode stays on the card.
 */
internal fun collectionColumns(height: Dp, count: Int): Int {
    if (count <= 1) return 1
    val fit = ((height + CollectionDivider) / (CollectionPlayTarget + CollectionDivider)).toInt()
    return if (fit >= count) 1 else 2
}

/** The collection's rows, stacked or two to a line ([collectionColumns]), each given [cell]'s modifier. */
@Composable
private fun HeroCollectionRows(
    items: List<Podcast>,
    foreground: Color,
    modifier: Modifier,
    cell: @Composable (index: Int, podcast: Podcast, modifier: Modifier, twoColumns: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val columns = collectionColumns(maxHeight, items.size)
        Column(Modifier.fillMaxSize()) {
            items.chunked(columns).forEachIndexed { line, lineItems ->
                if (line > 0) HorizontalDivider(color = foreground.copy(alpha = 0.15f))
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    lineItems.forEachIndexed { column, podcast ->
                        cell(line * columns + column, podcast, Modifier.weight(1f).fillMaxHeight(), columns > 1)
                    }
                    repeat(columns - lineItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A collection row's cover: larger for fewer, wider rows; on compact rows no taller than the row allows. */
private fun collectionArtworkSize(count: Int, width: Dp, height: Dp, compact: Boolean, padding: Dp): Dp {
    val preferred = when {
        count <= 2 && width >= 254.dp -> 98.dp
        count <= 2 -> 78.dp
        count == 3 && width >= 254.dp -> 78.dp
        else -> 68.dp
    }
    return if (compact) minOf(preferred, (height - padding * 2).coerceAtLeast(0.dp)) else preferred
}
