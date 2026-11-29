package cx.aswin.boxlore.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResumeRewindPolicyTest {
    private val second = 1_000L
    private val minute = 60L * second
    private val hour = 60L * minute

    private fun steps(maxMs: Long) = listOf(9 * second, 10 * second, 5 * minute, 5 * minute + 1, hour, hour + 1, 3 * 24 * hour)
        .map { ResumeRewindPolicy.rewindMs(maxMs, it) / second }

    @Test fun `longer breaks go back further, in thirds of the maximum`() {
        assertEquals(listOf(0L, 10L, 10L, 20L, 20L, 30L, 30L), steps(30 * second))
        assertEquals(listOf(0L, 5L, 5L, 10L, 10L, 15L, 15L), steps(15 * second))
        // Thirds of an uneven maximum round to whole seconds.
        assertEquals(listOf(0L, 2L, 2L, 3L, 3L, 5L, 5L), steps(5 * second))
    }

    @Test fun `a maximum of zero turns rewinding off`() {
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 0L, 0L), steps(0L))
    }

    @Test fun `an unknown last listen counts as a long break and a future one as none`() {
        assertEquals(Long.MAX_VALUE, ResumeRewindPolicy.pausedSinceMs(null, 1_000_000L))
        assertEquals(Long.MAX_VALUE, ResumeRewindPolicy.pausedSinceMs(0L, 1_000_000L))
        assertEquals(0L, ResumeRewindPolicy.pausedSinceMs(2_000_000L, 1_000_000L))
        assertEquals(600_000L, ResumeRewindPolicy.pausedSinceMs(400_000L, 1_000_000L))
    }

    @Test fun `it never lands before zero or before the skip beginning point once past it`() {
        assertEquals(70_000L, ResumeRewindPolicy.targetPositionMs(100_000L, 30_000L, skipBeginningMs = 0L))
        assertEquals(0L, ResumeRewindPolicy.targetPositionMs(12_000L, 30_000L, skipBeginningMs = 0L))
        assertEquals(60_000L, ResumeRewindPolicy.targetPositionMs(75_000L, 30_000L, skipBeginningMs = 60_000L))
        // Before the skip point (the listener went back into the intro), only zero bounds it.
        assertEquals(10_000L, ResumeRewindPolicy.targetPositionMs(40_000L, 30_000L, skipBeginningMs = 60_000L))
        // Already at the floor, or nothing to rewind: stay put.
        assertNull(ResumeRewindPolicy.targetPositionMs(60_000L, 30_000L, skipBeginningMs = 60_000L))
        assertNull(ResumeRewindPolicy.targetPositionMs(0L, 30_000L, skipBeginningMs = 0L))
        assertNull(ResumeRewindPolicy.targetPositionMs(100_000L, 0L, skipBeginningMs = 0L))
    }

    @Test fun `a resume on the paused item reports the pause, buffering aside`() {
        val tracker = ResumeRewindTracker()
        assertNull(tracker.onPlaybackWanted(true, "a", 0L))
        assertNull(tracker.onPlaybackWanted(false, "a", 1_000L))
        // Repeated "still paused" reports (buffering, suppression changes) don't move the pause start.
        assertNull(tracker.onPlaybackWanted(false, "a", 5_000L))
        assertEquals(60_000L, tracker.onPlaybackWanted(true, "a", 61_000L))
        // The pause is used once.
        assertNull(tracker.onPlaybackWanted(true, "a", 70_000L))
        // A first start, with no pause seen on this item, never rewinds.
        assertNull(ResumeRewindTracker().onPlaybackWanted(true, "a", 0L))
    }

    @Test fun `moving the playhead or changing the item while paused cancels the rewind`() {
        val seeked = ResumeRewindTracker().apply { onPlaybackWanted(true, "a", 0L) }
        seeked.onPlaybackWanted(false, "a", 0L)
        seeked.onPlayheadMoved()
        assertNull(seeked.onPlaybackWanted(true, "a", hour))

        val switched = ResumeRewindTracker().apply { onPlaybackWanted(true, "a", 0L) }
        switched.onPlaybackWanted(false, "a", 0L)
        switched.onItemChanged()
        assertNull(switched.onPlaybackWanted(true, "a", hour))

        val otherItem = ResumeRewindTracker().apply { onPlaybackWanted(true, "a", 0L) }
        otherItem.onPlaybackWanted(false, "a", 0L)
        assertNull(otherItem.onPlaybackWanted(true, "b", hour))

        // A seek while playing (or the rewind's own seek) doesn't touch the next pause.
        val playing = ResumeRewindTracker().apply { onPlaybackWanted(true, "a", 0L) }
        playing.onPlayheadMoved()
        playing.onPlaybackWanted(false, "a", 0L)
        assertEquals(hour, playing.onPlaybackWanted(true, "a", hour))
    }
}
