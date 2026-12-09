package cx.aswin.boxlore.core.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * "Close player at end of queue": when the service reports that an episode ended with nothing left to play
 * ([PlaybackLifecycleSignals.queueRanOut]) and the setting is on, the player closes the way a swipe away
 * does. Only the episode that ended is closed, so an episode the listener started in the meantime stays.
 */
internal object QueueEndPlayerCloser {
    fun shouldClose(enabled: Boolean, endedEpisodeId: String, state: PlayerState): Boolean =
        enabled && state.currentEpisode?.id == endedEpisodeId

    /** Closes through [close] for each run-out episode; [enabled] is read when the queue runs out. */
    fun follow(
        scope: CoroutineScope,
        ranOut: Flow<String>,
        enabled: suspend () -> Boolean,
        state: () -> PlayerState,
        close: () -> Unit,
    ): Job = scope.launch {
        ranOut.collect { episodeId ->
            if (shouldClose(enabled(), episodeId, state())) close()
        }
    }
}
