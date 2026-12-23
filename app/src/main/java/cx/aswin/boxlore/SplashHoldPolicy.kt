package cx.aswin.boxlore

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen

/**
 * The release build drew its first frame so quickly that the splash flashed for a split second
 * and the launch felt abrupt. A cold launch now keeps the splash briefly, then Android takes it away;
 * the total stays well under a second so the app never feels slow to open.
 */
internal object SplashHoldPolicy {
    /** Minimum time the splash stays up after the Activity is created. */
    const val MIN_VISIBLE_MILLIS = 350L

    /** How long Android's own exit animation covers the app's first frame, with some to spare. */
    const val SYSTEM_EXIT_MILLIS = 500L

    /**
     * The longest Home counts as covered after the hold ([LaunchCover]) when the first frame is never
     * reported, so campaign motion can't wait for ever.
     */
    const val COVER_FALLBACK_MILLIS = 2_000L

    fun keepOnScreen(createdAtMillis: Long, nowMillis: Long, coldStart: Boolean): Boolean =
        coldStart && nowMillis - createdAtMillis < MIN_VISIBLE_MILLIS
}

/**
 * Whether the launch screen still covers Home: from a cold start until the splash's exit ends
 * ([gone]). Home's campaign logo and hero read it through `LocalHomeCovered`, so their one play starts
 * where the listener can see it instead of under the leaving splash.
 */
internal class LaunchCover(coldStart: Boolean) {
    var covered by mutableStateOf(coldStart)
        private set

    fun gone() {
        covered = false
    }
}

/**
 * Keeps the splash up for [SplashHoldPolicy.MIN_VISIBLE_MILLIS] on a cold launch, then leaves its exit
 * to Android. Returns the [LaunchCover] that ends once that exit has.
 *
 * Never set an exit animation listener here. With one, Android swaps its splash window for a copy
 * inside the app, and on some phones the app shows for a frame during the swap: splash, app, splash.
 */
internal fun SplashScreen.holdBriefly(activity: Activity, coldStart: Boolean): LaunchCover {
    val cover = LaunchCover(coldStart)
    val main = Handler(Looper.getMainLooper())
    val createdAt = SystemClock.uptimeMillis()
    setKeepOnScreenCondition {
        val held = SplashHoldPolicy.keepOnScreen(createdAt, SystemClock.uptimeMillis(), coldStart)
        // Asked until it first says no, right before the app's first frame.
        if (!held && coldStart) {
            // Android's exit starts once that frame is rendered, which can take a while on a slow phone.
            activity.window.decorView.viewTreeObserver.registerFrameCommitCallback {
                main.postDelayed(cover::gone, SplashHoldPolicy.SYSTEM_EXIT_MILLIS)
            }
            main.postDelayed(cover::gone, SplashHoldPolicy.COVER_FALLBACK_MILLIS)
        }
        held
    }
    return cover
}
