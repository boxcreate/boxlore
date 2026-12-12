package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import cx.aswin.boxlore.feature.home.HeroPromoUi
import kotlin.math.abs
import kotlin.math.ln

/**
 * Whether a card of [width] × [height] draws the wide art: [promo] has one and its shape is nearer
 * the card's than the main art's, so the crop loses less of it.
 */
internal fun promoDrawsWideArt(promo: HeroPromoUi, width: Float, height: Float): Boolean {
    val wide = promo.art.wide ?: return false
    return prefersWideArt(width, height, promo.art.image.width, promo.art.image.height, wide.width, wide.height)
}

/** Whether art of [wideWidth] × [wideHeight] is nearer a [width] × [height] card's shape than [mainWidth] × [mainHeight], by ratio. */
internal fun prefersWideArt(width: Float, height: Float, mainWidth: Int, mainHeight: Int, wideWidth: Int, wideHeight: Int): Boolean {
    if (width <= 0f || height <= 0f || minOf(mainWidth, mainHeight, wideWidth, wideHeight) <= 0) return false
    val card = ln(width / height)
    return abs(ln(wideWidth.toFloat() / wideHeight) - card) < abs(ln(mainWidth.toFloat() / mainHeight) - card)
}

/** Crops that keep [HeroPromoUi.focusX] and [HeroPromoUi.focusY] in view: 0 shows the start or top edge, 1 the end or bottom. */
internal fun promoAlignment(focusX: Float, focusY: Float): Alignment =
    BiasAlignment(horizontalBias = focusX.coerceIn(0f, 1f) * 2f - 1f, verticalBias = focusY.coerceIn(0f, 1f) * 2f - 1f)

/**
 * The slide's artwork, filling [modifier]'s bounds cropped around its focus. It is already decoded
 * ([HeroPromoUi.art]), so it draws on the card's first frame, and it keeps its own colours in every
 * style. A card whose shape is nearer the payload's wide art draws that still instead, around its
 * own focus ([promoDrawsWideArt]). When the art has an animation and the hero around it says when it
 * may play ([LocalPromoMotionCue]), the animation plays over it once, cropped the same way
 * ([PromoAnimatedArtwork]), and the words stay above it.
 */
@Composable
internal fun PromoArtwork(promo: HeroPromoUi, modifier: Modifier = Modifier) {
    val wide = promo.art.wide
    if (wide == null) {
        PromoMainArtwork(promo, modifier)
        return
    }
    BoxWithConstraints(modifier) {
        if (promoDrawsWideArt(promo, maxWidth.value, maxHeight.value)) {
            val alignment = remember(promo.wideFocusX, promo.wideFocusY) { promoAlignment(promo.wideFocusX, promo.wideFocusY) }
            Image(wide, contentDescription = null, contentScale = ContentScale.Crop, alignment = alignment, modifier = Modifier.fillMaxSize().testTag(PromoTags.WIDE_ARTWORK))
        } else {
            PromoMainArtwork(promo, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PromoMainArtwork(promo: HeroPromoUi, modifier: Modifier) {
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
