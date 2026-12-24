@file:Suppress("TooManyFunctions") // One small skeleton per hero style.

package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer
import cx.aswin.boxlore.core.prefs.HeroCardStyle

/**
 * The loading card for each hero style, drawn where the loaded card's artwork, words and buttons
 * sit so the reveal settles in place. Every [HeroCardStyle] needs its own branch here, tagged
 * `home_hero_skeleton_<style>`; `HomeHeroSkeletonTest` fails for a style that falls back to Block.
 */
@Composable
internal fun HeroSkeletonCard(style: String) {
    val tones = heroSkeletonTones()
    when (style) {
        HeroCardStyle.COVER -> CoverHeroSkeletonCard(tones)
        HeroCardStyle.DUOTONE -> DuotoneHeroSkeletonCard(tones)
        HeroCardStyle.HALO -> HaloHeroSkeletonCard(tones)
        HeroCardStyle.TIDE -> TideHeroSkeletonCard(tones)
        HeroCardStyle.MARQUEE -> MarqueeHeroSkeletonCard(tones)
        HeroCardStyle.HEADLINE -> HeadlineHeroSkeletonCard(tones)
        HeroCardStyle.LINEUP -> LineupHeroSkeleton(tones)
        HeroCardStyle.BIG_PLAY -> BigPlayHeroSkeletonCard(tones)
        HeroCardStyle.SHAPES -> ShapesHeroSkeletonCard(tones)
        else -> BlockHeroSkeletonCard(tones)
    }
}

/**
 * The next card's sliver: artwork for Cover, Duotone and Tide, whose art fills its middle, and for
 * the campaign slide's art when it is the next card ([promo]); solid otherwise.
 */
@Composable
internal fun HeroSkeletonPeek(style: String, promo: Boolean = false) {
    val tones = heroSkeletonTones()
    val artwork = promo || style == HeroCardStyle.COVER || style == HeroCardStyle.DUOTONE || style == HeroCardStyle.TIDE
    Box(
        Modifier.clip(HomeHeroStyle.CardShape).background(tones.surface)
            .then(if (artwork) Modifier.m3Shimmer(tones.base, tones.highlight) else Modifier),
    )
}

internal data class HeroSkeletonTones(val surface: Color, val base: Color, val highlight: Color, val onArtwork: Color, val onArtworkHighlight: Color)

@Composable
internal fun heroSkeletonTones(): HeroSkeletonTones {
    val ink = MaterialTheme.colorScheme.onSurface
    return HeroSkeletonTones(
        surface = MaterialTheme.colorScheme.surfaceContainer,
        base = ink.copy(alpha = 0.08f),
        highlight = ink.copy(alpha = 0.18f),
        // Lines drawn over the artwork's own shimmer need a little more weight to show.
        onArtwork = ink.copy(alpha = 0.12f),
        onArtworkHighlight = ink.copy(alpha = 0.24f),
    )
}

/** Whether the loaded cards show their short layouts in this window: the hero's height decides both. */
@Composable
private fun heroSkeletonIsShort() = homeHeroHeight() < ShortHeroHeight

@Composable
private fun SkeletonCard(style: String, tones: HeroSkeletonTones, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(skeletonTag(style)), content = content)
}

/** The short layout the solid styles share ([HeroShortBody]): the cover in the style's [artShape] beside the words, Play below. */
@Composable
private fun ShortHeroSkeletonCard(style: String, tones: HeroSkeletonTones, artShape: Shape) {
    SkeletonCard(style, tones) {
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.shortArtSize(homeHeroHeight()).m3Shimmer(tones.base, tones.highlight, artShape).testTag("home_hero_skeleton_artwork"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonLine(0.9f, 20.dp, tones.base, tones.highlight)
                SkeletonLine(0.6f, 20.dp, tones.base, tones.highlight)
                SkeletonLine(0.45f, 12.dp, tones.base, tones.highlight)
            }
        }
        SkeletonActions(tones.base, tones.highlight, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), HeroShortActions)
    }
}

/** The cover's square on a card [height] tall, inside the card's [HeroShortInset] ([heroShortArt]). */
private fun Modifier.shortArtSize(height: Dp) = layout { measurable, constraints ->
    val side = heroShortArt(constraints.maxWidth.toDp() + HeroShortInset * 2, height).roundToPx()
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(side, side) { placeable.place(0, 0) }
}

