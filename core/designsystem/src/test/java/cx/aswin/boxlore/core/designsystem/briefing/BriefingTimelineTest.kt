package cx.aswin.boxlore.core.designsystem.briefing

import cx.aswin.boxlore.core.model.Chapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BriefingTimelineTest {
    /** A 5-second greeting, then stories at 0:05, 1:00 and 2:00 of 3:00. */
    private val timeline = BriefingTimeline(listOf(Chapter(5.0, "One"), Chapter(60.0, "Two"), Chapter(120.0, "Three")), 180_000)

    @Test fun `the greeting belongs to the first story and a seek lands on its story`() {
        assertEquals(listOf(0, 0, 0, 1, 1, 2), listOf(0L, 5_000L, 59_000L, 60_000L, 119_000L, 175_000L).map(timeline::storyAt))
        // Players land a moment short of where they were sent.
        assertEquals(1, timeline.storyAt(59_900))
        assertEquals(1f, timeline.shareOf(0) + timeline.shareOf(1) + timeline.shareOf(2), 0.001f)
        assertEquals(1f / 3, timeline.shareOf(0), 0.001f)
    }

    @Test fun `each story fills from its start to the next one's`() {
        assertEquals(0.5f, timeline.heardOf(0, 30_000), 0.001f)
        assertEquals(1f, timeline.heardOf(0, 90_000), 0.001f)
        assertEquals(0.5f, timeline.heardOf(1, 90_000), 0.001f)
        assertEquals(0f, timeline.heardOf(2, 90_000), 0.001f)
        assertEquals(1f, timeline.heardOf(2, 180_000), 0.001f)
    }

    @Test fun `previous and next move by story and stop at the ends`() {
        assertEquals(60_000L, timeline.previousFrom(130_000))
        assertEquals(5_000L, timeline.previousFrom(70_000))
        assertEquals(0L, timeline.previousFrom(20_000))
        assertEquals(60_000L, timeline.nextFrom(20_000))
        assertEquals(60_000L, timeline.nextFrom(1_000), "The greeting is part of the first story, so Next goes to the second")
        assertNull(timeline.nextFrom(130_000))
        assertNull(BriefingTimeline(listOf(Chapter(5.0, "Only")), 60_000).nextFrom(1_000))
    }

    @Test fun `the length is known before the player knows it, and without stories`() {
        assertEquals(150_000L, BriefingTimeline(listOf(Chapter(0.0, "One"), Chapter(120.0, "Two")), 0).totalMs)
        assertEquals(90_000L, BriefingTimeline(emptyList(), 90_000).totalMs)
        assertEquals(0L, BriefingTimeline(emptyList(), 0).totalMs)
        assertEquals(listOf(8, 1), listOf(briefingMinutes(480_000), briefingMinutes(5_000)))
        assertEquals(listOf(6, 1), listOf(briefingMinutesLeft(480_000, 130_000), briefingMinutesLeft(480_000, 479_000)))
    }

    @Test fun `it is over only at a known end`() {
        assertEquals(listOf(false, false, true, true), listOf(0L, 178_000L, 179_000L, 180_000L).map(timeline::isOverAt))
        assertFalse(BriefingTimeline(listOf(Chapter(0.0, "One")), 0).isOverAt(30_000))
    }

    @Test fun `three rows roll with the current story kept in view`() {
        val shown = (0 until 6).map { current -> briefingFirstRow(current, 6, 3).let { it until it + 3 } }
        assertEquals(listOf(0, 0, 1, 2, 3, 3), shown.map { it.first })
        shown.forEachIndexed { current, rows -> assertTrue(current in rows) }
        assertEquals(0, briefingFirstRow(1, 2, 3))
    }

    @Test fun `heard stories tick, one is current, and a finished Brief is all heard`() {
        val playing = BriefingProgress(timeline, started = true, finished = false) { 90_000 }
        assertEquals(listOf(BriefingStoryStatus.Heard, BriefingStoryStatus.Current, BriefingStoryStatus.Waiting), (0..2).map { playing.statusOf(it, playing.currentStory) })
        assertEquals(1.5f, playing.reach(), 0.001f)
        assertEquals(2, playing.minutesLeft)
        val waiting = BriefingProgress(timeline, started = false, finished = false) { 0 }
        assertEquals(List(3) { BriefingStoryStatus.Waiting }, (0..2).map { waiting.statusOf(it, 0) })
        assertNull(waiting.minutesLeft)
        val finished = BriefingProgress(timeline, started = false, finished = true) { 180_000 }
        assertEquals(List(3) { BriefingStoryStatus.Heard }, (0..2).map { finished.statusOf(it, 2) })
        assertEquals(3f, finished.reach(), 0.001f)
    }
}
