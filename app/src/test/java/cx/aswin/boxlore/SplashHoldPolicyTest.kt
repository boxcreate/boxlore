package cx.aswin.boxlore

import android.app.Application
import android.view.View
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SplashHoldPolicyTest {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()

    /** Whether the app may draw now; the splash stays up until it first does. */
    private fun appMayDraw() = !activity.findViewById<View>(android.R.id.content).viewTreeObserver.dispatchOnPreDraw()

    /** Runs what waits for the frame to be rendered, as the window does once it is. */
    private fun firstFrameIsRendered() =
        ReflectionHelpers.callInstanceMethod<List<Runnable>>(activity.window.decorView.viewTreeObserver, "captureFrameCommitCallbacks").forEach(Runnable::run)

    private fun letPass(millis: Long) = ShadowLooper.idleMainLooper(millis, TimeUnit.MILLISECONDS)

    @Test
    fun coldLaunchKeepsTheSplashBriefly() {
        assertTrue(SplashHoldPolicy.keepOnScreen(createdAtMillis = 1_000L, nowMillis = 1_000L, coldStart = true))
        assertTrue(SplashHoldPolicy.keepOnScreen(1_000L, 1_000L + SplashHoldPolicy.MIN_VISIBLE_MILLIS - 1L, coldStart = true))
        assertFalse(SplashHoldPolicy.keepOnScreen(1_000L, 1_000L + SplashHoldPolicy.MIN_VISIBLE_MILLIS, coldStart = true))
    }

    @Test
    fun holdAndExitStayUnderOneSecond() {
        assertTrue(SplashHoldPolicy.MIN_VISIBLE_MILLIS + SplashHoldPolicy.SYSTEM_EXIT_MILLIS < 1_000L)
    }

    /** With an exit listener, Android moves the splash into the app and the app can show for a frame before it. */
    @Test
    fun theSplashExitIsLeftToAndroid() {
        var listening = false
        // Robolectric's own splash screen ignores the listener, so this one notes it.
        val splash = object : android.window.SplashScreen {
            override fun setOnExitAnimationListener(listener: android.window.SplashScreen.OnExitAnimationListener) {
                listening = true
            }

            override fun clearOnExitAnimationListener() = Unit

            override fun setSplashScreenTheme(themeId: Int) = Unit
        }
        ReflectionHelpers.setField(ShadowActivity::class.java, shadowOf(activity), "splashScreen", splash)

        activity.installSplashScreen().holdBriefly(activity, coldStart = true)

        assertSame(splash, activity.splashScreen)
        assertFalse(listening)
    }

    @Test
    fun aColdLaunchCoversHomeUntilTheSplashIsGone() {
        val cover = activity.installSplashScreen().holdBriefly(activity, coldStart = true)

        assertFalse(appMayDraw())
        letPass(SplashHoldPolicy.MIN_VISIBLE_MILLIS)
        assertTrue(appMayDraw())
        // A slow phone renders the first frame long after it was allowed to: the splash is still up.
        letPass(SplashHoldPolicy.SYSTEM_EXIT_MILLIS + 300L)
        assertTrue(cover.covered)
        firstFrameIsRendered()
        letPass(SplashHoldPolicy.SYSTEM_EXIT_MILLIS - 1L)
        assertTrue(cover.covered)
        letPass(1L)
        assertFalse(cover.covered)
    }

    @Test
    fun homeIsNeverCoveredForEver() {
        val cover = activity.installSplashScreen().holdBriefly(activity, coldStart = true)
        letPass(SplashHoldPolicy.MIN_VISIBLE_MILLIS)
        assertTrue(appMayDraw())

        letPass(SplashHoldPolicy.COVER_FALLBACK_MILLIS)

        assertFalse(cover.covered)
    }

    @Test
    fun recreationNeverHoldsTheSplashOrCoversHome() {
        val cover = activity.installSplashScreen().holdBriefly(activity, coldStart = false)

        assertFalse(cover.covered)
        assertTrue(appMayDraw())
    }
}
