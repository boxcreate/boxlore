package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.artworkUrls
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem
import cx.aswin.boxlore.feature.home.logic.HomePlaybackStateLogic

private val CoverShortTitleSteps = listOf(HeroTitleStep(24, 28, 1), HeroTitleStep(22, 26, 2), HeroTitleStep(19, 23, 2))
private val CoverTileShape = RoundedCornerShape(18.dp)

/**
 * The Cover hero card: the whole cover across the top, clear until just above the words, where it fades
 * into a shade ([rememberCoverShade]). Play doubles as the progress bar and says the time left, so
 * nothing else has to. Playback and details use the carousel's callbacks.
 */
@Composable
@Suppress("LongParameterList")
internal fun CoverHeroCard(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    val shade = rememberCoverShade(state.imageUrl)
    HeroCardShell(item, "home_hero_cover", shade.deep, shade.content, onArrowClick, modifier) {
        HeroCover(item, state, Modifier.fillMaxWidth().height(minOf(maxWidth, maxHeight)))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().coverWordsScrim(shade.deep)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        ) {
            // Play is measured first, so long words give way instead of squeezing it.
            HeroWords(
                heroTitle(item),
                heroSupportingLine(item),
                shade.content,
                shade.softContent,
                // On a short card the words stay low, so some of the cover still shows.
                if (this@HeroCardShell.maxHeight < ShortHeroHeight) CoverShortTitleSteps else HeroTitleSteps,
                Modifier.weight(1f, fill = false).padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            CoverActions(item, state, shade, onClick, onArrowClick)
        }
    }
}

/** Play and details in a cover's shade: Play fills with Resume progress over a mid tone of its accent. */
@Composable
@Suppress("LongParameterList")
internal fun CoverActions(
    item: SmartHeroItem,
    state: HeroCardState,
    shade: ArtworkShade,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: HeroActionLook = HeroActionLook(),
) {
    HeroActions(
        pause = state.pause,
        resume = state.resume,
        colors = coverActionColors(shade, state.progress),
        item = item,
        onPlayClick = onPlayClick,
        onDetailsClick = onDetailsClick,
        modifier = modifier,
        progress = state.progress,
        withTime = true,
        look = look,
    )
}

/** With [progress] the button's track is as dark a step from the accent as the label still reads on. */
internal fun coverActionColors(shade: ArtworkShade, progress: HeroProgressState?): HeroActionColors {
    val track = if (progress == null) shade.accent else readableFill(shade.accent, shade.deep, shade.onAccent)
    return HeroActionColors(play = track, onPlay = shade.onAccent, details = shade.container, onDetails = shade.content, fill = shade.accent)
}

/**
 * The Cover collection card: up to four covers as tiles on a solid card, each fading into its own
 * shade behind its title. A tile opens its episode; the Play button on its cover plays or pauses it.
 */