/** Block: its four tiles, the cover's shimmering, locked together as the loaded card's are. */
@Composable
private fun BlockHeroSkeletonCard(tones: HeroSkeletonTones) {
    val short = heroSkeletonIsShort()
    val tile = Modifier.clip(BlockTileShape).background(tones.surface)
    Column(
        Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).testTag(skeletonTag(HeroCardStyle.BLOCK)),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        val lines: @Composable (Modifier) -> Unit = { size ->
            Column(size.then(tile).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
                SkeletonLine(0.92f, 22.dp, tones.base, tones.highlight)
                SkeletonLine(0.66f, 22.dp, tones.base, tones.highlight)
                SkeletonLine(0.42f, 14.dp, tones.base, tones.highlight, Modifier.padding(top = 3.dp))
            }
        }
        if (short) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
                Box(Modifier.fillMaxWidth(0.4f).fillMaxHeight().then(tile).m3Shimmer(tones.base, tones.highlight).testTag("home_hero_skeleton_artwork"))
                lines(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(homeHeroHeight() * BlockTopShare), horizontalArrangement = Arrangement.spacedBy(BlockGap)) {
                Column(Modifier.weight(0.33f).fillMaxHeight().then(tile).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    SkeletonLine(0.8f, 26.dp, tones.base, tones.highlight)
                    SkeletonLine(0.55f, 12.dp, tones.base, tones.highlight)
                }
                Box(Modifier.weight(0.67f).fillMaxHeight().then(tile).m3Shimmer(tones.base, tones.highlight).testTag("home_hero_skeleton_artwork"))
            }
            lines(Modifier.weight(1f).fillMaxWidth())
        }
        SkeletonActions(tones.base, tones.highlight, look = if (short) BlockShortActions else BlockActions)
    }
}

/** Cover: the artwork's place fills the card above a solid shade, which holds the title, the show and Play / details. */
@Composable
private fun CoverHeroSkeletonCard(tones: HeroSkeletonTones) {
    SkeletonCard(HeroCardStyle.COVER, tones) {
        Box(Modifier.weight(1f).fillMaxWidth().m3Shimmer(tones.base, tones.highlight))
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            FullArtworkSkeletonCopy(tones.base, tones.highlight)
            Spacer(Modifier.height(14.dp))
            SkeletonActions(tones.base, tones.highlight)
        }
    }
}

/** Duotone: the cover's place across the top with its rounded foot and the sticker's scallop, then the words and actions. */
@Composable
private fun DuotoneHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.DUOTONE, tones, RoundedCornerShape(24.dp))
        return
    }
    SkeletonCard(HeroCardStyle.DUOTONE, tones) {
        Box(Modifier.fillMaxWidth().weight(0.59f).m3Shimmer(tones.base, tones.highlight, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 10.dp).size(96.dp).clip(HeroScallop).background(tones.surface))
        }
        SkeletonFoot(tones, Modifier.weight(0.41f))
    }
}

/** The words and actions under a card's artwork. */
@Composable
private fun SkeletonFoot(tones: HeroSkeletonTones, modifier: Modifier, align: Alignment.Horizontal = Alignment.Start) {
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = align) {
            FullArtworkSkeletonCopy(tones.base, tones.highlight, align)
        }
        SkeletonActions(tones.base, tones.highlight)
    }
}

/**
 * Halo: the ring's track and a cookie where the cover goes, both placed by [haloGeometry], and the copy
 * and actions below. A plain layout, so nothing subcomposes on a cold start.
 */
@Composable
private fun HaloHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.HALO, tones, HaloCookie)
        return
    }
    Layout(
        content = {
            Box(Modifier.m3Shimmer(tones.base, tones.highlight, HaloCookie).testTag("home_hero_skeleton_halo_cover"))
            SkeletonFoot(tones, Modifier, Alignment.CenterHorizontally)
        },
        modifier = Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface)
            .drawBehind { drawHaloRing(haloGeometry(size.width / density, size.height / density), tones.base) }
            .testTag(skeletonTag(HeroCardStyle.HALO)),
    ) { measurables, constraints ->
        val geometry = haloGeometry(constraints.maxWidth / density, constraints.maxHeight / density)
        val coverSize = geometry.cover.dp.roundToPx()
        val top = geometry.artBottom.dp.roundToPx()
        val cover = measurables[0].measure(Constraints.fixed(coverSize, coverSize))
        val foot = measurables[1].measure(Constraints.fixed(constraints.maxWidth, (constraints.maxHeight - top).coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            foot.placeRelative(0, top)
            cover.placeRelative(geometry.coverStart.dp.roundToPx(), geometry.coverTop.dp.roundToPx())
        }
    }
}

