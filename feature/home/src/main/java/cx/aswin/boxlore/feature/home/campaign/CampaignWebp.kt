package cx.aswin.boxlore.feature.home.campaign

import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.airbnb.lottie.LottieComposition
import cx.aswin.boxlore.core.catalog.campaign.CampaignLoops
import cx.aswin.boxlore.core.catalog.campaign.CampaignWebpRules
import java.io.File
import kotlin.math.roundToInt

/** A campaign animation ready to play over its still: a parsed Lottie or a decoded animated WebP. */
@Stable
sealed interface CampaignMotion {
    /** False once its play is over and its frames are let go (an animated WebP's); the still is drawn. */
    val available: Boolean

    /** One loop's length in milliseconds. */
    val loopMs: Long

    @Immutable
    class Lottie(val composition: LottieComposition) : CampaignMotion {
        override val available: Boolean get() = true
        override val loopMs: Long get() = composition.duration.toLong()
    }
}

/**
 * An animated WebP decoded no larger than it is drawn, ready to play over its still; [loopMs] is
 * one loop's length. Its drawable is an [Animatable2] already set to play its loops. Once that play is
 * over (its last loop ended, or a started play left the screen), [release] lets the drawable go, so its
 * frames are freed and the still is drawn from then on. An [endless] one is never over: it keeps its
 * frames and starts again whenever it is back in front of the listener.
 */
@Stable
class CampaignWebpMotion(drawable: Drawable, override val loopMs: Long, val endless: Boolean = false) : CampaignMotion {
    /** The drawable that plays, until [release]. */
    var drawable: Drawable? by mutableStateOf(drawable)
        private set

    override val available: Boolean get() = drawable != null

    /** Stops the drawable and lets it go; nothing more is drawn from it. Call on the main thread. */
    fun release() {
        val held = drawable ?: return
        drawable = null
        (held as? Animatable2)?.let { animatable ->
            animatable.clearAnimationCallbacks()
            animatable.stop()
        }
        held.callback = null
    }
}

/**
 * Decodes an animated WebP into a drawable that plays it: the platform's [ImageDecoder] in the app
 * ([platformWebpDecoder]); tests pass their own, since Robolectric can't decode animated WebP.
 */
internal fun interface AnimatedWebpDecoder {
    /**
     * [file] as an [Animatable2] drawable whose frames are [width] × [height] and which plays [loops]
     * times, or null when it doesn't decode as an animation. Called off the main thread; it may throw.
     */
    fun decode(file: File, width: Int, height: Int, loops: Int): Drawable?
}

/** Android's own decoder: an [AnimatedImageDrawable] at the size asked, its repeat count set from the loops. */
internal val platformWebpDecoder =
    AnimatedWebpDecoder { file, width, height, loops ->
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.setTargetSize(width, height)
            // Compose can draw into a software canvas (a captured layer), which can't take hardware memory.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        (drawable as? AnimatedImageDrawable)?.apply { repeatCount = if (CampaignLoops.isEndless(loops)) AnimatedImageDrawable.REPEAT_INFINITE else loops - 1 }
    }

/** Reads a campaign's animated WebP for drawing: its container read again ([CampaignWebpRules]), then decoded no larger than it is drawn. */
internal object CampaignWebpFiles {
    /**
     * [file] decoded by [decoder] to play [loops] times, its canvas scaled by [scale] (never enlarged),
     * or null when its container doesn't read, [fits] refuses its canvas, the decode fails or memory
     * runs out: the still is drawn instead. Call it off the main thread.
     */
    fun read(
        file: File,
        loops: Int,
        decoder: AnimatedWebpDecoder,
        fits: (CampaignWebpRules.Animation) -> Boolean = { true },
        scale: (CampaignWebpRules.Animation) -> Float,
    ): CampaignWebpMotion? {
        val animation = CampaignWebpRules.read(file)?.takeIf(fits) ?: return null
        val factor = scale(animation).coerceIn(0f, 1f)
        val width = (animation.width * factor).roundToInt().coerceIn(1, animation.width)
        val height = (animation.height * factor).roundToInt().coerceIn(1, animation.height)
        val drawable = decoded { decoder.decode(file, width, height, loops) }?.takeIf { it is Animatable2 } ?: return null
        return CampaignWebpMotion(drawable, animation.loopMs, endless = CampaignLoops.isEndless(loops))
    }

    /** The scale that draws a canvas [height] px tall at most [drawnPx] tall. */
    fun heightScale(height: Int, drawnPx: Int): Float = drawnPx.toFloat() / height

    private inline fun decoded(block: () -> Drawable?): Drawable? =
        try {
            block()
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
}