@Composable
@Suppress("LongParameterList")
internal fun CoverHeroGridCard(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val displayItems = items.take(4)
    Card(
        shape = HomeHeroStyle.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = modifier.boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize(),
    ) {
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
            HeroCollectionHeading(title, displayItems.size, MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                coverGridRows(displayItems.size).forEachIndexed { rowIndex, row ->
                    Row(
                        Modifier.weight(coverGridRowWeight(displayItems.size, rowIndex)).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { index ->
                            val podcast = displayItems[index]
                            CoverGridTile(
                                podcast = podcast,
                                mode = mode,
                                wide = coverGridTileIsWide(displayItems.size, index),
                                nowPlaying = HomePlaybackStateLogic.isHeroItemPlaying(
                                    itemEpisodeId = podcast.latestEpisode?.id,
                                    itemPodcastId = podcast.id,
                                    currentPlayingEpisodeId = currentPlayingEpisodeId,
                                    currentPlayingPodcastId = currentPlayingPodcastId,
                                    isPlaying = isPlaying,
                                ),
                                onClick = onCellClick,
                                onPlaybackClick = onPlaybackClick,
                                tag = "home_hero_collection_$index",
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A full-artwork collection's heading and episode count, in the card's content colour. */
@Composable
internal fun HeroCollectionHeading(title: String, count: Int, countColor: Color) {
    Row(
        Modifier.fillMaxWidth().heroPeekFade(heroPeekContent()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = GoogleSansWeight.bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).testTag("home_hero_collection_heading").semantics { heading() },
        )
        val countDescription = pluralStringResource(R.plurals.home_hero_episode_count, count, count)
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = countColor,
            modifier = Modifier.semantics { contentDescription = countDescription },
        )
    }
}

/** Rows of tile positions: two stack full width, three put the first across the top, four make a 2×2 grid. */
internal fun coverGridRows(count: Int): List<List<Int>> = when {
    count <= 0 -> emptyList()
    count == 1 -> listOf(listOf(0))
    count == 2 -> listOf(listOf(0), listOf(1))
    count == 3 -> listOf(listOf(0), listOf(1, 2))
    else -> listOf(listOf(0, 1), listOf(2, 3))
}

/** The first of three tiles runs across the top, so its row is a little taller. */
internal fun coverGridRowWeight(count: Int, row: Int): Float = if (count == 3 && row == 0) 1.2f else 1f

/** A tile alone in its row has room for a bigger title. */
internal fun coverGridTileIsWide(count: Int, index: Int): Boolean = count <= 2 || (count == 3 && index == 0)

@Composable
@Suppress("LongParameterList")
private fun CoverGridTile(
    podcast: Podcast,
    mode: HeroGridMode,
    wide: Boolean,
    nowPlaying: Boolean,
    onClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    tag: String,
    modifier: Modifier,
) {
    val currentPodcast by rememberUpdatedState(podcast)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPlayback by rememberUpdatedState(onPlaybackClick)
    val shade = rememberCoverShade(podcast.imageUrl)
    val resume = mode == HeroGridMode.Resume
    val duration = HomeHeroStyle.minutes(podcast, resume)?.let { heroDurationText(it) }
    val peek = heroPeekContent()
    BoxWithConstraints(
        modifier.clip(CoverTileShape).background(shade.deep).testTag(tag)
            .expressiveClickable(enabled = peek.shown, shape = CoverTileShape) { currentOnClick(currentPodcast) },
    ) {
        // On a short card (sideways phones, split-screen halves) the words reach the tile's top: they keep
        // clear of the Play button and drop to two lines, and Play draws above them.
        val short = maxHeight < CoverTileShortHeight
        OptimizedImage(
            url = podcast.imageUrl,
            fallbackUrls = podcast.artworkUrls(),
            proxyWidth = 400,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // A new episode's length sits on its cover; Resume tiles keep time left beside their progress.
        if (!resume && duration != null) {
            CoverTileLength(duration, shade, Modifier.align(Alignment.TopStart).heroPeekFade(peek).padding(10.dp).testTag("${tag}_time"))
        }
        CoverTileCopy(
            title = podcast.latestEpisode?.title?.ifEmpty { podcast.title } ?: podcast.title,
            wide = wide,
            shade = shade,
            progress = HomeHeroStyle.progress(podcast).takeIf { resume && it > 0f },
            timesLeft = if (resume) heroTimeOptions(podcast, resume = true) else emptyList(),
            nowPlaying = nowPlaying,
            tag = tag,
            peek = peek,
            modifier = Modifier.align(Alignment.BottomStart),
            endInset = if (short) CoverTilePlayReserve else 0.dp,
            maxTitleLines = if (short) 2 else null,
        )
        if (podcast.latestEpisode != null) {
            CoverTilePlayback(nowPlaying, shade, peek.shown, Modifier.align(Alignment.TopEnd).heroPeekFade(peek).testTag("${tag}_play")) {
                currentOnPlayback(currentPodcast)
            }
        }
    }
}

/** Tiles lower than this (a short card) keep their words clear of the Play button. */
private val CoverTileShortHeight = 120.dp

/** The Play button and its inset from the tile's end, which short tiles' words keep clear of. */
private val CoverTilePlayReserve = 40.dp

/**
 * The tile's title over its shade, then Resume progress and time left on one row. Like the single Cover
 * card, the shade is there while the card peeks; only the words fade in with [peek], so the tile's colours
 * don't all arrive at once as the card slides into place.
 */
@Composable
@Suppress("LongParameterList")
private fun CoverTileCopy(
    title: String,
    wide: Boolean,
    shade: ArtworkShade,
    progress: Float?,
    timesLeft: List<String>,
    nowPlaying: Boolean,
    tag: String,
    peek: HeroPeekContent,
    modifier: Modifier,
    endInset: Dp = 0.dp,
    maxTitleLines: Int? = null,
) {
    Box(modifier.fillMaxWidth().coverScrim(shade.deep, fade = 64.dp, solid = 8.dp)) {
        Column(
            Modifier.fillMaxWidth().heroPeekFade(peek).padding(start = 10.dp, end = 10.dp + endInset, top = 2.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = if (wide) 17.sp else 13.sp,
                    lineHeight = if (wide) 21.sp else 17.sp,
                    fontWeight = GoogleSansWeight.bold,
                ),
                color = shade.content,
                maxLines = maxTitleLines ?: if (wide) 2 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("${tag}_title"),
            )
            if (progress != null || timesLeft.isNotEmpty()) {
                // Progress and time left share one row, as on the solid cards.
                Row(
                    Modifier.fillMaxWidth().testTag("${tag}_metadata"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (progress != null) {
                        HeroProgress(progress, shade.accent, shade.container, Modifier.weight(1f).testTag("${tag}_progress"), playing = nowPlaying)
                    }
                    HeroMetadataTime(timesLeft, shade.softContent, "${tag}_time", beside = progress != null)
                }
            }
        }
    }
}

/** A new episode's length on a solid chip in the tile's shade. */
@Composable
private fun CoverTileLength(length: String, shade: ArtworkShade, modifier: Modifier) {
    Text(
        length,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        fontWeight = GoogleSansWeight.semiBold,
        color = shade.content,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(shade.deep).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * Play or Pause on the tile's cover, a 36dp button inside a 48dp target. It is dark with a light glyph,
 * so it never blends into a cover of its own accent colour.
 */
@Composable
private fun CoverTilePlayback(playing: Boolean, shade: ArtworkShade, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(if (playing) R.string.home_hero_pause else R.string.home_hero_play)
    Box(
        modifier.size(48.dp)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .expressiveClickable(enabled = enabled, shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).background(shade.deep, heroPlayShape(playing, rest = 18.dp, playing = 11.dp)), contentAlignment = Alignment.Center) {
            Icon(heroPlayIcon(hasEpisode = true, pause = playing), contentDescription = null, tint = shade.accent, modifier = Modifier.size(22.dp))
        }
    }
}
