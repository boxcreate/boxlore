package cx.aswin.boxlore

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The release build drew its first frame so quickly that the splash flashed for a split second
 * and the launch felt abrupt. A cold launch now keeps the splash briefly, then fades it out; the
 * total stays well under a second so the app never feels slow to open.
 */
internal object SplashHoldPolicy {
    /** Minimum time the splash stays up after the Activity is created. */
    const val MIN_VISIBLE_MILLIS = 350L

    /** Fade-out once the hold ends. */
    const val EXIT_FADE_MILLIS = 300L

    /** Icon shrink during the fade, so the logo settles into the app instead of blinking out. */
    const val EXIT_ICON_SCALE = 0.92f

    /**
     * The longest Home counts as covered after a cold launch ([LaunchCover]) when the splash's exit
     * animation never reports its end, so campaign motion can't wait for ever.
     */
    const val COVER_FALLBACK_MILLIS = 2_000L

    fun keepOnScreen(createdAtMillis: Long, nowMillis: Long, coldStart: Boolean): Boolean =
        coldStart && nowMillis - createdAtMillis < MIN_VISIBLE_MILLIS
}

/**
 * Whether the launch screen still covers Home: from a cold start until the splash's exit fade ends
 * ([gone]). Home's campaign logo and hero read it through `LocalHomeCovered`, so their one play starts
 * where the listener can see it instead of under the fading splash.
 */
internal class LaunchCover(coldStart: Boolean) {
    var covered by mutableStateOf(coldStart)
        private set

    fun gone() {
        covered = false
    }
}
