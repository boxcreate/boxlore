package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import cx.aswin.boxlore.core.designsystem.theme.ArtworkTones
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.feature.home.SmartHeroItem

/** A cover's shape, and how far the copy behind it is turned so that its corners show past the cover. */
private class ShowShape(val polygon: RoundedPolygon, val turn: Float)

/** The Material shapes a show's cover can be cut into. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val ShowShapes = listOf(
    ShowShape(MaterialShapes.Arch, 20f),
    ShowShape(MaterialShapes.Flower, 22f),
    ShowShape(MaterialShapes.Pill, 90f),
    ShowShape(MaterialShapes.Cookie6Sided, 30f),
    ShowShape(MaterialShapes.Clover4Leaf, 14f),
    ShowShape(MaterialShapes.Sunny, 22f),
    ShowShape(MaterialShapes.Cookie9Sided, 20f),
    ShowShape(MaterialShapes.Gem, 30f),
)

/** Which of the shapes a show gets: always the same one, from its ID alone. */
internal fun heroShapeIndex(showId: String): Int = showId.hashCode().mod(ShowShapes.size)

/** The shapes of a few shows seen together: each its own, or the next free one when an earlier show has it. */
internal fun heroShapeIndexes(showIds: List<String>): List<Int> {
    val taken = mutableListOf<Int>()
    showIds.forEach { id ->
        val own = heroShapeIndex(id)
        taken += ShowShapes.indices.map { (own + it) % ShowShapes.size }.firstOrNull { it !in taken } ?: own
    }
    return taken
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun heroShapeAt(index: Int): Shape = ShowShapes[index].polygon.toShape()

@Composable
internal fun heroShowShape(showId: String): Shape = heroShapeAt(heroShapeIndex(showId))

private fun heroShapeTurn(showId: String): Float = ShowShapes[heroShapeIndex(showId)].turn

/**
 * The Shapes hero card: the show's cover cut into a Material shape of its own ([heroShowShape]), with
 * the same shape turned behind it in a neighbouring colour. The time sits on a pill at the top, the
 * title below the cover, and Play in the bottom corner; tapping the card opens the episode.
 */
@Composable
@Suppress("LongParameterList")
internal fun ShapesHeroCard(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    currentPlayingPodcastId: String?,
    currentPlayingEpisodeId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    val tones = rememberHeroTones(state.imageUrl)
    val shape = heroShowShape(item.podcast.id)
    val hasEpisode = item.podcast.latestEpisode != null
    HeroCardShell(item, "home_hero_shapes", tones.field, tones.content, onArrowClick, modifier) {
        if (maxHeight < ShortHeroHeight) {
            HeroShortBody(item, state, tones, shape, onClick, onArrowClick)
            return@HeroCardShell
        }
        val peek = heroPeekContent()
        val art = minOf(maxHeight * 0.515f, ShapesArt, maxWidth * 0.68f)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(art + 28.dp).padding(top = 14.dp), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.size(art).rotate(heroShapeTurn(item.podcast.id)).background(tones.tertiary, shape))
                HeroCover(item, state, Modifier.size(art).clip(shape), proxyWidth = 600)
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp).heroPeekFade(peek), contentAlignment = Alignment.CenterStart) {
                HeroTitleText(heroTitle(item), tones.content, HeroTitleSteps)
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, bottom = 14.dp).heroPeekFade(peek),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroSupportingText(heroSupportingName(item), tones.softContent, Modifier.weight(1f).heroPeekBeforeEndButton(peek), maxLines = 2)
                HeroPlayButton(
                    label = heroActionOptions(item, state.pause, state.resume, withTime = true).first(),
                    icon = heroPlayIcon(hasEpisode, state.pause),
                    container = tones.accent,
                    content = tones.onAccent,
                    shape = heroPlayShape(state.pause, rest = 24.dp, playing = 36.dp),
                    onClick = if (hasEpisode) onClick else onArrowClick,
                    modifier = Modifier.heroPeekEndButton(peek).size(72.dp).testTag("home_hero_play"),
                    iconSize = 36.dp,
                )
            }
        }
        HeroFactsPill(item, state, tones, Modifier.padding(16.dp).widthIn(max = maxWidth * 0.8f))
    }
}

/** The card's time or reason to be here on a dark pill, filled as far as the listener has got. */
@Composable
private fun HeroFactsPill(item: SmartHeroItem, state: HeroCardState, tones: ArtworkTones, modifier: Modifier) {
    val facts = heroFacts(item)
    if (facts.isEmpty()) return
    val colors = HeroActionColors.filling(tones, state.progress)
    Box(modifier.heroPeekFade(heroPeekContent()).clip(CircleShape).background(colors.play), contentAlignment = Alignment.Center) {
        state.progress?.let { HeroProgressFill(it.value, colors.fill, Modifier.matchParentSize()) }
        HeroFitLine(
            facts,
            HeroContextTypography.label().copy(fontWeight = GoogleSansWeight.bold),
            colors.onPlay,
            "home_hero_context",
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** Shapes' Jump back in and New episodes cards: every show's cover in its own shape, with Play on its corner. */
@Composable
@Suppress("LongParameterList")
internal fun ShapesHeroGridCard(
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
    val card = rememberHeroTones(items.firstOrNull()?.imageUrl)
    HeroCollectionCard(
        items,
        title,
        mode,
        onCellClick,
        onPlaybackClick,
        HeroPlayingState(currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying),
        tag = "home_hero_shapes_collection",
        modifier = modifier,
    ) { tile, wide, cell ->
        val shape = heroShowShape(tile.podcast.id)
        HeroFigureTile(tile, wide, card, cell, playCorner = 13.dp) {
            Box(Modifier.fillMaxSize().rotate(heroShapeTurn(tile.podcast.id)).background(tile.tones.raised, shape))
            HeroTileCover(tile, Modifier.fillMaxSize().clip(shape))
        }
    }
}

private val ShapesArt = 214.dp
