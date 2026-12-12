package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.feature.home.HeroPromoUi

/**
 * The campaign slide in hero [style]. Every style but Marquee draws the same card, whatever its own
 * podcast cards look like: the art (or its animation) across the card around its focus, with the
 * parts the payload shows ([HeroPromoUi.show]) at its foot: the label, title and body, the
 * call-to-action pill, and the scrim behind them. Marquee draws its slide across the whole hero
 * ([MarqueePromoCard]); Home shows Cover in Marquee's place on tablets ([homeHeroStyle]). Tapping the
 * card or its call to action calls [onOpen] once.
 */
@Composable
internal fun PromoHeroCard(style: String, promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val sanitized = HeroCardStyle.sanitize(style)
    if (sanitized == HeroCardStyle.MARQUEE) {
        MarqueePromoCard(promo, onOpen, upNext = emptyList(), onUpNext = {}, modifier = modifier)
        return
    }
    val shade = rememberPromoShade(promo)
    val peek = heroPeekContent()
    // A short card drops the body, so its height decides what screen readers need named for them.
    BoxWithConstraints(modifier) {
        val short = maxHeight < ShortHeroHeight
        Card(
            onClick = onOpen,
            shape = HomeHeroStyle.CardShape,
            colors = CardDefaults.cardColors(containerColor = shade.deep, contentColor = shade.content),
            modifier = Modifier.heroPeekCardLabel(peek, promo.title).promoHiddenWords(promo, peek.shown, short).promoAction(promo, onOpen)
                .boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag(PromoTags.card(sanitized)),
        ) {
            Box(Modifier.fillMaxSize()) {
                PromoArtwork(promo, Modifier.fillMaxSize())
                PromoFoot(promo, shade, short, bottom = 20.dp, Modifier.align(Alignment.BottomStart)) { button ->
                    PromoCta(promo.cta, container = shade.accent, content = shade.onAccent, button.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * Marquee: the art across the whole hero around its focus, under the floating top bar, with the parts
 * the payload shows at its foot fading under the bar as Home scrolls, and the call to action where Play
 * sits with [upNext] covers beside it going to the following cards (only with the button). While
 * [active], it tells the top bar which words read over the art (a colour only; the bar's mark never swaps).
 */
@Composable
@Suppress("LongParameterList")
internal fun MarqueePromoCard(
    promo: HeroPromoUi,
    onOpen: () -> Unit,
    upNext: List<MarqueeNext>,
    onUpNext: (Int) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val shade = rememberPromoShade(promo)
    val short = heroFitsShortWindow(LocalBoxloreWindowLayout.current)
    BoxWithConstraints(
        modifier.fillMaxSize().clipToBounds().background(shade.deep).promoHiddenWords(promo, shown = true, short).promoAction(promo, onOpen)
            .expressiveClickable(onClick = onOpen).testTag(PromoTags.card(HeroCardStyle.MARQUEE)),
    ) {
        // The art's tone was read with it, so the top bar's words take the right colour from the first frame.
        val wide = promoDrawsWideArt(promo, maxWidth.value, maxHeight.value)
        val tone = remember(promo, wide) { marqueeTopContent((if (wide) promo.art.widePalette else promo.art.palette)?.average) }
        PromoArtwork(promo, Modifier.fillMaxSize())
        if (active) MarqueeReportTone(tone)
        PromoFoot(promo, shade, short, bottom = MarqueeCopyBottom, Modifier.align(Alignment.BottomStart), marquee = true) { button ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                PromoCta(promo.cta, container = shade.accent, content = shade.onAccent, button.width(MarqueeActionsWidth))
                MarqueeUpNextCovers(upNext, ring = shade.deep, onUpNext, Modifier.weight(1f))
            }
        }
    }
}

/**
 * The parts the payload shows at a slide's foot ([HeroPromoUi.drawn], less the body on a [short] card): the words, then [button] with
 * the call to action when it shows one, over the scrim when it shows one; nothing when it shows none.
 * The button is measured first, so long words give way. [marquee] takes Marquee's scrim, its fade
 * under the top bar and its side insets.
 */
@Composable
@Suppress("LongParameterList")
private fun PromoFoot(
    promo: HeroPromoUi,
    shade: ArtworkShade,
    short: Boolean,
    bottom: Dp,
    modifier: Modifier,
    marquee: Boolean = false,
    button: @Composable (Modifier) -> Unit,
) {
    // A short card drops the body ([PromoWords]).
    val parts = if (short) promo.drawn - CampaignHeroPart.BODY else promo.drawn
    if (parts.isEmpty()) return
    val words = promoDrawsWords(parts)
    val hasButton = CampaignHeroPart.BUTTON in parts
    val scrim = when {
        CampaignHeroPart.SCRIM !in parts -> Modifier
        marquee -> Modifier.marqueeWordsScrim(shade.deep)
        else -> Modifier.coverScrim(shade.deep)
    }
    Column(
        modifier.fillMaxWidth().then(scrim)
            .then(if (marquee) Modifier.marqueeFadesUnderBar().boxloreHorizontalSafePadding() else Modifier)
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottom),
    ) {
        if (words) Box(Modifier.weight(1f, fill = false)) { PromoWords(promo, shade.content, shade.softContent, short = short) }
        if (words && hasButton) Spacer(Modifier.height(16.dp))
        if (hasButton) button(Modifier)
    }
}

/**
 * Words the payload doesn't draw, or a [short] card drops, are still read: while the card is [shown]
 * and hides any of them ([HeroPromoUi.hidesWords]), its description is the label, title and body in
 * order (a peeking card keeps its title, [heroPeekCardLabel]). A card that draws them all is read from its own text.
 */
internal fun Modifier.promoHiddenWords(promo: HeroPromoUi, shown: Boolean, short: Boolean): Modifier =
    if (!promo.hidesWords(short) || !shown) this else semantics { this[SemanticsProperties.ContentDescription] = promo.spokenWords }

/** Whether [parts] include any of the slide's words. */
internal fun promoDrawsWords(parts: Set<CampaignHeroPart>): Boolean =
    CampaignHeroPart.LABEL in parts || CampaignHeroPart.TITLE in parts || CampaignHeroPart.BODY in parts
