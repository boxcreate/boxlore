package cx.aswin.boxlore.feature.home.campaign

import android.graphics.drawable.Animatable2
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import kotlin.math.roundToInt

/**
 * Draws [webp] and plays it while [playing], as the Lottie path plays its animations: before its first
 * start it holds its first frame. A pause after it started stops it on its frame, and the next start
 * plays it again from its first frame (an animated drawable can't resume mid-loop). When its last loop
 * ends, or it leaves composition after starting, the [onEnd] it started with runs and the drawable is
 * released, so the still is drawn; one that never started, or an endless one, stays for the next time
 * it is drawn.
 */
@Composable
@Suppress("LongParameterList")
internal fun CampaignWebpAnimation(
    webp: CampaignWebpMotion,
    playing: Boolean,
    contentScale: ContentScale,
    alignment: Alignment,
    modifier: Modifier,
    colorFilter: ColorFilter? = null,
    onStarted: () -> Unit = {},
    onEnd: () -> Unit,
) {
    val drawable = webp.drawable ?: return
    val animatable = drawable as? Animatable2 ?: return
    val play = remember(drawable) { WebpPlay(animatable) }
    val painter = remember(drawable) { DrawablePainter(drawable) }
    val currentEnd by rememberUpdatedState(onEnd)
    val currentStarted by rememberUpdatedState(onStarted)
    DisposableEffect(play) {
        fun finish() {
            if (webp.endless) return
            play.end()
            webp.release()
        }
        val callback = object : Animatable2.AnimationCallback() {
            override fun onAnimationEnd(drawable: Drawable) {
                if (play.ended()) finish()
            }
        }
        animatable.registerAnimationCallback(callback)
        onDispose {
            animatable.unregisterAnimationCallback(callback)
            if (play.began) {
                animatable.stop()
                finish()
            }
        }
    }
    LaunchedEffect(play, playing) {
        when {
            // Let go while this was composed (a new layout's copy, as the old one ended the play): it never starts again.
            webp.drawable !== drawable -> Unit
            !playing -> play.pause()
            play.start(currentEnd) -> currentStarted()
        }
    }
    Image(painter, contentDescription = null, modifier = modifier, alignment = alignment, contentScale = contentScale, colorFilter = colorFilter)
}

/**
 * One drawable's play: whether it began, its pauses, and whom its end is for. A pause stops the
 * drawable on its frame, and the drawable reports that stop as an end; [ended] tells those apart from
 * its last loop's end.
 */
internal class WebpPlay(private val animatable: Animatable2) {
    var began = false
        private set
    private var pauses = 0
    private var onEnd: () -> Unit = {}

    /**
     * Starts it, from its first frame, for [onEnd]: the end goes to the caller that started it, never to
     * one that draws another drawable in its place later. False while it already runs.
     */
    fun start(onEnd: () -> Unit): Boolean {
        if (animatable.isRunning) return false
        this.onEnd = onEnd
        animatable.start()
        began = true
        return true
    }

    /** Tells the caller that started it that its play is over. */
    fun end() = onEnd()

    /** Stops a play under way on its frame. */
    fun pause() {
        if (!began || !animatable.isRunning) return
        pauses++
        animatable.stop()
    }

    /** Whether an end the drawable reported is its last loop's, not a pause's stop. */
    fun ended(): Boolean {
        if (pauses > 0) {
            pauses--
            return false
        }
        return began
    }
}

/**
 * Draws [drawable] at the size it is drawn, again whenever it invalidates itself (an animated drawable's
 * next frame), running the frames it schedules on the main thread. It is the drawable's callback only
 * while remembered.
 */
internal class DrawablePainter(private val drawable: Drawable) :
    Painter(),
    RememberObserver {
    private var invalidations by mutableIntStateOf(0)
    private val handler = Handler(Looper.getMainLooper())
    private val callback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            invalidations++
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            handler.postAtTime(what, `when`)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            handler.removeCallbacks(what)
        }
    }

    override val intrinsicSize: Size
        get() = if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat()) else Size.Unspecified

    override fun DrawScope.onDraw() {
        // Read so that each new frame draws again.
        invalidations
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(canvas.nativeCanvas)
        }
    }

    override fun applyAlpha(alpha: Float): Boolean {
        drawable.alpha = (alpha * OPAQUE).roundToInt().coerceIn(0, OPAQUE)
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        drawable.colorFilter = colorFilter?.asAndroidColorFilter()
        return true
    }

    override fun onRemembered() {
        drawable.callback = callback
    }

    override fun onForgotten() {
        if (drawable.callback === callback) drawable.callback = null
    }

    override fun onAbandoned() = onForgotten()

    private companion object {
        const val OPAQUE = 255
    }
}
