package cx.aswin.boxlore.core.playback

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pauses one episode, also while its start is still loading: the pause then waits for it to load, so
 * Play followed by a quick Pause leaves it loaded and silent. Any other episode is never paused.
 *
 * [dispatcher] has to post, not run in place: a start is announced just before the player loads it,
 * and a pause in between would be undone by the load.
 */
class StartingEpisodePause(
    private val scope: CoroutineScope,
    private val player: StateFlow<PlayerState>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val pausePlayer: () -> Unit,
) {
    private var starting: String? = null
    private var waiting: Job? = null

    /** The listener asked to play [episodeId], which drops a pause that is still waiting. */
    fun onPlay(episodeId: String) {
        waiting?.cancel()
        starting = episodeId
    }

    /** The listener asked to pause [episodeId]. */
    fun pause(episodeId: String) {
        waiting?.cancel()
        if (player.value.currentEpisode?.id == episodeId) {
            pausePlayer()
        } else if (starting == episodeId) {
            waiting = scope.launch(dispatcher) {
                withTimeoutOrNull(START_WAIT_MS) { player.first { it.currentEpisode?.id == episodeId } } ?: return@launch
                pausePlayer()
            }
        }
    }

    private companion object {
        /** A start that takes longer than this has failed. */
        const val START_WAIT_MS = 15_000L
    }
}
