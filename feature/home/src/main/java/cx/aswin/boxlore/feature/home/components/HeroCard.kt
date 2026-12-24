package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.model.artworkUrls
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.R
import cx.aswin.boxlore.feature.home.SmartHeroItem

/** Block's tile colours, from the theme roles its card is drawn in ([BlockHeroColors]). */
internal data class BlockTiles(val title: Color, val onTitle: Color, val facts: Color, val onFacts: Color, val play: Color, val fill: Color, val onPlay: Color)

@Composable
internal fun blockTiles(): BlockTiles {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val play = if (dark) HomeHeroStyle.secondaryContainer(colors) else colors.primaryContainer
    return BlockTiles(
        title = heroContainerColor(),
        onTitle = heroContentColor(),
        facts = colors.tertiaryContainer,
        onFacts = colors.onTertiaryContainer,
        play = play,
        fill = readableFill(play, colors.primary, colors.onPrimaryContainer),
        onPlay = colors.onPrimaryContainer,
    )
}

/**
 * The Block hero card: four solid tiles that lock together. The time, rank or trend stands beside the
 * cover, the title fills the wide tile below, and Play (filled as far as the listener has got) and
 * details close the card. Large text puts the first tile across the top; a short card sets the cover
 * beside the title.
 */
@Composable
@Suppress("LongParameterList") // Existing action and playback callbacks.
fun HeroCard(
    item: SmartHeroItem,
    onClick: () -> Unit,
    onArrowClick: () -> Unit,
    currentPlayingPodcastId: String? = null,
    currentPlayingEpisodeId: String? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tiles = blockTiles()
    val state = heroCardState(item, currentPlayingPodcastId, currentPlayingEpisodeId, isPlaying)
    Card(
        onClick = onArrowClick,
        shape = HomeHeroStyle.CardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = tiles.onTitle),
        modifier = modifier.heroPeekCardLabel(heroPeekContent(), heroTitle(item)).boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag("home_hero_block"),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < BlockShortHeight
            val scale = LocalDensity.current.fontScale
            val topHeight = blockTopHeight(maxWidth, maxHeight)
            val factsWidth = maxOf(BlockFactsWidth, maxWidth * 0.33f)
            Column(verticalArrangement = Arrangement.spacedBy(BlockGap)) {
                when {
                    short -> BlockShortTiles(item, state, tiles, Modifier.weight(1f))
                    scale > BlockWideFontScale -> {
                        BlockFacts(item, tiles, wide = true, Modifier.fillMaxWidth())
                        HeroCover(item, state, Modifier.fillMaxWidth().weight(BlockWideArtShare).clip(BlockTileShape))
                        BlockTitle(item, tiles, Modifier.fillMaxWidth().weight(1f))
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth().height(topHeight), horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
                            BlockFacts(item, tiles, wide = false, Modifier.width(factsWidth).fillMaxHeight())
                            HeroCover(item, state, Modifier.weight(1f).fillMaxHeight().clip(BlockTileShape))
                        }
                        BlockTitle(item, tiles, Modifier.fillMaxWidth().weight(1f))
                    }
                }
                // While the card peeks its buttons are faded out, so a plain tile closes it at the foot.
                Box(Modifier.heroPeekStandIn(heroPeekContent(), tiles.play, BlockTileCorner)) {
                    HeroActions(
                        pause = state.pause,
                        resume = state.resume,
                        colors = HeroActionColors(tiles.play, tiles.onPlay, tiles.facts, tiles.onFacts, tiles.fill),
                        item = item,
                        onPlayClick = onClick,
                        onDetailsClick = onArrowClick,
                        progress = state.progress,
                        // The short card has no tile for the time, so Play says it.
                        withTime = short,
                        look = if (short) BlockShortActions else BlockActions,
                    )
                }
            }
        }
    }
}

