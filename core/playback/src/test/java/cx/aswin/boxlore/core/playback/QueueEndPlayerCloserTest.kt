package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.model.Episode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Close player at end of queue: the player closes only when the setting is on and the episode the service
 * reports as the last one is still the one in the player.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QueueEndPlayerCloserTest {
    private fun episode(id: String) = Episode(id = id, title = "Episode $id", description = "", audioUrl = "https://example.com/$id.mp3")

    @Test
    fun `closes the ended episode only while the setting is on and it is still in the player`() = runTest {
        val ranOut = MutableSharedFlow<String>()
        var enabled = false
        var state = PlayerState(currentEpisode = episode("1"))
        var closes = 0
        QueueEndPlayerCloser.follow(backgroundScope, ranOut, { enabled }, { state }) { closes++ }
        runCurrent()

        ranOut.emit("1")
        runCurrent()
        assertEquals("off: the finished episode stays in the miniplayer", 0, closes)

        enabled = true
        ranOut.emit("1")
        runCurrent()
        assertEquals(1, closes)

        state = PlayerState(currentEpisode = episode("2"))
        ranOut.emit("1")
        runCurrent()
        assertEquals("an episode started since then is never closed", 1, closes)

        state = PlayerState()
        ranOut.emit("1")
        runCurrent()
        assertEquals("an already closed player isn't closed again", 1, closes)
    }
}
