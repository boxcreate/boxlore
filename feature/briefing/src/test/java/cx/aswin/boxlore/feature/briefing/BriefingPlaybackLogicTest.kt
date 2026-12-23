package cx.aswin.boxlore.feature.briefing

import cx.aswin.boxlore.core.designsystem.briefing.BriefingTimeline
import cx.aswin.boxlore.core.model.Chapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BriefingPlaybackLogicTest {
    @Test
    fun `selecting another story seeks without pausing active briefing`() {
        val action =
            resolveBriefingPlaybackAction(
                isCurrentBriefing = true,
                isPlaying = true,
                requestedPositionMs = 120_000L,
            )

        assertEquals(
            BriefingPlaybackAction.SeekToStory(
                positionMs = 120_000L,
                resumeAfterSeek = false,
            ),
            action,
        )
    }

    @Test
    fun `selecting a story resumes its paused briefing after seeking`() {
        val action =
            resolveBriefingPlaybackAction(
                isCurrentBriefing = true,
                isPlaying = false,
                requestedPositionMs = 120_000L,
            )

        assertEquals(
            BriefingPlaybackAction.SeekToStory(
                positionMs = 120_000L,
                resumeAfterSeek = true,
            ),
            action,
        )
    }

    @Test
    fun `Listen resumes the loaded Brief and starts it over anything else`() {
        assertEquals(BriefingPlaybackAction.Resume, resolveBriefingPlaybackAction(isCurrentBriefing = true, isPlaying = false, requestedPositionMs = null))
        assertEquals(BriefingPlaybackAction.StartBriefing(null), resolveBriefingPlaybackAction(isCurrentBriefing = false, isPlaying = true, requestedPositionMs = null))
    }

    @Test
    fun `the seek bar never moves another episode that is playing`() {
        assertEquals(BriefingPlaybackAction.StartBriefing(60_000L), resolveBriefingSeekAction(isCurrentBriefing = false, positionMs = 60_000L))
        // Moving a paused Brief leaves it paused.
        assertEquals(BriefingPlaybackAction.SeekToStory(60_000L, resumeAfterSeek = false), resolveBriefingSeekAction(isCurrentBriefing = true, positionMs = 60_000L))
    }

    @Test
    fun `playback leaves the story list alone while the listener scrolls and for the hold after the scroll ends`() {
        val hold = StoryFollowHold()
        assertTrue(hold.mayFollow(0L), "Nothing scrolled yet")
        // A long scroll: started at 0, still going at 6s, ended at 7s.
        hold.onScrolling(true, 0L)
        assertFalse(hold.mayFollow(6_000L), "Never while the listener scrolls")
        hold.onScrolling(false, 7_000L)
        assertFalse(hold.mayFollow(7_000L + LISTENER_SCROLL_HOLD_MS - 1), "The hold runs from the end of the scroll")
        assertTrue(hold.mayFollow(7_000L + LISTENER_SCROLL_HOLD_MS))
        // The list's own move to the playing story starts no hold.
        hold.following = true
        hold.onScrolling(true, 20_000L)
        hold.following = false
        hold.onScrolling(false, 20_500L)
        assertTrue(hold.mayFollow(20_600L))
    }

    @Test
    fun `the heard line has a dot at each next story it has reached`() {
        val timeline = BriefingTimeline((0 until 4).map { Chapter(it * 100.0, "Story $it") }, 400_000)
        assertEquals(emptyList<Float>(), timeline.startsHeardBy(0f))
        assertEquals(emptyList<Float>(), timeline.startsHeardBy(0.24f))
        assertEquals(listOf(0.25f, 0.5f), timeline.startsHeardBy(0.6f))
        assertEquals(listOf(0.25f, 0.5f, 0.75f), timeline.startsHeardBy(1f))
        assertEquals(emptyList<Float>(), BriefingTimeline(emptyList(), 400_000).startsHeardBy(1f))
    }
}
