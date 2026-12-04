package cx.aswin.boxlore.tv.ui.home

import cx.aswin.boxlore.tv.model.NowPlaying
import cx.aswin.boxlore.tv.model.TvEpisode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NowPlayingCardRulesTest {
    private val episode = TvEpisode("1", "9", "Episode", "Show", null, durationMinutes = 60)
    private fun now(isPlaying: Boolean, loaded: Boolean = true, id: String = "1") =
        NowPlaying(episode.copy(id = id), isPlaying, progress = 0.5f, elapsedSeconds = 1800, minutesLeft = 30, loaded = loaded)

    @Test
    fun `the card is the remote only for the episode in the player`() {
        assertEquals(CardMode.Playing, NowPlayingCardRules.mode("1", now(isPlaying = true)))
        assertEquals(CardMode.Paused, NowPlayingCardRules.mode("1", now(isPlaying = false)))
    }

    @Test
    fun `the last episode at rest stays a Resume card`() {
        assertEquals(CardMode.Resting, NowPlayingCardRules.mode("1", null))
        assertEquals(CardMode.Resting, NowPlayingCardRules.mode("1", now(isPlaying = false, loaded = false)))
        assertEquals(CardMode.Resting, NowPlayingCardRules.mode("1", now(isPlaying = true, id = "2")))
    }

    @Test
    fun `a short title keeps the card at its least height with a square cover`() {
        assertEquals(420, NowPlayingCardRules.cardHeight(width = 1800, minHeight = 420) { 300 })
    }

    @Test
    fun `the words fit at the width they finally get beside the cover`() {
        // The words need 450 px while the title fits on one line (1300 px or wider) and 520 px once it wraps.
        val words = { width: Int -> if (width >= 1300) 450 else 520 }
        val height = NowPlayingCardRules.cardHeight(width = 1720, minHeight = 420, wordsHeight = words)
        // Regression: the height was worked out with the least-height cover (words 1300 px wide, 450 px tall), but the
        // cover then grew to that height, the title wrapped at 1270 px, and the buttons were pushed out of the card.
        assertEquals(520, height)
        assertTrue(words(1720 - height) <= height)
    }
}
