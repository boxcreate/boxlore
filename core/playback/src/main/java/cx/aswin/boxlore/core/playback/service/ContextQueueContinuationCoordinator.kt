package cx.aswin.boxlore.core.playback.service

import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.playback.PlaybackLifecycleSignals
import cx.aswin.boxlore.core.playback.PlaybackQueueContext
import cx.aswin.boxlore.core.playback.SleepTimerHolder
import cx.aswin.boxlore.core.playback.SmartQueueRefillPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps terminal context playback alive while the service persists completion and refills. */
internal class ContextQueueContinuationCoordinator(
    private val scope: CoroutineScope,
    private val generation: () -> Long,
    private val awaitCompletion: suspend () -> Unit,
    private val refill: suspend (Player, () -> Boolean) -> Boolean,
    private val stop: (Player) -> Unit,
    /** The list ran out: [stop] ended playback after the given item because nothing could follow it. */
    private val ranOut: (MediaItem?) -> Unit = {},
) {
    private var continuationJob: Job? = null

    fun invalidate() {
        continuationJob?.cancel()
        continuationJob = null
    }

    fun onExhausted(player: Player): Boolean {
        if (!PlaybackQueueContext.isContextItem(player.currentMediaItem) || player.hasNextMediaItem()) return false
        if (SleepTimerHolder.sleepAtEndOfEpisode || !player.playWhenReady) return false
        if (continuationJob?.isActive == true) return true
        val activation = generation()
        val item = player.currentMediaItem
        val isCurrent = {
            generation() == activation &&
                player.currentMediaItem == item &&
                player.playWhenReady &&
                !SleepTimerHolder.sleepAtEndOfEpisode
        }
        continuationJob = scope.launch { continueWhenReady(player, item, isCurrent) }
        return true
    }

    private suspend fun continueWhenReady(player: Player, item: MediaItem?, isCurrent: () -> Boolean) {
        try {
            awaitCompletion()
            if (!isCurrent()) return
            val added = refill(player, isCurrent)
            if (added) awaitNextItem(player, isCurrent)
            if (!isCurrent()) return
            if (added && player.hasNextMediaItem()) {
                advanceAfterCompletion(player)
                player.prepare()
                player.play()
            } else {
                stop(player)
                // Added episodes a Cast receiver never showed in time, or one the listener queued
                // during the wait, still wait in the queue.
                if (!added && !player.hasNextMediaItem()) ranOut(item)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e("AutoQueue", "Context continuation failed", error)
            // A refill that failed doesn't mean the list is empty, so it is never reported as run out.
            if (isCurrent()) stop(player)
        }
    }

    private fun advanceAfterCompletion(player: Player) {
        val episodeId = player.currentMediaItem?.mediaId?.let(SmartQueueRefillPolicy::stripQueuePrefixes)
        PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = episodeId
        try {
            player.seekToNextMediaItem()
        } finally {
            scope.launch {
                delay(2_000L)
                if (PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId == episodeId) {
                    PlaybackLifecycleSignals.serviceOwnedNaturalAdvanceEpisodeId = null
                }
            }
        }
    }

    private suspend fun awaitNextItem(player: Player, isCurrent: () -> Boolean) {
        // Cast insertion becomes visible only after the receiver acknowledges the batch.
        withTimeoutOrNull(5_000L) {
            while (isCurrent() && !player.hasNextMediaItem()) delay(50L)
        }
    }
}
