package cx.aswin.boxlore.tv.ui.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SeekTrackRulesTest {
    // The resting bar on a 1080p TV: 928 px wide, a 12 px track, an 8 px handle and 10 px gaps.
    private fun parts(progress: Float) = SeekTrackRules.parts(width = 928f, x = 928f * progress, handleWidth = 8f, gap = 10f, trackHeight = 12f)

    @Test
    fun `just after the start no stray dot shows before the handle`() {
        // Regression: at a minute into a half-hour episode the played part was a 20 px dot beside the handle.
        val start = parts(progress = 0.037f)
        assertNull(start.playedEnd)
        assertNotNull(start.restStart)
    }

    @Test
    fun `further in, both parts show and keep clear of the handle`() {
        val middle = parts(progress = 0.4f)
        assertEquals(928f * 0.4f - 14f, middle.playedEnd!!, 0.01f)
        assertEquals(928f * 0.4f + 14f, middle.restStart!!, 0.01f)
    }

    @Test
    fun `near the end the rest of the track and its end stop give way`() {
        val end = parts(progress = 0.98f)
        assertNotNull(end.playedEnd)
        assertNull(end.restStart)
    }
}
