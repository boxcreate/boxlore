package cx.aswin.boxlore.feature.home.campaign

import android.graphics.Color
import android.graphics.drawable.Animatable2
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * A drawable that plays as an AnimatedImageDrawable does, without decoding (Robolectric can't decode
 * animated WebP): a running drawable reports its stop as an end, posted to the main thread, and tests
 * end its last loop with [finish].
 */
internal class FakeAnimatedDrawable(private val width: Int = 16, private val height: Int = 9) :
    ColorDrawable(Color.BLUE),
    Animatable2 {
    private val handler = Handler(Looper.getMainLooper())
    private val callbacks = mutableListOf<Animatable2.AnimationCallback>()
    private var running = false

    var starts = 0
        private set

    override fun start() {
        running = true
        starts++
    }

    override fun stop() {
        if (!running) return
        running = false
        postEnd()
    }

    override fun isRunning(): Boolean = running

    /** Its last loop ends. */
    fun finish() {
        running = false
        postEnd()
    }

    private fun postEnd() {
        handler.post { callbacks.toList().forEach { it.onAnimationEnd(this) } }
    }

    override fun registerAnimationCallback(callback: Animatable2.AnimationCallback) {
        callbacks += callback
    }

    override fun unregisterAnimationCallback(callback: Animatable2.AnimationCallback): Boolean = callbacks.remove(callback)

    override fun clearAnimationCallbacks() = callbacks.clear()

    override fun getIntrinsicWidth(): Int = width

    override fun getIntrinsicHeight(): Int = height
}

/** Decodes nothing: gives [answer] and records the width, height and loops it was asked for. */
internal class FakeWebpDecoder(private val answer: () -> Drawable? = { FakeAnimatedDrawable() }) : AnimatedWebpDecoder {
    val asked = mutableListOf<List<Int>>()

    override fun decode(file: File, width: Int, height: Int, loops: Int): Drawable? {
        asked += listOf(width, height, loops)
        return answer()
    }
}

/**
 * An animated WebP container of [width] × [height] with [frames] whole-canvas frames of 100 ms. Its
 * image data is a stand-in, so only the container reads; [FakeWebpDecoder] does the decoding.
 */
internal fun animatedWebp(width: Int, height: Int, frames: Int = 10): ByteArray {
    fun le24(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte())
    fun le32(value: Int) = le24(value) + (value ushr 24).toByte()
    fun chunk(tag: String, payload: ByteArray) = tag.toByteArray() + le32(payload.size) + payload + ByteArray(payload.size % 2)
    val header = chunk("VP8X", byteArrayOf(0x12, 0, 0, 0) + le24(width - 1) + le24(height - 1)) + chunk("ANIM", ByteArray(6))
    val frame = chunk("ANMF", le24(0) + le24(0) + le24(width - 1) + le24(height - 1) + le24(100) + byteArrayOf(0) + chunk("VP8L", ByteArray(5)))
    val body = "WEBP".toByteArray() + header + List(frames) { frame }.reduce(ByteArray::plus)
    return "RIFF".toByteArray() + le32(body.size) + body
}
