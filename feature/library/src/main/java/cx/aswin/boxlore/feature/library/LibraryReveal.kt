package cx.aswin.boxlore.feature.library

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * When each cover arrives as the page opens: the first show's settles into its shape while the
 * others slide out from behind it, then each section's covers fan out, one section after another.
 * Every value runs from 0 (hidden behind) to 1 (in place) and passes 1 a little on the way.
 */
internal object LibraryRevealTiming {
    const val END_MILLIS = 980f

    // Material 3 Expressive's slow and default spatial curves.
    private val Slow = CubicBezierEasing(0.39f, 1.29f, 0.35f, 0.98f)
    private val Default = CubicBezierEasing(0.38f, 1.21f, 0.22f, 1f)

    fun lead(millis: Float): Float = part(millis, start = 0f, length = 650f, Slow)

    fun show(millis: Float, index: Int): Float = part(millis, start = 80f + 35f * index, length = 500f, Default)

    fun front(millis: Float, section: Int): Float = part(millis, start = 220f + 60f * section, length = 500f, Default)

    fun behind(millis: Float, section: Int): Float = part(millis, start = 300f + 60f * section, length = 500f, Default)

    private fun part(millis: Float, start: Float, length: Float, easing: Easing): Float = when {
        millis <= start -> 0f
        millis >= start + length -> 1f
        else -> easing.transform((millis - start) / length)
    }
}

/** The page's entrance. Read its values while drawing, so a frame of it never recomposes the page. */
@Stable
internal class LibraryReveal(private val clock: Animatable<Float, AnimationVector1D>) {
    fun lead(): Float = LibraryRevealTiming.lead(clock.value)

    fun show(index: Int): Float = LibraryRevealTiming.show(clock.value, index)

    /** The [index]th section under Subscriptions. */
    fun section(index: Int) = LibrarySectionReveal(clock, index)
}

/** One section's part of the entrance: the cover in front, then those behind it. */
@Stable
internal class LibrarySectionReveal(private val clock: Animatable<Float, AnimationVector1D>, private val index: Int) {
    fun front(): Float = LibraryRevealTiming.front(clock.value, index)

    fun behind(): Float = LibraryRevealTiming.behind(clock.value, index)
}

/** The entrance, and what to call when something on the page opens another one. */
internal class LibraryEntrance(val reveal: LibraryReveal, val onLeave: () -> Unit)

/**
 * Plays the entrance once each time the listener comes to Library, as soon as the page is [ready].
 * Coming back from something opened here shows everything in place, as does a phone with animations off.
 */
@Composable
internal fun rememberLibraryEntrance(ready: Boolean): LibraryEntrance {
    var openedFromHere by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val clock = remember {
        val still = openedFromHere || Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        Animatable(if (still) LibraryRevealTiming.END_MILLIS else 0f)
    }
    LaunchedEffect(Unit) { openedFromHere = false }
    LaunchedEffect(ready) {
        val left = LibraryRevealTiming.END_MILLIS - clock.value
        if (ready && left > 0f) clock.animateTo(LibraryRevealTiming.END_MILLIS, tween(left.toInt(), easing = LinearEasing))
    }
    return remember { LibraryEntrance(LibraryReveal(clock)) { openedFromHere = true } }
}
