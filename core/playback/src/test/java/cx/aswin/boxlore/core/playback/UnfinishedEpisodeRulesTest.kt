package cx.aswin.boxlore.core.playback

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Which idle episodes the card counts, which the automatic clean-up takes, the time left and the daily run. */
class UnfinishedEpisodeRulesTest {
    private val now = 400L * DAY

    @Test
    fun `with the clean-up on the card counts 7 to 30 days and the clean-up takes what is older`() {
        val episodes = listOf(episode("31d", 31 * DAY), episode("30d", 30 * DAY), episode("8d", 8 * DAY))

        assertEquals(episodes, UnfinishedEpisodeRules.counted(episodes, now, autoCleanupOn = false))
        assertEquals(listOf("30d", "8d"), UnfinishedEpisodeRules.counted(episodes, now, autoCleanupOn = true).map { it.episodeId })
        assertEquals(listOf("31d"), UnfinishedEpisodeRules.autoCleanupTargets(episodes, now).map { it.episodeId })
    }

    @Test
    fun `time left adds up known lengths only`() {
        val unknown = episode("unknown", DAY).copy(durationMs = 0L)
        val nearlyDone = episode("over", DAY).copy(progressMs = 700_000L, durationMs = 600_000L)
        assertNull(unknown.remainingMs)
        assertEquals(0L, nearlyDone.remainingMs)
        assertEquals(540_000L * 2, UnfinishedEpisodeRules.totalRemainingMs(listOf(episode("a", DAY), episode("b", DAY), unknown, nearlyDone)))
    }

    @Test
    fun `the clean-up runs at most once a day, and again after the clock is set back`() {
        assertTrue(UnfinishedEpisodeRules.isAutoCleanupDue(lastRunMs = 0L, nowMs = now))
        assertFalse(UnfinishedEpisodeRules.isAutoCleanupDue(lastRunMs = now - DAY + 1, nowMs = now))
        assertTrue(UnfinishedEpisodeRules.isAutoCleanupDue(lastRunMs = now - DAY, nowMs = now))
        assertTrue(UnfinishedEpisodeRules.isAutoCleanupDue(lastRunMs = now + DAY, nowMs = now))
    }

    private fun episode(id: String, idleMs: Long) =
        UnfinishedEpisode(id, "show", "Episode $id", "Show", null, null, progressMs = 60_000L, durationMs = 600_000L, lastPlayedAt = now - idleMs)

    private companion object {
        const val DAY = 24L * 60L * 60L * 1_000L
    }
}