/** Tide: the cover's place, the waving panel and Play, laid out by the card's own [TideCardLayout] for a two-line title. */
@Composable
private fun TideHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.TIDE, tones, RoundedCornerShape(topStart = 20.dp, topEnd = 48.dp, bottomEnd = 20.dp, bottomStart = 48.dp))
        return
    }
    val still = remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(skeletonTag(HeroCardStyle.TIDE))) {
        TideCardLayout(
            progress = null,
            cover = { Box(Modifier.fillMaxSize().m3Shimmer(tones.base, tones.highlight)) },
            panel = { TidePanel(tones.surface, tones.surface, progress = null, drift = still) },
            copy = { FullArtworkSkeletonCopy(tones.base, tones.highlight) },
            disc = {
                Box(Modifier.fillMaxSize().background(tones.surface, CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(64.dp).m3Shimmer(tones.base, tones.highlight, CircleShape))
                }
            },
            time = { Box(Modifier.size(72.dp, 14.dp).m3Shimmer(tones.base, tones.highlight, SkeletonLineShape)) },
        )
    }
}

/**
 * Marquee: the cover's place shimmers across the whole hero, with the words, Play and details at the
 * card's insets and Your shows' rounded sheet beginning over its foot.
 */
@Composable
private fun MarqueeHeroSkeletonCard(tones: HeroSkeletonTones) {
    Box(Modifier.fillMaxSize().background(tones.surface).m3Shimmer(tones.base, tones.highlight).testTag(skeletonTag(HeroCardStyle.MARQUEE))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = MarqueeCopyBottom)) {
            FullArtworkSkeletonCopy(tones.onArtwork, tones.onArtworkHighlight)
            Spacer(Modifier.height(14.dp))
            SkeletonActions(tones.onArtwork, tones.onArtworkHighlight, Modifier.width(MarqueeActionsWidth), MarqueeActions)
        }
        MarqueeSheetEdge(Modifier.align(Alignment.BottomCenter))
    }
}

/** Headline: the title's large lines down the card with the cover's pill among them. */
@Composable
private fun HeadlineHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.HEADLINE, tones, CircleShape)
        return
    }
    SkeletonCard(HeroCardStyle.HEADLINE, tones) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SkeletonLine(0.45f, 14.dp, tones.base, tones.highlight, Modifier.padding(bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonLine(0.4f, 36.dp, tones.base, tones.highlight)
                Box(Modifier.size(82.dp, 36.dp).m3Shimmer(tones.base, tones.highlight, CircleShape))
            }
            SkeletonLine(0.9f, 36.dp, tones.base, tones.highlight)
            SkeletonLine(0.75f, 36.dp, tones.base, tones.highlight)
        }
        SkeletonActions(tones.base, tones.highlight, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), HeadlineActions)
    }
}

/** Lineup: the wide cover and the two waiting beside it, then the chip and words, placed as [LineupPage] places them. */
@Composable
private fun LineupHeroSkeleton(tones: HeroSkeletonTones) {
    val short = heroSkeletonIsShort()
    val wide = short || LocalBoxloreWindowLayout.current.let { it.usesTabletLayout || heroRowMode(it) == HeroRowMode.Row }
    val covers: @Composable (Modifier) -> Unit = { size ->
        Row(size, horizontalArrangement = Arrangement.spacedBy(LineupGap)) {
            Box(Modifier.weight(218f).fillMaxHeight().m3Shimmer(tones.base, tones.highlight, RoundedCornerShape(LineupLeadCorner)))
            Box(Modifier.weight(86f).fillMaxHeight().m3Shimmer(tones.base, tones.highlight, CircleShape))
            Box(Modifier.weight(60f).fillMaxHeight().m3Shimmer(tones.base, tones.highlight, CircleShape))
        }
    }
    val words: @Composable (Modifier) -> Unit = { size ->
        Column(size, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(84.dp, 32.dp).m3Shimmer(tones.base, tones.highlight, CircleShape))
            FullArtworkSkeletonCopy(tones.base, tones.highlight)
        }
    }
    val tag = Modifier.testTag(skeletonTag(HeroCardStyle.LINEUP))
    if (wide) {
        Row(tag.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            covers(Modifier.weight(1f).widthIn(max = LineupCoversMost).fillMaxHeight())
            words(Modifier.weight(1f))
        }
    } else {
        Column(tag.fillMaxSize()) {
            covers(Modifier.fillMaxWidth().height(LineupCoverHeight))
            words(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp))
        }
    }
}

