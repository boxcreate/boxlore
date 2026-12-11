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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.feature.home.HeroPromoUi

/**
 * The campaign slide in hero [style]: the artwork, label, title, optional body and one call to action
 * where the style's own cards draw their cover, context, title and Play, with no progress or
 * playback. Tapping the card or its call to action calls [onOpen] once. Like the podcast cards,
 * Halo shows as Cover below [ShortHeroHeight] and Block switches to its short body on tablets and
 * short windows; Home shows Cover in Marquee's place on tablets ([homeHeroStyle]).
 */
@Composable
internal fun PromoHeroCard(style: String, promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    when (HeroCardStyle.sanitize(style)) {
        HeroCardStyle.COVER -> CoverPromoCard(promo, onOpen, modifier)
        HeroCardStyle.DUOTONE -> DuotonePromoCard(promo, onOpen, modifier)
        HeroCardStyle.TIDE -> TidePromoCard(promo, onOpen, modifier)
        HeroCardStyle.HALO -> HaloPromoCard(promo, onOpen, modifier)
        HeroCardStyle.MARQUEE -> MarqueePromoCard(promo, onOpen, upNext = emptyList(), onUpNext = {}, modifier = modifier)
        else -> BlockPromoCard(promo, onOpen, modifier)
    }
}

/** The solid card every style but Marquee draws the slide on, with the slide's one action. */
@Composable
private fun PromoCard(
    promo: HeroPromoUi,
    onOpen: () -> Unit,
    container: Color,
    content: Color,
    tag: String,
    modifier: Modifier,
    body: @Composable () -> Unit,
) {
    val peek = heroPeekContent()
    Card(
        onClick = onOpen,
        shape = HomeHeroStyle.CardShape,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        modifier = modifier.heroPeekCardLabel(peek, promo.title).promoAction(promo, onOpen)
            .boxloreCardWidth(BoxloreCardFamily.Hero).fillMaxSize().testTag(tag),
    ) { body() }
}

/**
 * Block: a solid card in the slide's colours ([PromoBlockColors]) with the square artwork flush in
 * the top end corner beside the label, the title and body below, and the call to action in place of
 * the Play / details pair. Tablets and short windows that shorten the body put an 80dp artwork beside
 * the words instead, as Block's podcast cards do.
 */
@Composable
private fun BlockPromoCard(promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier) {
    PromoBlockColors(promo) {
        val foreground = heroContentColor()
        val container = heroContainerColor()
        PromoCard(promo, onOpen, container, foreground, PromoTags.card(HeroCardStyle.BLOCK), modifier) {
            Column(Modifier.fillMaxSize()) {
                val window = LocalBoxloreWindowLayout.current
                if (window.usesTabletLayout || heroFitsShortWindow(window)) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp)) {
                        if (maxHeight < BlockShortBodyHeight) BlockPromoShortBody(promo, foreground) else BlockPromoBody(promo, foreground, Modifier.fillMaxSize())
                    }
                } else {
                    BlockPromoBody(promo, foreground, Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp))
                }
                PromoCta(promo.cta, container = foreground, content = container, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
            }
        }
    }
}

@Composable
private fun BlockPromoBody(promo: HeroPromoUi, foreground: Color, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        // The square art takes up to 65% of the width, leaving the words at least 45% of the body.
        val header = minOf(maxWidth * BlockArtShare, maxHeight * BlockHeaderShare)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(header)) {
                PromoLabel(promo.label, foreground, Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 22.dp))
                PromoArtwork(promo, Modifier.fillMaxHeight().aspectRatio(1f).clip(HomeHeroStyle.AttachedArtworkShape))
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                PromoTitleAndBody(promo, foreground)
            }
        }
    }
}

@Composable
private fun PromoTitleAndBody(promo: HeroPromoUi, foreground: Color) {
    Column(Modifier.heroPeekFade(heroPeekContent())) {
        Text(
            promo.title,
            style = heroTitleStyle(),
            color = foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag(PromoTags.TITLE).semantics { heading() },
        )
        promo.body?.takeIf { it.isNotBlank() }?.let { body ->
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = foreground.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(PromoTags.BODY))
        }
    }
}

/** Block's short body: the 80dp artwork at the start with the label and a two-line title beside it. */
@Composable
private fun BlockPromoShortBody(promo: HeroPromoUi, foreground: Color) {
    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        PromoArtwork(promo, Modifier.size(80.dp).clip(HomeHeroStyle.AttachedArtworkShape))
        Column(Modifier.weight(1f).heroPeekFade(heroPeekContent()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PromoLabel(promo.label, foreground)
            Text(
                promo.title,
                color = foreground,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(PromoTags.TITLE).semantics { heading() },
            )
        }
    }
}

/**
 * Cover: the artwork fills the card around its focus and fades into the slide's shade behind the
 * label, title and body; the call to action takes Play's place and size.
 */
@Composable
internal fun CoverPromoCard(promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier = Modifier, tag: String = PromoTags.card(HeroCardStyle.COVER)) {
    val shade = rememberPromoShade(promo)
    PromoCard(promo, onOpen, shade.deep, shade.content, tag, modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < ShortHeroHeight
            PromoArtwork(promo, Modifier.fillMaxSize())
            PromoFoot(promo, shade, shade.deep, short, play = shade.accent, onPlay = shade.onAccent, Modifier.align(Alignment.BottomStart))
        }
    }
}

/**
 * Duotone: the card takes the slide's two tones ([duotoneTones]) behind the artwork and its words,
 * but the artwork keeps its own colours: campaign art is never redrawn.
 */
