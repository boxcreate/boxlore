package cx.aswin.boxlore.feature.home

import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.playback.PlayerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeBriefPlaceTest {
    private val today = "briefing_global_2026-12-23"
    private val brief = MutableStateFlow<String?>(today)
    private val player = MutableStateFlow(PlayerState())

    @Test
    fun `the place starts where the listener left it, follows only the Brief and stays there after`() = runTest {
        val places = mutableListOf<BriefPlace?>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { briefPlaces(brief, player) { id -> BriefPlace(id, 90_000, 480_000) }.toList(places) }
        player.value = playing("another", 5_000)
        // Loading reports 0 before the saved place: the card must not jump back to the first story.
        player.value = playing(today, 0, loading = true)
        player.value = playing(today, 90_500)
        player.value = playing("another", 7_000)
        assertEquals(listOf(90_000L, 90_500L), places.map { it?.positionMs })
        assertEquals(480_000L, places.last()?.durationMs)
        brief.value = null
        assertEquals(null, places.last())
        job.cancel()
    }

    @Test
    fun `a Brief never heard has no place until it plays`() = runTest {
        val places = mutableListOf<BriefPlace?>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { briefPlaces(brief, player) { null }.toList(places) }
        player.value = playing(today, 0, loading = true)
        player.value = playing(today, 1_000)
        assertEquals(listOf(null, 0L, 1_000L), places.map { it?.positionMs })
        job.cancel()
    }

    private fun playing(id: String, positionMs: Long, loading: Boolean = false) = PlayerState(
        currentEpisode = Episode(id = id, title = "", description = "", audioUrl = ""),
        isPlaying = !loading,
        isLoading = loading,
        position = positionMs,
    )
}
