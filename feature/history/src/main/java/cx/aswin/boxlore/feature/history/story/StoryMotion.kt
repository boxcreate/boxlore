package cx.aswin.boxlore.feature.history.story

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest

/**
 * One story card's clock: milliseconds since the card showed, held while [paused] or off screen, and
 * stopped at [stopAtMillis] once nothing moves any more, so a finished card draws no frames. With
 * animations turned off it still counts (cards still move on), but every entrance shows its end state.
 */
@Stable
internal class StoryClock(private val elapsedState: State<Long>, private val motionOffState: State<Boolean>) {
    val elapsed: Long get() = elapsedState.value
    val motionOff: Boolean get() = motionOffState.value

    /** An entrance's eased progress, 0 before [delay] to 1 after [delay] + [duration]; 1 with motion off. Read it in a draw phase. */
    fun at(delay: Int, duration: Int, easing: Easing): Float {
        if (motionOff) return 1f
        val t = ((elapsed - delay) / duration.toFloat()).coerceIn(0f, 1f)
        return easing.transform(t)
    }

    /** Linear progress of [duration] after [delay]. */
    fun linear(delay: Int, duration: Int): Float = ((elapsed - delay) / duration.toFloat()).coerceIn(0f, 1f)
}

@Composable
internal fun rememberStoryClock(key: Any, paused: Boolean, stopAtMillis: Long): StoryClock {
    val elapsed = remember(key) { mutableLongStateOf(0L) }
    val motionOff = remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(key, paused, lifecycle) {
        val scale = currentCoroutineContext()[MotionDurationScale]
        snapshotFlow { scale?.scaleFactor ?: 1f }.collectLatest { factor -> motionOff.value = factor <= 0f }
    }
    LaunchedEffect(key, paused, lifecycle, stopAtMillis) {
        if (paused) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var nanos = elapsed.longValue * NANOS_PER_MILLI
            var last = 0L
            while (elapsed.longValue < stopAtMillis) {
                withFrameNanos { now ->
                    // A long gap (the screen was away) never fast-forwards the card.
                    if (last != 0L) nanos += (now - last).coerceAtMost(MAX_FRAME_NANOS)
                    elapsed.longValue = (nanos / NANOS_PER_MILLI).toLong()
                    last = now
                }
            }
        }
    }
    return remember(key) { StoryClock(elapsed, motionOff) }
}

private const val MAX_FRAME_NANOS = 100_000_000L
private const val NANOS_PER_MILLI = 1_000_000.0

/** The motion board's (A14) curves and timings. */
internal object StoryMotion {
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Pop = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
    val Hop = CubicBezierEasing(0.34f, 1.25f, 0.64f, 1f)

    /** The headline follows the eyebrow. */
    const val HEADLINE_MS = 150
    const val RISE_MS = 550
    const val POP_MS = 500
    const val GROW_MS = 550
    const val SLIDE_MS = 800
    const val WIPE_MS = 1_500

    /** How long each card shows before the next. */
    const val CARD_MS = 10_000L

    /**
     * Echo's hop clip runs 40 frames at 24 fps (1667ms): he crouches, is in the air from about frame 9
     * to 30, and settles. He moves to his new spot only while airborne, and his card's act starts once
     * the clip has played out, so nothing cuts the hop short.
     */
    const val HOP_PHASE_MS = 1_700L
    const val HOP_TAKEOFF_MS = 375
    const val HOP_LAND_MS = 1_250

    /** How long the card's act takes to fade in over the landed hop, once the hop has played out. */
    const val HANDOFF_MS = 180L

    /** How long the act's Echo takes to grow from the landed hop's size to its own. */
    const val HANDOFF_GROW_MS = 320L

    /** Echo's line pops in after a card's reveal, and never before he has landed. */
    const val ECHO_LINE_MS = 2_000
}

/** Rises 28dp into place as it fades in. */
internal fun Modifier.storyRise(clock: StoryClock, delay: Int = 0): Modifier = graphicsLayer {
    val p = clock.at(delay, StoryMotion.RISE_MS, StoryMotion.Standard)
    alpha = p.coerceIn(0f, 1f)
    translationY = (1f - p) * 28.dp.toPx()
}

/** Pops in from half size with a little overshoot. */
internal fun Modifier.storyPop(clock: StoryClock, delay: Int = 0, origin: TransformOrigin = TransformOrigin.Center): Modifier = graphicsLayer {
    val p = clock.at(delay, StoryMotion.POP_MS, StoryMotion.Pop)
    alpha = p.coerceIn(0f, 1f)
    val scale = 0.5f + 0.5f * p
    scaleX = scale
    scaleY = scale
    transformOrigin = origin
}

/** Grows up from its bottom edge. */
internal fun Modifier.storyGrow(clock: StoryClock, delay: Int): Modifier = graphicsLayer {
    scaleY = clock.at(delay, StoryMotion.GROW_MS, StoryMotion.Standard).coerceAtLeast(0f)
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/** Grows out from its start edge (a bar filling to its share). */
internal fun Modifier.storyGrowX(clock: StoryClock, delay: Int): Modifier = graphicsLayer {
    scaleX = clock.at(delay, StoryMotion.GROW_MS + 250, StoryMotion.Standard).coerceAtLeast(0f)
    transformOrigin = TransformOrigin(0f, 0.5f)
}

/** Slides in from [from] dp to the side (negative: from the left) as it fades in. */
internal fun Modifier.storySlide(clock: StoryClock, delay: Int, from: Float): Modifier = graphicsLayer {
    val p = clock.at(delay, StoryMotion.SLIDE_MS, StoryMotion.Standard)
    alpha = p.coerceIn(0f, 1f)
    translationX = (1f - p) * from.dp.toPx()
}

/** Uncovers from the left edge to the right one. */
internal fun Modifier.storyWipe(clock: StoryClock, delay: Int): Modifier = drawWithContent {
    val p = clock.at(delay, StoryMotion.WIPE_MS, StoryMotion.Standard)
    clipRect(right = size.width * p) { this@drawWithContent.drawContent() }
}

/** Grows down from its top edge over [duration], at an even pace. */
internal fun Modifier.storyGrowDown(clock: StoryClock, delay: Int, duration: Int): Modifier = graphicsLayer {
    scaleY = if (clock.motionOff) 1f else clock.linear(delay, duration)
    transformOrigin = TransformOrigin(0.5f, 0f)
}
