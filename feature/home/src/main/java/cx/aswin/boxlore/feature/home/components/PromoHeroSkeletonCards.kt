package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer
import cx.aswin.boxlore.core.prefs.HeroCardStyle

/**
 * The campaign slide's loading card in hero [style], tagged `home_hero_promo_skeleton_<style>`: the
 * artwork's place across the card, with the lines and the call-to-action pill of the [parts] the
 * loaded slide ([PromoHeroCard]) draws at its foot, so the reveal settles in place; a short card has
 * no body line, as the loaded one drops its body. Every style but Marquee shares the card, as the
 * loaded slide does; Marquee's runs across its whole hero.
 */
@Composable
internal fun PromoHeroSkeletonCard(style: String, parts: Set<CampaignHeroPart> = CampaignHeroPart.ALL) {
    val tones = heroSkeletonTones()
    val sanitized = HeroCardStyle.sanitize(style)
    if (sanitized == HeroCardStyle.MARQUEE) {
        val short = heroFitsShortWindow(LocalBoxloreWindowLayout.current)
        Box(Modifier.fillMaxSize().background(tones.surface).m3Shimmer(tones.base, tones.highlight).testTag(PromoTags.skeleton(sanitized))) {
            PromoSkeletonFoot(tones, parts.withoutBodyWhen(short), MarqueeCopyBottom, Modifier.align(Alignment.BottomStart), ctaWidth = MarqueeActionsWidth)
            MarqueeSheetEdge(Modifier.align(Alignment.BottomCenter))
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().clip(HomeHeroStyle.CardShape).background(tones.surface).m3Shimmer(tones.base, tones.highlight).testTag(PromoTags.skeleton(sanitized))) {
        PromoSkeletonFoot(tones, parts.withoutBodyWhen(maxHeight < ShortHeroHeight), bottom = 20.dp, Modifier.align(Alignment.BottomStart))
    }
}

/** [this] less the body on a [short] card, which drops it ([PromoWords]). */
private fun Set<CampaignHeroPart>.withoutBodyWhen(short: Boolean): Set<CampaignHeroPart> = if (short) this - CampaignHeroPart.BODY else this

/** The label line, the title's two lines and the body's, each when [parts] has it, then the pill when it has the button. */
@Composable
private fun PromoSkeletonFoot(tones: HeroSkeletonTones, parts: Set<CampaignHeroPart>, bottom: Dp, modifier: Modifier, ctaWidth: Dp? = null) {
    val base = tones.onArtwork
    val highlight = tones.onArtworkHighlight
    val words = promoDrawsWords(parts)
    val button = CampaignHeroPart.BUTTON in parts
    if (!words && !button) return
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = bottom)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (CampaignHeroPart.LABEL in parts) SkeletonLine(0.4f, 12.dp, base, highlight, Modifier.padding(bottom = 2.dp))
            if (CampaignHeroPart.TITLE in parts) {
                SkeletonLine(0.9f, 26.dp, base, highlight)
                SkeletonLine(0.62f, 26.dp, base, highlight)
            }
            if (CampaignHeroPart.BODY in parts) SkeletonLine(0.75f, 14.dp, base, highlight, Modifier.padding(top = 2.dp).testTag(PromoSkeletonBody))
        }
        if (words && button) Spacer(Modifier.height(16.dp))
        if (button) SkeletonCta(base, highlight, if (ctaWidth != null) Modifier.width(ctaWidth) else Modifier.fillMaxWidth())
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
internal const val PromoSkeletonBody = "home_hero_promo_skeleton_body"