/** The time and cover tiles' height: near square covers, leaving the title its room on lower cards. */
internal fun blockTopHeight(width: Dp, height: Dp): Dp = minOf(width * 0.62f, height * BlockTopShare)

@Composable
private fun BlockFacts(item: SmartHeroItem, tiles: BlockTiles, wide: Boolean, modifier: Modifier) {
    Box(modifier.clip(BlockTileShape).background(tiles.facts).testTag("home_hero_lead"), contentAlignment = Alignment.CenterStart) {
        HeroCardContext(item, tiles.onFacts, wide, Modifier.fillMaxWidth().padding(horizontal = if (wide) 16.dp else 12.dp, vertical = 10.dp))
    }
}

@Composable
private fun BlockTitle(item: SmartHeroItem, tiles: BlockTiles, modifier: Modifier, supporting: String = heroSupportingName(item)) {
    Box(modifier.clip(BlockTileShape).background(tiles.title).padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
        HeroWords(heroTitle(item), supporting, tiles.onTitle, tiles.onTitle, BlockTitleSteps)
    }
}

@Composable
private fun BlockShortTiles(item: SmartHeroItem, state: HeroCardState, tiles: BlockTiles, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val art = minOf(maxHeight, maxWidth * 0.4f)
        Row(horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
            HeroCover(item, state, Modifier.width(art).fillMaxHeight().clip(BlockTileShape), proxyWidth = 400)
            BlockTitle(item, tiles, Modifier.weight(1f).fillMaxHeight(), supporting = heroSupportingLine(item))
        }
    }
}

/** Below this height Block shows its cover beside the title. */
internal val BlockShortHeight = 320.dp
internal val BlockGap = 4.dp
internal const val BlockTopShare = 0.475f
private val BlockTileCorner = 8.dp
internal val BlockTileShape = RoundedCornerShape(BlockTileCorner)
internal val BlockActions = HeroActionLook(height = 68.dp, gap = BlockGap, details = 72.dp, outer = 32.dp, inner = 8.dp, outerTop = 8.dp)
internal val BlockShortActions = BlockActions.copy(height = 56.dp)
private val BlockFactsWidth = 104.dp
private const val BlockWideFontScale = 1.3f
private const val BlockWideArtShare = 0.8f
private val BlockTitleSteps = listOf(
    HeroTitleStep(30, 34, 2),
    HeroTitleStep(27, 31, 2),
    HeroTitleStep(24, 28, 3),
    HeroTitleStep(21, 25, 3),
    HeroTitleStep(18, 22, 4),
    HeroTitleStep(16, 20, 5),
)

/** Spotlight tries the show's art first; every other solo hero tries its episode's art, then the show's. */
internal fun heroArtworkSources(item: SmartHeroItem): List<String?> =
    if (item.type == HeroType.SPOTLIGHT) item.podcast.artworkUrls() else item.podcast.latestEpisode?.artworkUrls(item.podcast) ?: item.podcast.artworkUrls()

@Composable
internal fun heroTitleStyle() = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 29.sp, fontWeight = GoogleSansWeight.bold, lineBreak = LineBreak.Heading)

internal fun heroTitle(item: SmartHeroItem) = (if (item.type == HeroType.SPOTLIGHT) item.podcast.title else item.description ?: item.podcast.latestEpisode?.title ?: item.podcast.title).replace("+", " ")

internal fun heroSupportingName(item: SmartHeroItem) =
    (if (item.type == HeroType.SPOTLIGHT) item.podcast.artist else item.podcast.title).replace("+", " ")

@Composable
internal fun heroActionLabel(item: SmartHeroItem, pause: Boolean, resume: Boolean) = stringResource(
    when {
        item.podcast.latestEpisode == null -> R.string.home_hero_show_details
        pause -> R.string.home_hero_pause
        resume -> R.string.home_hero_resume
        item.type == HeroType.SPOTLIGHT -> R.string.home_hero_play_latest
        else -> R.string.home_hero_play
    },
)