/** Big Play: the small cover and time at the top, the title, and the giant scallop running off the corner. */
@Composable
private fun BigPlayHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.BIG_PLAY, tones, RoundedCornerShape(24.dp))
        return
    }
    Layout(
        content = {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(76.dp).m3Shimmer(tones.base, tones.highlight, RoundedCornerShape(24.dp)))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonLine(0.7f, 24.dp, tones.base, tones.highlight)
                        SkeletonLine(0.45f, 12.dp, tones.base, tones.highlight)
                    }
                }
                SkeletonLine(0.9f, 24.dp, tones.base, tones.highlight)
                SkeletonLine(0.6f, 24.dp, tones.base, tones.highlight)
            }
            Box(Modifier.m3Shimmer(tones.base, tones.highlight, HeroScallop))
        },
        modifier = Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(skeletonTag(HeroCardStyle.BIG_PLAY)),
    ) { measurables, constraints ->
        val geometry = bigPlayGeometry(constraints.maxWidth / density, constraints.maxHeight / density)
        val size = geometry.size.dp.roundToPx()
        val words = measurables[0].measure(constraints.copy(minHeight = 0))
        val play = measurables[1].measure(Constraints.fixed(size, size))
        layout(constraints.maxWidth, constraints.maxHeight) {
            words.placeRelative(0, 0)
            play.placeRelative(geometry.centerX.dp.roundToPx() - size / 2, geometry.centerY.dp.roundToPx() - size / 2)
        }
    }
}

/** Shapes: a flower where the show's shape goes, the title, and Play in the corner beside the show's name. */
@Composable
private fun ShapesHeroSkeletonCard(tones: HeroSkeletonTones) {
    if (heroSkeletonIsShort()) {
        ShortHeroSkeletonCard(HeroCardStyle.SHAPES, tones, HaloCookie)
        return
    }
    SkeletonCard(HeroCardStyle.SHAPES, tones) {
        Box(Modifier.padding(top = 14.dp).align(Alignment.CenterHorizontally).size(214.dp).m3Shimmer(tones.base, tones.highlight, HaloCookie))
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            SkeletonLine(0.9f, 24.dp, tones.base, tones.highlight)
            SkeletonLine(0.6f, 24.dp, tones.base, tones.highlight)
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SkeletonLine(0.6f, 14.dp, tones.base, tones.highlight) }
            Box(Modifier.size(72.dp).m3Shimmer(tones.base, tones.highlight, RoundedCornerShape(24.dp)))
        }
    }
}

/** The cards' larger title on two lines and the show name below it. */
@Composable
private fun FullArtworkSkeletonCopy(base: Color, highlight: Color, align: Alignment.Horizontal = Alignment.Start) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = align) {
        SkeletonLine(0.9f, 24.dp, base, highlight)
        SkeletonLine(0.62f, 24.dp, base, highlight)
        SkeletonLine(0.4f, 14.dp, base, highlight, Modifier.padding(top = 2.dp))
    }
}

/** The connected Play / details pair at the loaded [look]'s size. */
@Composable
private fun SkeletonActions(base: Color, highlight: Color, modifier: Modifier = Modifier, look: HeroActionLook = HeroActionLook()) {
    val play = RoundedCornerShape(topStart = look.outerTop, bottomStart = look.outer, topEnd = look.inner, bottomEnd = look.inner)
    val details = RoundedCornerShape(topStart = look.inner, bottomStart = look.inner, topEnd = look.outerTop, bottomEnd = look.outer)
    Row(modifier.fillMaxWidth().testTag("home_hero_skeleton_actions"), horizontalArrangement = Arrangement.spacedBy(look.gap)) {
        Box(Modifier.weight(1f).height(look.height).m3Shimmer(base, highlight, play))
        Box(Modifier.size(look.details, look.height).m3Shimmer(base, highlight, details))
    }
}

@Composable
internal fun SkeletonLine(fraction: Float, height: Dp, base: Color, highlight: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(fraction).height(height).m3Shimmer(base, highlight, SkeletonLineShape))
}

internal fun skeletonTag(style: String) = "home_hero_skeleton_$style"

private val SkeletonLineShape = RoundedCornerShape(6.dp)
