package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoUi
import kotlinx.coroutines.flow.first

/**
 * Whether the campaign slide's animation has had its one play. It outlives the cards that draw the
 * slide (a swipe away, a fold, a resize, another screen over Home), so the slide never plays twice;
 * a new campaign version brings a fresh one.
 */
@Stable
class HeroPromoPlays {
    var played by mutableStateOf(false)
        private set

    fun finish() {
        played = true
    }
}

/** When the slide's animation moves and when the still is drawn instead. */
internal object PromoMotionRules {
    /** It moves while the slide is on screen, settled (not mid-swipe) and Home is resumed: the app in front, nothing over Home. */
    fun plays(onScreen: Boolean, settled: Boolean, resumed: Boolean): Boolean = onScreen && settled && resumed

    /**
     * The animation draws only for a slide that has one, with motion allowed, that has not had its play,
     * from the moment it may play until it ends; before and after, and with motion off, the still is drawn.
     */
    fun drawsAnimation(hasAnimation: Boolean, motionAllowed: Boolean, played: Boolean, started: Boolean, playing: Boolean): Boolean =
        hasAnimation && motionAllowed && !played && (started || playing)

    /** In a carousel, the slide counts as on screen while it is at least nearly the row's full card size, not while it peeks. */
    fun isMainCard(size: Float, maxSize: Float): Boolean = maxSize > 0f && size >= maxSize * MAIN_CARD_SHARE

    /** A play that leaves the screen is over: the slide rests on its still. Pausing mid-swipe or in the background is not leaving. */
    fun ends(started: Boolean, onScreen: Boolean): Boolean = started && !onScreen

    private const val MAIN_CARD_SHARE = 0.9f
}

/** How long [promo]'s animation still has to play, so Marquee stays on it until then; 0 once played or without one. */
internal fun promoPlayMillis(promo: HeroPromo?): Long {
    if (promo == null || promo.plays.played) return 0L
    val animation = promo.ui.art.animation ?: return 0L
    return (animation.duration * promo.ui.loops).toLong()
}

/**
 * What the hero around the slide knows: whether it has played ([plays]), whether it is on screen as
 * the main card, and whether its hero has settled. Both are read from snapshot state.
 */
internal class PromoMotionCue(val plays: HeroPromoPlays, val onScreen: () -> Boolean, val settled: () -> Boolean)

/** Provided by the hero around a slide that may animate; without it (previews, skeletons) the still is drawn. */
internal val LocalPromoMotionCue = staticCompositionLocalOf<PromoMotionCue?> { null }

/**
 * The slide's artwork with its [animation] over it. The still is drawn until the animation's first
 * frame is, and again once it has played, so there is never a blank frame; both crop around the same
 * focus ([alignment]) at the same size. Nothing moves, and no animation is drawn, while it may not play.
 */
@Composable
internal fun PromoAnimatedArtwork(promo: HeroPromoUi, animation: LottieComposition, cue: PromoMotionCue, alignment: Alignment, modifier: Modifier) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val onScreen = cue.onScreen()
    val playing = PromoMotionRules.plays(onScreen, cue.settled(), lifecycleState.isAtLeast(Lifecycle.State.RESUMED))
    var started by remember(cue.plays) { mutableStateOf(false) }
    var animationDrawn by remember(cue.plays) { mutableStateOf(false) }
    val draws = PromoMotionRules.drawsAnimation(true, rememberMotionAllowed(), cue.plays.played, started, playing)
    LaunchedEffect(cue.plays, started, onScreen) {
        if (PromoMotionRules.ends(started, onScreen)) cue.plays.finish()
    }
    val hideStill = draws && animationDrawn
    Box(modifier.testTag(PromoTags.ARTWORK), propagateMinConstraints = true) {
        Image(
            bitmap = promo.art.image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            modifier = Modifier.drawWithContent { if (!hideStill) drawContent() },
        )
        if (draws) {
            PromoAnimation(animation, promo.loops, alignment, playing, cue.plays, onStarted = { started = true }, onDrawn = { animationDrawn = true })
        }
    }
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
        contentScale = ContentScale.Crop,
        alignment = alignment,
        modifier = Modifier.testTag(PromoTags.ANIMATION),
    )
}
