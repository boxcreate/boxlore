package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.ExpressivePressFeedback
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.artworkUrls
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.logic.HomePlaybackStateLogic

/** One episode in a Jump back in or New episodes card, with its own colours and actions. */
internal class HeroTile(
    val podcast: Podcast,
    /** The time left or a new episode's length ([heroTimeOptions]). */
    val times: List<String>,
    val progress: Float?,
    val playing: Boolean,
    val tones: ArtworkTones,
    val tag: String,
    val open: () -> Unit,
    val play: () -> Unit,
) {
    val title: String get() = podcast.latestEpisode?.title?.ifEmpty { podcast.title } ?: podcast.title
}

/** How a collection places its episodes: a grid (two or three get wide tiles), or one row each. */
internal enum class HeroCollectionLayout { Grid, Rows }

/**
 * The card every solid style draws its Jump back in and New episodes collections on: the heading and
 * count, then up to four episodes as the style's own [tile]. A tap on a tile opens its episode; the
 * Play button the style draws in it plays or pauses. A short card shows the plain rows instead, so
 * every episode and its full-size Play target stay on it.
 */
@Composable
@Suppress("LongParameterList")
internal fun HeroCollectionCard(
    items: List<Podcast>,
    title: String,
    mode: HeroGridMode,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
    playing: HeroPlayingState,
    tag: String,
    modifier: Modifier = Modifier,
    layout: HeroCollectionLayout = HeroCollectionLayout.Grid,
    gap: Dp = 4.dp,
    artworkFilter: (@Composable (Podcast) -> ColorFilter?)? = null,
    tile: @Composable (HeroTile, wide: Boolean, Modifier) -> Unit,
) {
    val display = items.take(4)
    val card = rememberHeroTones(display.firstOrNull()?.imageUrl)
    BoxWithConstraints(modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroGridCard(
                items = display,
                title = title,
                mode = mode,
                onCellClick = onCellClick,
                currentPlayingPodcastId = playing.podcastId,
                currentPlayingEpisodeId = playing.episodeId,
                isPlaying = playing.isPlaying,
                modifier = Modifier.testTag(tag),
                onPlaybackClick = onPlaybackClick,
                containerColor = card.field,
                contentColor = card.content,
                artworkColorFilter = artworkFilter,
            )
            return@BoxWithConstraints
        }
        Card(
            shape = HomeHeroStyle.CardShape,
            colors = CardDefaults.cardColors(containerColor = card.field, contentColor = card.content),
            modifier = Modifier.boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag(tag),
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(PaddingValues(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 8.dp))) {
                    Box(Modifier.padding(horizontal = 4.dp)) { HeroCollectionHeading(title, display.size, card.softContent) }
                    Spacer(Modifier.height(10.dp))
                    HeroTileGrid(display.size, layout, gap, Modifier.weight(1f)) { index, wide, cell ->
                        tile(rememberHeroTile(display[index], index, mode, playing, onCellClick, onPlaybackClick), wide, cell)
                    }
                }
                HeroPeekLabel(title, display.size, card.field, card.content)
            }
        }
    }
}

