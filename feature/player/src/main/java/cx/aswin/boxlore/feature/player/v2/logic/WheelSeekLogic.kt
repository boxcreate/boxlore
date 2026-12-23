package cx.aswin.boxlore.feature.player.v2.logic

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

private const val FULL_TURN = 360f

/** Ticks felt in one full turn, like the minutes on a clock. */
private const val TICKS_PER_TURN = 60

/** Where the dot sits at [positionMs], in degrees clockwise from the top: once round is the whole episode. */
internal fun wheelAngle(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (positionMs.toDouble() / durationMs).toFloat().coerceIn(0f, 1f) * FULL_TURN

/** The signed shortest turn from [from] to [to], both in degrees. */
internal fun turnBetween(from: Float, to: Float): Float {
    val raw = (to - from) % FULL_TURN
    return when {
        raw > FULL_TURN / 2 -> raw - FULL_TURN
        raw < -FULL_TURN / 2 -> raw + FULL_TURN
        else -> raw
    }
}

/** The angle of a touch around the wheel's centre, in degrees clockwise. */
internal fun touchAngle(dx: Float, dy: Float): Float = (atan2(dy, dx) * 180f / PI.toFloat())

/** Only the ring turns the wheel: not the Play button inside [innerRadius], nor the corners outside [outerRadius]. */
internal fun touchesWheelRing(dx: Float, dy: Float, innerRadius: Float, outerRadius: Float): Boolean = hypot(dx, dy) in innerRadius..outerRadius

/** Follows a finger round the wheel from wherever it went down: the dot moves as far as the finger does. */
internal class WheelTurn(startMs: Long, private val durationMs: Long, private var lastAngle: Float) {
    private var angle = wheelAngle(startMs, durationMs)

    /** The moment the dot points at now. */
    val targetMs: Long get() = (angle.toDouble() / FULL_TURN * durationMs).toLong().coerceIn(0L, durationMs.coerceAtLeast(0L))

    /** Moves to [touch]; true when a tick passed. At either end the dot waits, and turning back moves it at once. */
    fun moveTo(touch: Float): Boolean {
        val tick = tickAt(angle)
        angle = (angle + turnBetween(lastAngle, touch)).coerceIn(0f, FULL_TURN)
        lastAngle = touch
        return tickAt(angle) != tick
    }

    private fun tickAt(angle: Float): Int = (angle / FULL_TURN * TICKS_PER_TURN).toInt()
}
