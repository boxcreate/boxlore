package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.model.Episode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StartingEpisodePauseTest {
    private val player = MutableStateFlow(playing("another"))

    /** What the player had loaded at each pause. */
    private val pauses = mutableListOf<String>()
    private var loaded = "another"

    private fun TestScope.brief() = StartingEpisodePause(backgroundScope, player, StandardTestDispatcher(testScheduler)) { pauses += loaded }

    /** A start is announced, then loaded, in one go on the main thread. */
    private fun start(id: String) {
        player.value = playing(id)
        loaded = id
    }

    @Test
    fun `an episode that is playing pauses at once`() = runTest {
        start("brief")
        brief().pause("brief")
        assertEquals(listOf("brief"), pauses)
    }

    @Test
    fun `Pause during a start waits for the episode to load, and leaves what is playing alone`() = runTest {
        val brief = brief()
        brief.onPlay("brief")
        brief.pause("brief")
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), pauses)
        start("brief")
        testScheduler.runCurrent()
        assertEquals(listOf("brief"), pauses)
    }

    @Test
    fun `playing again drops the waiting pause`() = runTest {
        val brief = brief()
        brief.onPlay("brief")
        brief.pause("brief")
        testScheduler.runCurrent()
        brief.onPlay("brief")
        start("brief")
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), pauses)
    }

    @Test
    fun `an episode nobody started, or whose start failed, pauses nothing`() = runTest {
        val brief = brief()
        brief.pause("brief")
        testScheduler.runCurrent()
        brief.onPlay("brief")
        brief.pause("brief")
        testScheduler.advanceTimeBy(60_000)
        start("brief")
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), pauses)
    }

    private fun playing(id: String) = PlayerState(currentEpisode = Episode(id = id, title = "", description = "", audioUrl = ""), isPlaying = true)
}
