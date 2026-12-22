package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.CarouselItemDrawInfo
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.CarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoUi
import cx.aswin.boxlore.feature.home.campaign.CampaignMotion
import cx.aswin.boxlore.feature.home.campaign.CampaignWebpAnimation
import cx.aswin.boxlore.feature.home.campaign.CampaignWebpMotion
import cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered
import kotlinx.coroutines.flow.first

/**
 * Whether the campaign slide's animation has had its one play. It outlives the cards that draw the
 * slide (a swipe away, a fold, a resize, another screen over Home), so the slide never plays twice;
 * a new campaign version brings a fresh one. An [endless] animation has no last play: [finish] leaves
 * it playing whenever it is in front of the listener.
 */
@Stable
class HeroPromoPlays(val endless: Boolean = false) {
    var played by mutableStateOf(false)
        private set

    fun finish() {
        if (!endless) played = true
    }
}

/** When the slide's animation moves and when the still is drawn instead. */
internal object PromoMotionRules {
    /** It moves while the slide is on screen, settled (not mid-swipe) and Home is resumed: the app in front, nothing over Home. */
    fun plays(onScreen: Boolean, settled: Boolean, resumed: Boolean): Boolean = onScreen && settled && resumed

    /**
     * The animation draws for a slide that has one (an animated WebP's until its frames are let go), with
     * motion allowed, while its play is still to come or under way: waiting, it holds its first frame, so
     * the play starts from the frame on screen rather than jumping from the still to the first frame. Once
     * played, and with motion off, the still is drawn.
     */
    fun drawsAnimation(hasAnimation: Boolean, motionAllowed: Boolean, played: Boolean): Boolean = hasAnimation && motionAllowed && !played

    /** In a carousel, the slide is the main card while it is at least nearly the row's full card size, not while it peeks. */
    fun isMainCard(size: Float, maxSize: Float): Boolean = maxSize > 0f && size >= maxSize * MAIN_CARD_SHARE

    /**
     * In a carousel, the slide stays on screen while it is laid out and either the row is still moving
     * (a swipe may snap back to it, shrinking it on the way) or it is the main card. It has left once the
     * row settles with another card in front, or once it slides out of the row.
     */
    fun onScreenInCarousel(size: Float, maxSize: Float, rowMoving: Boolean): Boolean =
        size > 0f && (rowMoving || isMainCard(size, maxSize))

    /** A play that leaves the screen is over: the slide rests on its still. Pausing mid-swipe or in the background is not leaving. */
    fun ends(started: Boolean, onScreen: Boolean): Boolean = started && !onScreen

    private const val MAIN_CARD_SHARE = 0.9f
}

/** Whether [settled] is the slide and its animation still has its play to finish. */
internal fun promoPlayPending(pages: HeroPages, settled: Int, promo: HeroPromo?): Boolean =
    promo != null && pages.isPromo(settled) && promo.ui.art.motion?.available == true && !promo.plays.played

/**
 * How long Marquee stays on [promo] for its animation: the play it still has to finish, or one loop of
 * an endless one, and never past [MAX_PROMO_STAY_MS] unless one loop is longer; 0 once played or without one.
 */
internal fun promoPlayMillis(promo: HeroPromo?): Long {
    if (promo == null || promo.plays.played) return 0L
    val motion = promo.ui.art.motion?.takeIf { it.available } ?: return 0L
    if (promo.plays.endless) return motion.loopMs
    return (motion.loopMs * promo.ui.loops).coerceAtMost(maxOf(MAX_PROMO_STAY_MS, motion.loopMs))
}

private const val MAX_PROMO_STAY_MS = 15_000L

/**
 * What the hero around the slide knows: whether it has played ([plays]), whether it is still on screen,
 * and whether its hero has settled with the slide as the main card, the only time it may move. Both are
 * read from snapshot state.
 */
internal class PromoMotionCue(val plays: HeroPromoPlays, val onScreen: () -> Boolean, val settled: () -> Boolean)

/**
 * The slide's cue in a carousel row: it animates as the main card, not while it peeks, and pauses while
 * the row moves. A swipe that shrinks it and snaps back only pauses it; settling on another card, or
 * the slide leaving the row ([attached] false), ends its play.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun carouselPromoCue(plays: HeroPromoPlays, attached: () -> Boolean, drawInfo: CarouselItemDrawInfo, state: CarouselState) =
    PromoMotionCue(
        plays,
        onScreen = { attached() && PromoMotionRules.onScreenInCarousel(drawInfo.size, drawInfo.maxSize, state.isScrollInProgress) },
        settled = { !state.isScrollInProgress && PromoMotionRules.isMainCard(drawInfo.size, drawInfo.maxSize) },
    )

/** Provided by the hero around a slide that may animate; without it (previews, skeletons) the still is drawn. */
internal val LocalPromoMotionCue = staticCompositionLocalOf<PromoMotionCue?> { null }

/**
 * The slide's artwork with its [motion] over it ([AnimatedStill]), cropped around its focus
 * ([alignment]); [PromoTags] mark the still and the animation.
 */
@Composable
internal fun PromoAnimatedArtwork(promo: HeroPromoUi, motion: CampaignMotion, cue: PromoMotionCue, alignment: Alignment, modifier: Modifier) {
    AnimatedStill(promo.art.image, motion, promo.loops, cue, alignment, ContentScale.Crop, PromoTags.ARTWORK to PromoTags.ANIMATION, modifier)
}

