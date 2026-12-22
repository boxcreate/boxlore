package cx.aswin.boxlore.core.designsystem.component

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** How one page gives way to another. Every page change in the app is one of these. */
enum class PageMove {
    /** Opening something: it comes in from the right, over the page it opens from. */
    OPEN,

    /** Going back: the page leaves to the right, the way it came, off the page beneath. */
    BACK,

    /** To a tab further right on the bar, or the next step: both pages move left, side by side. */
    NEXT,

    /** To a tab further left on the bar, or the step before: both pages move right, side by side. */
    PREVIOUS,

    /** The new page is there at once. */
    IN_PLACE,
}

/** Whether a back swipe is moving the pages. */
enum class PageSwipe {
    NONE,

    /** The pages follow the finger. */
    HELD,

    /** The finger let go, and the pages finish on their own from where it left them. */
    LET_GO,
}

/** The one slide every page uses. Places are in page widths: 0 is on screen, 1 is off to the right. */
object PageSlide {
    const val DURATION_MILLIS = 420

    /** How far a covered page moves aside, and how dark it gets. */
    private const val BEHIND = 0.25f
    private const val SHADE = 0.24f

    /** Starts at once and lands softly. */
    private val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Carries on at the finger's pace, then slows down. */
    private val settling = CubicBezierEasing(0f, 0f, 0.2f, 1f)

    fun <T> spec(): FiniteAnimationSpec<T> = tween(DURATION_MILLIS, easing = easing)

    /** Finishes a move the finger started. */
    fun <T> settleSpec(): FiniteAnimationSpec<T> = tween(DURATION_MILLIS * 2 / 3, easing = settling)

    fun enterFrom(move: PageMove): Float = when (move) {
        PageMove.OPEN, PageMove.NEXT -> 1f
        PageMove.BACK -> -BEHIND
        PageMove.PREVIOUS -> -1f
        PageMove.IN_PLACE -> 0f
    }

    fun exitTo(move: PageMove): Float = when (move) {
        PageMove.OPEN -> -BEHIND
        PageMove.BACK, PageMove.PREVIOUS -> 1f
        PageMove.NEXT -> -1f
        PageMove.IN_PLACE -> 0f
    }

    /** Where a covered page sits when the page over it is at [topPlace]. */
    fun beneath(topPlace: Float): Float = -BEHIND * (1f - topPlace)

    /** How far a swipe let go at [releasedAt] has got, when its remaining way is [progress] through at an even pace. */
    fun settle(progress: Float, releasedAt: Float?): Float = when {
        releasedAt == null || releasedAt >= 1f -> progress
        else -> releasedAt + (1f - releasedAt) * settling.transform(((progress - releasedAt) / (1f - releasedAt)).coerceIn(0f, 1f))
    }

    internal fun shade(place: Float): Float = SHADE * (-place / BEHIND).coerceIn(0f, 1f)
}

/**
 * Draws a page at [place]. When [shaded], a page off to the right casts a soft edge on the one it covers, and a
 * covered page is darker the further aside it is. Read only while drawing, so a slide never recomposes the page.
 */
fun Modifier.pageSlide(shaded: Boolean = true, place: () -> Float): Modifier =
    graphicsLayer {
        val at = place()
        translationX = at * size.width
        shadowElevation = if (shaded && at > 0f) 12.dp.toPx() else 0f
    }.drawWithContent {
        drawContent()
        val shade = if (shaded) PageSlide.shade(place()) else 0f
        if (shade > 0f) drawRect(Color.Black, alpha = shade)
    }

/**
 * One page of an AnimatedContent or NavHost whose own transitions are none, moved by [move]. The surrounding
 * transition must run at an even pace while [swipe] holds it, as a seeked transition does.
 */
@Composable
fun AnimatedVisibilityScope.SlidingPage(move: PageMove, swipe: PageSwipe, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val swiped = swipe != PageSwipe.NONE
    val place = transition.animateFloat(transitionSpec = { slideSpec(move, swiped) }, label = "pagePlace") { state ->
        when (state) {
            EnterExitState.PreEnter -> PageSlide.enterFrom(move)
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> PageSlide.exitTo(move)
        }
    }
    val leaving = transition.targetState == EnterExitState.PostExit
    val moving = leaving || transition.currentState != transition.targetState
    val away = if (leaving) PageSlide.exitTo(move) else PageSlide.enterFrom(move)
    val letGo = swipe == PageSwipe.LET_GO
    val releasedAt = remember(letGo) { if (letGo) Snapshot.withoutReadObservation { swipeProgress(place.value, away, leaving) } else null }
    val underFinger = swiped && moving && away != 0f
    Box(
        modifier
            .fillMaxSize()
            .pageSlide(shaded = move == PageMove.OPEN || move == PageMove.BACK) {
                if (underFinger) swipedPlace(place.value, away, leaving, releasedAt) else place.value
            }
            // The page beneath must not show through one that draws no background of its own.
            .then(if (moving && away > 0f) Modifier.background(MaterialTheme.colorScheme.background) else Modifier),
    ) { content() }
}

private fun slideSpec(move: PageMove, swiped: Boolean): FiniteAnimationSpec<Float> = when {
    move == PageMove.IN_PLACE -> snap()
    swiped -> tween(PageSlide.DURATION_MILLIS, easing = LinearEasing)
    else -> PageSlide.spec()
}

private fun swipedPlace(place: Float, away: Float, leaving: Boolean, releasedAt: Float?): Float {
    val progress = PageSlide.settle(swipeProgress(place, away, leaving), releasedAt)
    return away * (if (leaving) progress else 1f - progress)
}

/** How far a swipe has moved a page between the screen and [away], from 0 to 1. */
private fun swipeProgress(place: Float, away: Float, leaving: Boolean): Float {
    val distance = if (away == 0f) 0f else place / away
    return if (leaving) distance else 1f - distance
}