/** Lays [count] tiles out as [coverGridRows] does, or one to a row. */
@Composable
internal fun HeroTileGrid(count: Int, layout: HeroCollectionLayout, gap: Dp, modifier: Modifier, cell: @Composable (index: Int, wide: Boolean, Modifier) -> Unit) {
    val rows = if (layout == HeroCollectionLayout.Rows) (0 until count).map(::listOf) else coverGridRows(count)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { index -> cell(index, row.size == 1, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
internal fun rememberHeroTile(
    podcast: Podcast,
    index: Int,
    mode: HeroGridMode,
    playing: HeroPlayingState,
    onCellClick: (Podcast) -> Unit,
    onPlaybackClick: (Podcast) -> Unit,
): HeroTile {
    val current by rememberUpdatedState(podcast)
    val open by rememberUpdatedState(onCellClick)
    val play by rememberUpdatedState(onPlaybackClick)
    val resume = mode == HeroGridMode.Resume
    return HeroTile(
        podcast = podcast,
        times = heroTimeOptions(podcast, resume),
        progress = HomeHeroStyle.progress(podcast).takeIf { resume && it > 0f },
        playing = HomePlaybackStateLogic.isHeroItemPlaying(
            itemEpisodeId = podcast.latestEpisode?.id,
            itemPodcastId = podcast.id,
            currentPlayingEpisodeId = playing.episodeId,
            currentPlayingPodcastId = playing.podcastId,
            isPlaying = playing.isPlaying,
        ),
        tones = rememberHeroTones(podcast.imageUrl),
        tag = "home_hero_collection_$index",
        open = { open(current) },
        play = { play(current) },
    )
}

/** A tile's tap to its episode, bounded by [shape]. */
@Composable
internal fun Modifier.heroTileOpens(tile: HeroTile, shape: Shape): Modifier =
    testTag(tile.tag).expressiveClickable(enabled = heroPeekContent().shown, shape = shape, onClick = tile.open)

@Composable
internal fun HeroTileCover(tile: HeroTile, modifier: Modifier, colorFilter: ColorFilter? = null) {
    OptimizedImage(
        url = tile.podcast.imageUrl,
        fallbackUrls = tile.podcast.artworkUrls(),
        proxyWidth = 400,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = colorFilter,
        modifier = modifier.testTag("${tile.tag}_artwork"),
    )
}

/** Play or Pause on a tile: a [size] button inside a 48dp target. Tiles without an episode have none. */
@Composable
@Suppress("LongParameterList")
internal fun HeroTilePlay(tile: HeroTile, container: Color, content: Color, modifier: Modifier = Modifier, size: Dp = 40.dp, corner: Dp = size / 2) {
    if (tile.podcast.latestEpisode == null) return
    val peek = heroPeekContent()
    val label = stringResource(if (tile.playing) R.string.home_hero_pause else R.string.home_hero_play)
    Box(
        modifier.heroPeekFade(peek).size(maxOf(HeroTileTarget, size)).testTag("${tile.tag}_play")
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .expressiveClickable(enabled = peek.shown, shape = CircleShape, feedback = ExpressivePressFeedback.Control, onClick = tile.play),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size).background(container, RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
            Icon(heroPlayIcon(hasEpisode = true, pause = tile.playing), null, Modifier.size(size * 0.6f), tint = content)
        }
    }
}

/** A tile's title, shrinking then ending with "…" so it always keeps to [steps]. */
@Composable
internal fun HeroTileTitle(tile: HeroTile, color: Color, steps: List<HeroTitleStep>, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleSmall.copy(fontWeight = GoogleSansWeight.bold, lineBreak = LineBreak.Heading)
    BoxWithConstraints(modifier) {
        val fitted = fitHeroTitle(AnnotatedString(tile.title), style, steps, measurer, constraints.maxWidth, constraints.maxHeight)
        Text(
            tile.title,
            style = fitted.style,
            color = color,
            textAlign = fitted.aligned(align),
            maxLines = fitted.maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag("${tile.tag}_title"),
        )
    }
}

/** A tile's time: without "left" where that is too long, then shrunk to fit, so it isn't cut mid-number. */
@Composable
internal fun HeroTileTime(tile: HeroTile, color: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    HeroFitLine(
        tile.times,
        MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = GoogleSansWeight.semiBold),
        color,
        "${tile.tag}_time",
        modifier,
        align,
        minSize = 10.sp,
    )
}

internal val HeroTileSteps = listOf(HeroTitleStep(15, 18, 2), HeroTitleStep(13, 16, 3))
internal val HeroWideTileSteps = listOf(HeroTitleStep(20, 24, 2), HeroTitleStep(17, 21, 3), HeroTitleStep(15, 18, 4))
internal val HeroTileTarget = 48.dp