@Composable
private fun DuotonePromoCard(promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier) {
    val mode = HeroCoverShade.sanitize(LocalHeroCoverShade.current)
    val primary = MaterialTheme.colorScheme.primary
    val shade = remember(promo, mode, primary) { coverShade(mode, promoPalette(promo, mode), primary) }
    val tones = remember(promo, mode, primary) { duotoneTones(mode, promoPalette(promo, mode), primary) }
    PromoCard(promo, onOpen, tones.shadow, shade.content, PromoTags.card(HeroCardStyle.DUOTONE), modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < ShortHeroHeight
            PromoArtwork(promo, Modifier.fillMaxSize())
            PromoFoot(promo, shade, tones.shadow, short, play = shade.content, onPlay = shade.deep, Modifier.align(Alignment.BottomStart))
        }
    }
}

/** The words and call to action at a full-artwork card's foot, on a scrim of [ground]. Play is measured first, so long words give way. */
@Composable
private fun PromoFoot(promo: HeroPromoUi, shade: ArtworkShade, ground: Color, short: Boolean, play: Color, onPlay: Color, modifier: Modifier) {
    Column(modifier.fillMaxWidth().coverScrim(ground).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp)) {
        Box(Modifier.weight(1f, fill = false)) { PromoWords(promo, shade.content, shade.softContent, short = short) }
        Spacer(Modifier.height(16.dp))
        PromoCta(promo.cta, container = play, content = onPlay, Modifier.fillMaxWidth())
    }
}

/**
 * Tide: the whole artwork above the wavy panel, with the label, title and a call-to-action pill in
 * the panel. There is no Play disc, so the action is always a readable button.
 */
@Composable
private fun TidePromoCard(promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier) {
    val shade = rememberPromoShade(promo)
    PromoCard(promo, onOpen, shade.deep, shade.content, PromoTags.card(HeroCardStyle.TIDE), modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < ShortHeroHeight
            TideCardLayout(
                cover = { PromoArtwork(promo, Modifier.fillMaxSize()) },
                panel = { TidePanel(shade.deep) },
                copy = {
                    Column {
                        PromoWords(promo, shade.content, shade.softContent, short = short)
                        Spacer(Modifier.height(12.dp))
                        PromoCta(promo.cta, container = shade.accent, content = shade.onAccent)
                    }
                },
                disc = { Box(Modifier) },
            )
        }
    }
}

/**
 * Halo: the artwork cut into the cookie around its focus, inside a complete ring in the slide's
 * accent (no progress), with the label beside it and the words and call to action where Halo's copy
 * and Play sit. Below [ShortHeroHeight] it is the Cover slide, as Halo's podcast cards are.
 */
@Composable
private fun HaloPromoCard(promo: HeroPromoUi, onOpen: () -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        if (maxHeight < ShortHeroHeight) {
            CoverPromoCard(promo, onOpen)
            return@BoxWithConstraints
        }
        val shade = rememberPromoShade(promo)
        PromoCard(promo, onOpen, shade.deep, shade.content, PromoTags.card(HeroCardStyle.HALO), Modifier) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val geometry = haloGeometry(maxWidth.value, maxHeight.value)
                val still = remember { mutableFloatStateOf(0f) }
                Box(Modifier.fillMaxSize().drawBehind { drawHaloRing(geometry, shade.accent) })
                PromoArtwork(promo, Modifier.offset(geometry.coverStart.dp, geometry.coverTop.dp).size(geometry.cover.dp).haloCookieClip(still))
                Column(Modifier.fillMaxSize().padding(HaloPromoInset)) {
                    PromoLabel(promo.label, shade.softContent, Modifier.width(geometry.contextWidth.dp).heroPeekFade(heroPeekContent()))
                    Spacer(Modifier.weight(1f))
                    PromoTitleAndBody(promo, shade.content)
                    Spacer(Modifier.height(16.dp))
                    PromoCta(promo.cta, container = shade.accent, content = shade.onAccent, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * Marquee: the artwork across the whole hero around its focus, under the floating top bar, with the
 * words fading under the bar as Home scrolls and the call to action where Play sits; [upNext] covers
 * beside it go to the following cards. While [active], it tells the top bar which words read over
 * the art (a colour only; the bar's mark never swaps).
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
    // The art's tone was read with it, so the top bar's words take the right colour from the first frame.
    val tone = remember(promo) { marqueeTopContent(promo.art.palette?.average) }
    Box(
        modifier.fillMaxSize().clipToBounds().background(shade.deep).promoAction(promo, onOpen)
            .expressiveClickable(onClick = onOpen).testTag(PromoTags.card(HeroCardStyle.MARQUEE)),
    ) {
        PromoArtwork(promo, Modifier.fillMaxSize())
        if (active) MarqueeReportTone(tone)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().marqueeWordsScrim(shade.deep)
                .marqueeFadesUnderBar()
                .boxloreHorizontalSafePadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = MarqueeCopyBottom),
        ) {
            PromoWords(promo, shade.content, shade.softContent, short = heroFitsShortWindow(LocalBoxloreWindowLayout.current))
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PromoCta(promo.cta, container = shade.accent, content = shade.onAccent, Modifier.width(MarqueeActionsWidth))
                MarqueeUpNextCovers(upNext, ring = shade.deep, onUpNext, Modifier.weight(1f))
            }
        }
    }
}

/** Block's square art takes this share of the card's width, and at most this share of its body's height. */
private const val BlockArtShare = 0.65f
private const val BlockHeaderShare = 0.55f
private val HaloPromoInset = 20.dp
