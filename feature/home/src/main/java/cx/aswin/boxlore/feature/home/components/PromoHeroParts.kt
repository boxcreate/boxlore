package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoUi
import cx.aswin.boxlore.feature.home.campaign.CampaignCloseButton
import cx.aswin.boxlore.feature.home.campaign.CampaignCloseTags
import cx.aswin.boxlore.feature.home.campaign.closeLabelRes
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * The campaign slide's parts, shared by every hero style: the artwork cropped around its focus, the
 * label, title and body the payload gives, one call-to-action pill and the slide's colours. The app
 * adds no words of its own.
 */
internal object PromoTags {
    const val ARTWORK = "home_hero_promo_artwork"
    const val ANIMATION = "home_hero_promo_animation"
    const val LABEL = "home_hero_promo_label"
    const val TITLE = "home_hero_promo_title"
    const val BODY = "home_hero_promo_body"
    const val CTA = "home_hero_promo_cta"

    fun card(style: String) = "home_hero_promo_$style"

    fun skeleton(style: String) = "home_hero_promo_skeleton_$style"
}

/**
 * The slide's one action for screen readers: a button whose click is labelled with the payload's call
 * to action. Placed before the card's own click, so its label wins over the unlabelled one.
 */
internal fun Modifier.promoAction(promo: HeroPromoUi, onOpen: () -> Unit): Modifier = semantics {
    role = Role.Button
    onClick(label = promo.cta) {
        onOpen()
        true
    }
}

/** Crops that keep [HeroPromoUi.focusX] and [HeroPromoUi.focusY] in view: 0 shows the start or top edge, 1 the end or bottom. */
internal fun promoAlignment(focusX: Float, focusY: Float): Alignment =
    BiasAlignment(horizontalBias = focusX.coerceIn(0f, 1f) * 2f - 1f, verticalBias = focusY.coerceIn(0f, 1f) * 2f - 1f)

/**
 * The slide's artwork, cropped around its focus. It is already decoded ([HeroPromoUi.art]), so it
 * draws on the card's first frame, and it keeps its own colours in every style. When the art has an
 * animation and the hero around it says when it may play ([LocalPromoMotionCue]), the animation
 * plays over it once, cropped the same way ([PromoAnimatedArtwork]), and the words stay above it.
 */
@Composable
internal fun PromoArtwork(promo: HeroPromoUi, modifier: Modifier = Modifier) {
    val alignment = remember(promo.focusX, promo.focusY) { promoAlignment(promo.focusX, promo.focusY) }
    val animation = promo.art.animation
    val cue = LocalPromoMotionCue.current
    if (animation != null && cue != null) {
        PromoAnimatedArtwork(promo, animation, cue, alignment, modifier)
        return
    }
    Image(
        bitmap = promo.art.image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        modifier = modifier.testTag(PromoTags.ARTWORK),
    )
}

/**
 * The palette the slide's colours come from: its [seed] when the payload gives one, otherwise the
 * artwork's own colours ([artwork]).
 */
internal fun promoPalette(seed: Int?, artwork: ArtworkPalette?): ArtworkPalette? =
    seed?.let { (it or OpaqueAlpha).let { colour -> ArtworkPalette(seed = colour, average = colour) } } ?: artwork

/**
 * [promoPalette] for [promo] in the listener's hero colour [mode]: the artwork's colours count only for
 * Artwork colours, as a cover's do. They were read with the art, so the card is in them from its first frame.
 */
internal fun promoPalette(promo: HeroPromoUi, mode: String): ArtworkPalette? =
    promoPalette(promo.seed, promo.art.palette.takeIf { mode == HeroCoverShade.ARTWORK })

/** The slide's shade, as podcast cards take theirs ([coverShade]) from the listener's colour choice. */
@Composable
internal fun rememberPromoShade(promo: HeroPromoUi): ArtworkShade {
    val mode = HeroCoverShade.sanitize(LocalHeroCoverShade.current)
    val primary = MaterialTheme.colorScheme.primary
    return remember(promo, mode, primary) { coverShade(mode, promoPalette(promo, mode), primary) }
}

/**
 * The slide's words: its label, the title in the hero's title type and the optional body. A [short]
 * card keeps the title to two lines and drops the body.
 */
