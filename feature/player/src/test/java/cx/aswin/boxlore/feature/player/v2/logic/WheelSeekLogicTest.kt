package cx.aswin.boxlore.feature.player.v2.logic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WheelSeekLogicTest {
    private val hour = 3_600_000L

    @Test
    fun `once round the wheel is the whole episode`() {
        assertEquals(0f, wheelAngle(0L, hour))
        assertEquals(90f, wheelAngle(hour / 4, hour))
        assertEquals(360f, wheelAngle(hour * 2, hour))
        assertEquals(0f, wheelAngle(5_000L, 0L))
    }

    @Test
    fun `the dot goes as far as the finger, wherever on the ring the finger went down`() {
        val turn = WheelTurn(hour / 4, hour, lastAngle = 170f)
        // Past the half turn, where a touch's angle jumps from 180 to -180.
        turn.moveTo(-170f)
        turn.moveTo(-100f)
        assertEquals(hour / 2, turn.targetMs, 5_000L)
    }

    @Test
    fun `the dot waits at both ends and leaves them at once when the finger turns back`() {
        val end = WheelTurn(hour * 9 / 10, hour, lastAngle = 0f)
        listOf(60f, 120f).forEach(end::moveTo)
        assertEquals(hour, end.targetMs)
        end.moveTo(84f)
        assertEquals(hour * 9 / 10, end.targetMs, 5_000L)

        val start = WheelTurn(0L, hour, lastAngle = 0f)
        start.moveTo(-90f)
        assertEquals(0L, start.targetMs)
    }

    @Test
    fun `a tick is felt every sixtieth of a turn, and not in between`() {
        val turn = WheelTurn(0L, hour, lastAngle = 0f)
        assertFalse(turn.moveTo(4f))
        assertTrue(turn.moveTo(7f))
        assertFalse(turn.moveTo(8f))
    }

    @Test
    fun `only the ring turns, not the Play button in its middle or the corners outside it`() {
        assertFalse(touchesWheelRing(10f, 10f, innerRadius = 50f, outerRadius = 100f))
        assertTrue(touchesWheelRing(0f, -75f, innerRadius = 50f, outerRadius = 100f))
        assertFalse(touchesWheelRing(90f, 90f, innerRadius = 50f, outerRadius = 100f))
    }

    private fun assertEquals(expected: Long, actual: Long, within: Long) = assertTrue(actual in expected - within..expected + within, "expected about $expected, was $actual")
}