/**
 * A still [image] with its [motion] over it, for the hero slide and the Home pill: a Lottie, or an
 * animated WebP ([CampaignWebpAnimation], whose loops were set as it was decoded). While its play is to
 * come, the animation holds its first frame from the first appearance, and it moves only while it may
 * play. The still is drawn under it until that first frame is, so there is never a blank frame, and
 * alone once it has played; both are drawn at the same size and place ([contentScale], [alignment]).
 * [tags] mark the still and the animation.
 */
@Composable
@Suppress("LongParameterList")
internal fun AnimatedStill(
    image: ImageBitmap,
    motion: CampaignMotion,
    loops: Int,
    cue: PromoMotionCue,
    alignment: Alignment,
    contentScale: ContentScale,
    tags: Pair<String, String>,
    modifier: Modifier,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val onScreen = cue.onScreen()
    // Covered (the expanded player, a detail pane) pauses it like a screen over Home, never ending its play.
    val inFront = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !LocalHomeCovered.current
    val playing = PromoMotionRules.plays(onScreen, cue.settled(), inFront)
    var started by remember(cue.plays) { mutableStateOf(false) }
    var animationDrawn by remember(cue.plays) { mutableStateOf(false) }
    val draws = PromoMotionRules.drawsAnimation(motion.available, rememberMotionAllowed(), cue.plays.played)
    LaunchedEffect(cue.plays, started, onScreen) {
        if (!PromoMotionRules.ends(started, onScreen)) return@LaunchedEffect
        // A swipe hands over to its snap between frames; only a slide still gone a frame later has left.
        withFrameNanos { }
        if (PromoMotionRules.ends(started, cue.onScreen())) cue.plays.finish()
    }
    val hideStill = draws && animationDrawn
    Box(modifier.testTag(tags.first), propagateMinConstraints = true) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = contentScale,
            alignment = alignment,
            modifier = Modifier.drawWithContent { if (!hideStill) drawContent() },
        )
        if (draws) {
            val onStarted = { started = true }
            val onDrawn = { animationDrawn = true }
            when (motion) {
                is CampaignMotion.Lottie -> PromoAnimation(motion.composition, loops, alignment, contentScale, tags.second, playing, cue.plays, onStarted, onDrawn)
                is CampaignWebpMotion -> PromoWebpAnimation(motion, alignment, contentScale, tags.second, playing, cue.plays, onStarted, onDrawn)
            }
        }
    }
}

/**
 * Plays [webp] while [playing] ([CampaignWebpAnimation]), marking [plays] finished when its loops end
 * or it leaves composition after starting, as [PromoAnimation] does.
 */
@Composable
@Suppress("LongParameterList")
private fun PromoWebpAnimation(
    webp: CampaignWebpMotion,
    alignment: Alignment,
    contentScale: ContentScale,
    tag: String,
    playing: Boolean,
    plays: HeroPromoPlays,
    onStarted: () -> Unit,
    onDrawn: () -> Unit,
) {
    LaunchedEffect(webp) {
        // The frame after this one is composed, its first frame has been drawn over the still.
        withFrameNanos { }
        onDrawn()
    }
    CampaignWebpAnimation(webp, playing, contentScale, alignment, Modifier.testTag(tag), onStarted = onStarted, onEnd = plays::finish)
}

/**
 * Plays [composition] [loops] times while [playing], pausing in place otherwise. It marks [plays]
 * finished when it ends, or when it leaves composition after starting (a fold or resize swapping the
 * hero's layout), and its renderer goes with it.
 */
@Composable
@Suppress("LongParameterList")
private fun PromoAnimation(
    composition: LottieComposition,
    loops: Int,
    alignment: Alignment,
    contentScale: ContentScale,
    tag: String,
    playing: Boolean,
    plays: HeroPromoPlays,
    onStarted: () -> Unit,
    onDrawn: () -> Unit,
) {
    val state = animateLottieCompositionAsState(composition = composition, isPlaying = playing, restartOnPlay = false, iterations = loops)
    var began by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        // The frame after this one is composed, its first frame has been drawn over the still.
        withFrameNanos { }
        onDrawn()
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isPlaying || state.progress > 0f }.first { it }
        began = true
        onStarted()
        snapshotFlow { state.isAtEnd && !state.isPlaying }.first { it }
        plays.finish()
    }
    DisposableEffect(plays) {
        onDispose { if (began) plays.finish() }
    }
    LottieAnimation(
        composition = composition,
        progress = { state.progress },
        contentScale = contentScale,
        alignment = alignment,
        modifier = Modifier.testTag(tag),
    )
}

/** The campaign slide's card in the carousel, reporting its showing and playing only while it is on screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CarouselItemScope.CarouselPromoSlide(style: String, promo: HeroPromo, carouselState: CarouselState) {
    // The carousel keeps some cards composed but unplaced (no size) or slid out of the row.
    var onScreen by remember { mutableStateOf(false) }
    val drawInfo = carouselItemDrawInfo
    ReportPromoShown(promo) { onScreen && drawInfo.size > 0f }
    val cue = remember(promo, drawInfo, carouselState) { carouselPromoCue(promo.plays, { onScreen }, drawInfo, carouselState) }
    ReportPromoSeen(promo) { cue.onScreen() && cue.settled() }
    CompositionLocalProvider(LocalPromoMotionCue provides cue) {
        Box(Modifier.maskClip(HomeHeroStyle.CardShape).onScreenChanged { onScreen = it }) {
            PromoHeroCard(style, promo.ui, promo.onOpen, Modifier.fillMaxSize())
            PromoClose(promo, Modifier.align(Alignment.TopEnd).padding(PromoCloseInset))
        }
    }
}