@Composable
internal fun PromoWords(promo: HeroPromoUi, content: Color, softContent: Color, modifier: Modifier = Modifier, short: Boolean = false, titleStyle: TextStyle = heroTitleStyle()) {
    Column(modifier.heroPeekFade(heroPeekContent())) {
        PromoLabel(promo.label, softContent)
        Spacer(Modifier.height(8.dp))
        Text(
            promo.title,
            style = titleStyle,
            color = content,
            maxLines = if (short) 2 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag(PromoTags.TITLE).semantics { heading() },
        )
        val body = promo.body?.takeIf { it.isNotBlank() && !short }
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = softContent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(PromoTags.BODY),
            )
        }
    }
}

/** The payload's label, in the context line's type. */
@Composable
internal fun PromoLabel(label: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        label,
        style = HeroContextTypography.label().copy(fontWeight = GoogleSansWeight.semiBold),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag(PromoTags.LABEL),
    )
}

/**
 * The call to action in Play's place: [container] with [content] on it, as tall as Play for the
 * same text size (at least 48dp). It is drawn only: the card around it takes the tap, and screen
 * readers hear the text as the card's click label ([promoAction]), not a second time here.
 */
@Composable
internal fun PromoCta(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    val style = HeroContextTypography.action().copy(fontWeight = GoogleSansWeight.semiBold)
    Surface(
        color = container,
        contentColor = content,
        shape = PromoCtaShape,
        modifier = modifier.heightIn(min = promoCtaHeight()).heroPeekFade(heroPeekContent()).testTag(PromoTags.CTA).clearAndSetSemantics {},
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                style = style,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize),
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Play's height for the current text size ([HeroActions]): its label's line and 20dp, never below 48dp. */
@Composable
internal fun promoCtaHeight(): Dp {
    val line = rememberTextMeasurer().measure("Ag", HeroContextTypography.action(), maxLines = 1).size.height
    return (with(LocalDensity.current) { line.toDp() } + 20.dp).coerceAtLeast(48.dp)
}

/**
 * Sends [HeroPromo.onShown] once the slide is on screen ([onScreen], read from snapshot state) with
 * Home resumed; never for a slide its hero keeps composed but unplaced or scrolled away. The app counts
 * it once per campaign.
 */
@Composable
internal fun ReportPromoShown(promo: HeroPromo, onScreen: () -> Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible by rememberUpdatedState(onScreen)
    LaunchedEffect(promo.ui.key, lifecycle) {
        combine(lifecycle.currentStateFlow, snapshotFlow { visible() }) { state, shown -> shown && state.isAtLeast(Lifecycle.State.RESUMED) }
            .first { it }
        promo.onShown()
    }
}

/**
 * Sends [HeroPromo.onSeen] each time the slide becomes the main card ([mainCard], read from snapshot
 * state: settled and in front) with Home resumed. The app counts one per session toward its cap.
 */
@Composable
internal fun ReportPromoSeen(promo: HeroPromo, mainCard: () -> Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val main by rememberUpdatedState(mainCard)
    LaunchedEffect(promo, lifecycle) {
        combine(lifecycle.currentStateFlow, snapshotFlow { main() }) { state, front -> front && state.isAtLeast(Lifecycle.State.RESUMED) }
            .distinctUntilChanged()
            .filter { it }
            .collect { promo.onSeen() }
    }
}

/**
 * The slide's × in its top end corner, labelled with where it sends the slide; nothing when the ×
 * would change nothing ([HeroPromoUi.closesTo] null). It fades with the card's words while the card peeks.
 */
@Composable
internal fun PromoClose(promo: HeroPromo, modifier: Modifier = Modifier) {
    val to = promo.ui.closesTo ?: return
    CampaignCloseButton(
        label = stringResource(closeLabelRes(to), promo.ui.title),
        onClick = promo.onClose,
        modifier = modifier.heroPeekFade(heroPeekContent()).testTag(CampaignCloseTags.HERO),
    )
}

/** Tells [onChange] whether any of this element is inside the window: placed, and not scrolled or slid out of its hero. */
internal fun Modifier.onScreenChanged(onChange: (Boolean) -> Unit): Modifier = onGloballyPositioned { coordinates ->
    onChange(coordinates.isAttached && !coordinates.boundsInWindow().isEmpty)
}

private const val OpaqueAlpha = 0xFF shl 24

/** The slide's × sits this far in from the card's top and end corner. */
internal val PromoCloseInset = 8.dp
internal val PromoCtaShape = RoundedCornerShape(26.dp)
