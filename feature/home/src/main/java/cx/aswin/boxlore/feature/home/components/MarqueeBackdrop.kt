package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage

/**
 * Marquee's background, behind its words: the cover, whole, sharp and in its own colours across the full
 * width from the top. The card's deep shade fills what is below the square, and the words' own scrim
 * ([coverWordsScrim]) hides where the two meet. Under Home's floating top bar the bar blurs the live page
 * itself ([MarqueeBarFrost]); previews and tests draw their own frost.
 */
@Composable
internal fun BoxScope.MarqueeBackdrop(url: String?, fallbackUrls: List<String?>, look: MarqueeLook, coverTag: String? = "home_hero_artwork") {
    OptimizedImage(
        url = url,
        fallbackUrls = fallbackUrls,
        proxyWidth = MarqueeCoverWidth,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().aspectRatio(1f).then(if (coverTag != null) Modifier.testTag(coverTag) else Modifier),
    )
    if (LocalMarqueeCardFrost.current) MarqueeTopFrost(url, fallbackUrls, look)
}

/**
 * A fade as gradient stops, from [fromAlpha] at [from] to [toAlpha] at [to] along an S-curve (smoothstep):
 * it eases out of its start and into its end, so neither end shows as a line the way a straight ramp's do.
 */
internal fun marqueeEasedFade(from: Float, to: Float, fromAlpha: Float, toAlpha: Float, steps: Int = MarqueeFadeSteps): List<Pair<Float, Float>> =
    (0..steps).map { step ->
        val t = step / steps.toFloat()
        (from + (to - from) * t) to (fromAlpha + (toAlpha - fromAlpha) * t * t * (3f - 2f * t))
    }

/**
 * A card's own frost under a top bar, for the Settings preview and tests (on Home the bar blurs the
 * live page itself, [MarqueeBarFrost]): a blurred copy of the cover's top (framed exactly like the
 * sharp cover beneath), tinted toward black under light words or white under dark ones, solid behind
 * the bar and easing out over [MarqueeFrostReach] like the bar's. Blur needs Android 12.
 */
@Composable
internal fun MarqueeTopFrost(url: String?, fallbackUrls: List<String?>, look: MarqueeLook) {
    val topInset = LocalHeroTopInset.current
    if (topInset <= 0.dp) return
    val veil = if (look.topContent.luminance() > 0.5f) Color.Black else Color.White
    Box(
        Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(topInset + MarqueeFrostReach).clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(veil.copy(alpha = look.veilAlpha))
                // Solid behind the bar, then the same short eased tail as Home's bar frost, so no edge shows.
                val stops = marqueeBarFrostStops((topInset - 20.dp).coerceAtLeast(0.dp).toPx() / size.height).map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }
                drawRect(Brush.verticalGradient(*stops.toTypedArray()), blendMode = BlendMode.DstIn)
            }
            .testTag("home_hero_marquee_frost"),
    ) {
        OptimizedImage(
            url = url,
            fallbackUrls = fallbackUrls,
            proxyWidth = 1080,
            showLoadingPlaceholder = false,
            errorContent = {},
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).aspectRatio(1f).blur(MarqueeFrostBlur),
        )
    }
}

/** Each eased fade is drawn as this many gradient steps. */
private const val MarqueeFadeSteps = 10

/** The cover's request width; the warm-up fetches the same. */
internal const val MarqueeCoverWidth = 1080
private val MarqueeFrostReach = 40.dp
private val MarqueeFrostBlur = 20.dp
