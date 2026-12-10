package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer
import cx.aswin.boxlore.core.prefs.HeroCardStyle

/**
 * The campaign slide's loading card for hero [style], tagged `home_hero_promo_skeleton_<style>`: the
 * artwork's place, the label, title and body lines and one call-to-action pill where the loaded slide
 * ([PromoHeroCard]) draws them, so the reveal settles in place. Every [HeroCardStyle] needs its own
 * branch; `HeroSkeletonCardsTest` fails for a style that falls back to Block.
 */
@Composable
internal fun PromoHeroSkeletonCard(style: String) {
    val tones = heroSkeletonTones()
    when (HeroCardStyle.sanitize(style)) {
        HeroCardStyle.COVER -> CoverPromoSkeleton(tones)
        HeroCardStyle.DUOTONE -> CoverPromoSkeleton(tones, PromoTags.skeleton(HeroCardStyle.DUOTONE))
        HeroCardStyle.TIDE -> TidePromoSkeleton(tones)
        HeroCardStyle.HALO -> HaloPromoSkeleton(tones)
        HeroCardStyle.MARQUEE -> MarqueePromoSkeleton(tones)
        else -> BlockPromoSkeleton(tones)
    }
}

/** Block: the label beside the square artwork, then title and body lines; the short body puts an 80dp artwork beside the lines. */
@Composable
private fun BlockPromoSkeleton(tones: HeroSkeletonTones) {
    val window = LocalBoxloreWindowLayout.current
    val short = (window.usesTabletLayout || heroFitsShortWindow(window)) && homeHeroHeight() - BlockActionsReserve < BlockShortBodyHeight
    Column(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(PromoTags.skeleton(HeroCardStyle.BLOCK))) {
        if (short) {
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(80.dp).m3Shimmer(tones.base, tones.highlight, HomeHeroStyle.AttachedArtworkShape).testTag(PromoSkeletonArtwork))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(0.45f, 12.dp, tones.base, tones.highlight)
                    SkeletonLine(0.9f, 16.dp, tones.base, tones.highlight)
                    SkeletonLine(0.6f, 16.dp, tones.base, tones.highlight)
                }
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp)) {
                val header = minOf(maxWidth * 0.65f, maxHeight * 0.55f)
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(header)) {
                        SkeletonLine(0.7f, 12.dp, tones.base, tones.highlight, Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 22.dp))
                        Box(Modifier.fillMaxHeight().aspectRatio(1f).m3Shimmer(tones.base, tones.highlight, HomeHeroStyle.AttachedArtworkShape))
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically),
                    ) {
                        SkeletonLine(0.92f, 22.dp, tones.base, tones.highlight)
                        SkeletonLine(0.66f, 22.dp, tones.base, tones.highlight)
                        SkeletonLine(0.8f, 14.dp, tones.base, tones.highlight, Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
        SkeletonCta(tones.base, tones.highlight, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    }
}

/**
 * Cover and Duotone: the artwork's place shimmers across the card, with the label, title and body
 * lines and the call to action at the loaded slide's 20dp insets.
 */
@Composable
private fun CoverPromoSkeleton(tones: HeroSkeletonTones, tag: String = PromoTags.skeleton(HeroCardStyle.COVER)) {
    Box(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).m3Shimmer(tones.base, tones.highlight).testTag(tag)) {
        PromoSkeletonFoot(tones.onArtwork, tones.onArtworkHighlight, Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 20.dp))
    }
}

/** Tide: the artwork's square shimmers above the wavy panel, which holds the lines and the call-to-action pill. */
@Composable
private fun TidePromoSkeleton(tones: HeroSkeletonTones) {
    Box(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(PromoTags.skeleton(HeroCardStyle.TIDE))) {
        TideCardLayout(
            cover = { Box(Modifier.m3Shimmer(tones.base, tones.highlight)) },
            panel = { TidePanel(tones.surface) },
            copy = {
                Column {
                    PromoSkeletonLines(tones.base, tones.highlight)
                    Spacer(Modifier.height(12.dp))
                    SkeletonCta(tones.base, tones.highlight, Modifier.width(PromoSkeletonPillWidth))
                }
            },
            disc = { Box(Modifier) },
        )
    }
}

