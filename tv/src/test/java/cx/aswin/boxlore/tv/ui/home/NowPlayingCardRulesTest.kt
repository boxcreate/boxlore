package cx.aswin.boxlore.tv.ui.home

import cx.aswin.boxlore.tv.model.NowPlaying
import cx.aswin.boxlore.tv.model.TvEpisode
import org.junit.jupiter.api.Assertions.assertEquals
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
    fun `the cover stays square when a long title makes the card taller`() {
        // Regression: the cover kept the short card's width at the taller card's height, cropping it to a strip.
        assertEquals(482, NowPlayingCardRules.coverSide(height = 482, room = 1200, fallback = 420))
        assertEquals(420, NowPlayingCardRules.coverSide(height = 420, room = 1200, fallback = 420))
    }

    @Test
    fun `the cover never takes more room than the card has, and has a size while the height is unknown`() {
        assertEquals(300, NowPlayingCardRules.coverSide(height = 482, room = 300, fallback = 420))
        assertEquals(420, NowPlayingCardRules.coverSide(height = null, room = 1200, fallback = 420))
    }
}
