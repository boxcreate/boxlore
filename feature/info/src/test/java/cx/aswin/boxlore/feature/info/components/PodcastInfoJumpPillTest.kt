package cx.aswin.boxlore.feature.info.components

import cx.aswin.boxlore.feature.info.R
import cx.aswin.boxlore.feature.info.jumpRowsBefore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PodcastInfoJumpPillTest {
    @Test
    fun `resume prefix used when ongoing session`() {
        assertEquals(R.string.podcast_info_jump_resume, resolveJumpPillPrefix(isOngoing = true))
    }

    @Test
    fun `jump to prefix used when not ongoing session`() {
        assertEquals(R.string.podcast_info_jump_to, resolveJumpPillPrefix(isOngoing = false))
    }

    @Test
    fun `the jump counts the server card row only while it shows outside search`() {
        assertEquals(2, jumpRowsBefore(serverCardShown = false, searching = false))
        assertEquals(3, jumpRowsBefore(serverCardShown = true, searching = false))
        assertEquals(2, jumpRowsBefore(serverCardShown = true, searching = true))
    }
}