/** Halo: the cookie and its ring track, the label beside them and the lines and call to action at the foot; Cover's below [ShortHeroHeight]. */
@Composable
private fun HaloPromoSkeleton(tones: HeroSkeletonTones) {
    if (homeHeroHeight() < ShortHeroHeight) {
        CoverPromoSkeleton(tones, PromoTags.skeleton(HeroCardStyle.HALO))
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).testTag(PromoTags.skeleton(HeroCardStyle.HALO))) {
        val geometry = haloGeometry(maxWidth.value, maxHeight.value)
        Box(Modifier.fillMaxSize().drawBehind { drawHaloRing(geometry, tones.base) })
        Box(Modifier.offset(geometry.coverStart.dp, geometry.coverTop.dp).size(geometry.cover.dp).m3Shimmer(tones.base, tones.highlight, HaloCookie).testTag(PromoSkeletonArtwork))
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            SkeletonLine(1f, 12.dp, tones.base, tones.highlight, Modifier.width(geometry.contextWidth.dp * 0.7f))
            Spacer(Modifier.weight(1f))
            PromoSkeletonTitle(tones.base, tones.highlight)
            Spacer(Modifier.height(16.dp))
            SkeletonCta(tones.base, tones.highlight, Modifier.fillMaxWidth())
        }
    }
}

/** Marquee: the artwork's place across the whole hero, the lines and call to action at the card's insets, and Your shows' sheet edge. */
@Composable
private fun MarqueePromoSkeleton(tones: HeroSkeletonTones) {
    Box(Modifier.fillMaxSize().background(tones.surface).m3Shimmer(tones.base, tones.highlight).testTag(PromoTags.skeleton(HeroCardStyle.MARQUEE))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = MarqueeCopyBottom)) {
            PromoSkeletonLines(tones.onArtwork, tones.onArtworkHighlight)
            Spacer(Modifier.height(16.dp))
            SkeletonCta(tones.onArtwork, tones.onArtworkHighlight, Modifier.width(MarqueeActionsWidth))
        }
        MarqueeSheetEdge(Modifier.align(Alignment.BottomCenter))
    }
}

/** The lines and full-width call to action at a full-artwork slide's foot. */
@Composable
private fun PromoSkeletonFoot(base: Color, highlight: Color, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        PromoSkeletonLines(base, highlight)
        Spacer(Modifier.height(16.dp))
        SkeletonCta(base, highlight, Modifier.fillMaxWidth())
    }
}

/** The label line, then the title's two lines and the body's. */
@Composable
private fun PromoSkeletonLines(base: Color, highlight: Color) {
    Column {
        SkeletonLine(0.4f, 12.dp, base, highlight)
        Spacer(Modifier.height(12.dp))
        PromoSkeletonTitle(base, highlight)
    }
}

@Composable
private fun PromoSkeletonTitle(base: Color, highlight: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonLine(0.9f, 26.dp, base, highlight)
        SkeletonLine(0.62f, 26.dp, base, highlight)
        SkeletonLine(0.75f, 14.dp, base, highlight, Modifier.padding(top = 2.dp))
    }
}

/** The call to action's pill at its loaded height ([promoCtaHeight]). */
@Composable
private fun SkeletonCta(base: Color, highlight: Color, modifier: Modifier) {
    Box(modifier.testTag(PromoSkeletonCta)) {
        Box(Modifier.fillMaxWidth().height(promoCtaHeight()).m3Shimmer(base, highlight, PromoCtaShape))
    }
}

internal const val PromoSkeletonCta = "home_hero_promo_skeleton_cta"
internal const val PromoSkeletonArtwork = "home_hero_promo_skeleton_artwork"
private val PromoSkeletonPillWidth = 148.dp
