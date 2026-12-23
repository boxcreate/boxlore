package cx.aswin.boxlore.core.playback

import android.util.Log
import androidx.media3.common.MediaItem
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which episodes a resume loads into an empty player, and which of them starts. */
internal object ResumeQueuePolicy {
    /**
     * [shown] is the episode the mini player shows, and it is always the one that starts. A saved
     * queue that does not hold it, as after another device's episode was handed over while this
     * phone was idle, gets it in front; starting that queue's own first entry would play an
     * episode the listener did not ask for.
     */
    fun plan(queue: List<Episode>, shown: Episode): Pair<List<Episode>, Int> {
        // An episode can be queued under another of its IDs; the same audio address is the same episode.
        val index = queue.indexOfFirst { it.id == shown.id || (shown.audioUrl.isNotBlank() && it.audioUrl == shown.audioUrl) }
        return if (index >= 0) queue to index else (listOf(shown) + queue) to 0
    }
}

/**
 * Resume / skip transport helpers for [cx.aswin.boxlore.core.playback.PlaybackRepository].
 */
internal class PlaybackTransportHelper(
    private val scope: CoroutineScope,
    private val playerStateFlow: MutableStateFlow<PlayerState>,
    private val mediaHandle: PlaybackMediaControllerHandle,
    private val storePendingEntryPoint: (android.os.Bundle?) -> Unit,
    private val resolveInitialSeekMs: suspend (episodeId: String, entryPointKey: String?) -> Long,
    private val resolvePersistedResumePositionMs: suspend (
        episodeId: String,
        entryPointKey: String?,
    ) -> Long?,
    private val playQueue: suspend (
        episodes: List<Episode>,
        podcast: Podcast,
        startIndex: Int,
        entryPoint: PlaybackEntryPoint,
        initialPositionMs: Long?,
        sourceContext: android.os.Bundle?,
    ) -> Unit,
    /** IDs whose episode's completed download is held by another of its IDs, mapped to that ID. */
    private val downloadHolders: suspend (List<String>) -> Map<String, String> = { emptyMap() },
) {
    /** The episode and place the listener last moved to while the player held nothing ([seekBeforeLoadMs]). */
    private var seekBeforeLoad: Pair<String?, Long>? = null

    /** Moves the playhead to [positionMs] and shows it there; with nothing loaded yet, [resume] starts there. */
    fun seekTo(positionMs: Long, play: Boolean = false) {
        val controller = mediaHandle.controller
        val isEmpty = controller == null || controller.mediaItemCount == 0
        seekBeforeLoad = if (isEmpty) playerStateFlow.value.currentEpisode?.id to positionMs else null
        controller?.seekTo(positionMs)
        playerStateFlow.value = playerStateFlow.value.copy(position = positionMs)
        if (play) controller?.play()
    }

    /** Skips [deltaMs] within the episode, from the shown position while the player holds nothing. */
    fun skipBy(deltaMs: Long) {
        val controller = mediaHandle.controller ?: return
        val isLoaded = controller.mediaItemCount > 0
        val fromMs = if (isLoaded) controller.currentPosition else playerStateFlow.value.position
        val durationMs = if (isLoaded) controller.duration else playerStateFlow.value.duration
        val targetMs = (fromMs.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L)
        seekTo(if (durationMs > 0L) targetMs.coerceAtMost(durationMs) else targetMs)
    }

    /** Where the listener moved [episodeId] before it was loaded, while the screen still shows that place. */
    private fun seekBeforeLoadMs(episodeId: String): Long? = seekBeforeLoad
        ?.takeIf { (id, positionMs) -> id == episodeId && positionMs == playerStateFlow.value.position }
        ?.second

    fun resume(entryPointContext: android.os.Bundle? = null) {
        val controller = mediaHandle.controller ?: return

        Log.d("PlaybackRepo", "resume() called: mediaItemCount=${controller.mediaItemCount}, statePos=${playerStateFlow.value.position}")

        val currentEpisode = playerStateFlow.value.currentEpisode
        // If controller has no media but we have state, reload the FULL queue
        if (controller.mediaItemCount == 0 && currentEpisode != null) {
            val queue = playerStateFlow.value.queue
            val podcast = playerStateFlow.value.currentPodcast

            Log.d("PlaybackRepo", "resume(): Controller empty, reloading full queue (${queue.size} items)")
            scope.launch { reloadAndPlay(controller, currentEpisode, podcast, queue, entryPointContext) }
        } else {
            Log.d("PlaybackRepo", "resume(): Media exists, just calling play()")
            applyResumeSource(entryPointContext, "resume_player")
            // After a playback error the player sits idle; play() alone would not retry.
            if (controller.playbackState == androidx.media3.common.Player.STATE_IDLE) controller.prepare()
            controller.play()
        }
    }

    /**
     * Attributes the resume so playback_started isn't logged as "not set". An explicit source (e.g. a
     * screen that set PendingEntryPoint just before) always wins via setIfAbsent; otherwise [default]
     * tags the surface this resume came from.
     */
    private fun applyResumeSource(entryPointContext: android.os.Bundle?, default: String) {
        if (entryPointContext?.getString("entry_point") != null) {
            storePendingEntryPoint(entryPointContext)
        } else {
            cx.aswin.boxlore.core.analytics.PendingEntryPoint.setIfAbsent(
                cx.aswin.boxlore.core.analytics.PendingEntryPoint
                    .withScreens(mapOf("entry_point" to default)),
            )
        }
    }

    /** Loads [queue], or [currentEpisode] alone without one, into the empty player and plays [currentEpisode]. */
    private suspend fun reloadAndPlay(
        controller: androidx.media3.session.MediaController,
        currentEpisode: Episode,
        podcast: Podcast?,
        queue: List<Episode>,
        entryPointContext: android.os.Bundle?,
    ) {
        val savedPosition =
            PlaybackControllerStatePolicy.resolveResumePositionMs(
                persistedPositionMs =
                resolvePersistedResumePositionMs(
                    currentEpisode.id,
                    entryPointContext?.getString("entry_point"),
                ),
                restoredStatePositionMs =
                playerStateFlow.value
                    .takeIf { it.currentEpisode?.id == currentEpisode.id }
                    ?.position
                    ?: 0L,
            )
        val cacheIds = downloadHolders((queue.map { it.id } + currentEpisode.id).distinct())
        // Loaded while the queue was being read, by a newer play or a second tap: that one stays.
        if (controller.mediaItemCount > 0) {
            controller.play()
            return
        }
        // Read last: the listener may move the playhead while the queue is still being read.
        val pickedPosition = seekBeforeLoadMs(currentEpisode.id)
        seekBeforeLoad = null
        val startPosition = pickedPosition ?: savedPosition

        fun requestStart(episodeId: String) = PlaybackActivationRequest.set(
            episodeId,
            startPosition,
            applyIntroTrim = pickedPosition == null && startPosition == 0L,
            resumesSavedProgress = pickedPosition == null && startPosition > 0L,
        )
        if (queue.isNotEmpty() && podcast != null) {
            // Find current episode in queue and reload from that point
            val (reloaded, startIndex) = ResumeQueuePolicy.plan(queue, currentEpisode)
            Log.d("PlaybackRepo", "resume(): Reloading queue from index $startIndex with position=$startPosition")

            val mediaItems = reloaded.map { queueItem(it, podcast, entryPointContext, cacheIds[it.id]) }

            // The queue can hold the shown episode under another of its IDs; the player reports that one.
            requestStart(reloaded[startIndex].id)
            controller.setMediaItems(mediaItems, startIndex, startPosition.coerceAtLeast(0L))
            controller.prepare()
            applyResumeSource(entryPointContext, "resume_restore")
            controller.play()
        } else {
            // Fallback: single episode resume (no queue available)
            Log.d("PlaybackRepo", "resume(): No queue, loading single episode")
            val mediaItem = singleEpisodeItem(currentEpisode, podcast, entryPointContext, cacheIds[currentEpisode.id])
            requestStart(currentEpisode.id)
            controller.setMediaItem(mediaItem, startPosition.coerceAtLeast(0L))
            controller.prepare()
            applyResumeSource(entryPointContext, "resume_restore")
            controller.play()
        }
    }

    /** The media item for [episode] in a reloaded queue; [cacheId] as in [singleEpisodeItem]. */
    private fun queueItem(episode: Episode, podcast: Podcast, entryPointContext: android.os.Bundle?, cacheId: String?): MediaItem {
        val metadata =
            androidx.media3.common.MediaMetadata
                .Builder()
                .setTitle(episode.title)
                .setArtist(episode.podcastTitle ?: podcast.title)
                .setArtworkUri(
                    PlaybackUris.parseOrNull(
                        episode.imageUrl?.takeIf { it.isNotBlank() }
                            ?: episode.podcastImageUrl?.takeIf { it.isNotBlank() }
                            ?: podcast.imageUrl,
                    ),
                ).setDisplayTitle(episode.title)
                .setSubtitle(episode.podcastTitle ?: podcast.title)
                .setGenre(episode.podcastGenre ?: podcast.genre)
                .setExtras(PlaybackQueueContext.extras(episode, entryPointContext))
                .build()

        return MediaItem
            .Builder()
            .setUri(episode.audioUrl)
            .setMimeType(episode.enclosureType)
            .setMediaMetadata(metadata)
            .setMediaId(episode.id)
            .setCustomCacheKey(
                PlaybackMediaIdPolicy.customCacheKey(cacheId ?: episode.id, episode.audioUrl),
            ).build()
    }

    /** The media item for resuming [episode] alone; [cacheId] is the ID whose downloaded bytes play it, if another. */
    private fun singleEpisodeItem(episode: Episode, podcast: Podcast?, entryPointContext: android.os.Bundle?, cacheId: String?,): MediaItem {
        val metadata =
            androidx.media3.common.MediaMetadata
                .Builder()
                .setTitle(episode.title)
                .setArtist(podcast?.title ?: "")
                .setArtworkUri(
                    PlaybackUris.parseOrNull(episode.imageUrl?.takeIf { it.isNotBlank() } ?: podcast?.imageUrl),
                ).setDisplayTitle(episode.title)
                .setSubtitle(podcast?.title ?: "")
                .setGenre(episode.podcastGenre ?: podcast?.genre ?: "Podcast")
                .setExtras(PlaybackQueueContext.extras(episode, entryPointContext))
                .build()
        return MediaItem
            .Builder()
            .setUri(episode.audioUrl)
            .setMimeType(episode.enclosureType)
            .setMediaMetadata(metadata)
            .setMediaId(episode.id)
            .setCustomCacheKey(PlaybackMediaIdPolicy.customCacheKey(cacheId ?: episode.id, episode.audioUrl))
            .build()
    }

    fun reinitializePlaybackIfEmpty(
        controller: androidx.media3.session.MediaController,
        index: Int,
        entryPoint: PlaybackEntryPoint,
        sourceContext: android.os.Bundle? = null,
        initialPositionMs: Long? = null,
    ): Boolean {
        if (controller.mediaItemCount == 0 && playerStateFlow.value.queue.isNotEmpty()) {
            android.util.Log.d("PlaybackRepo", "skipToEpisode: Controller empty but local queue exists. Re-initializing playback.")
            val queue = playerStateFlow.value.queue
            val podcast = playerStateFlow.value.currentPodcast

            if (index in queue.indices && podcast != null) {
                scope.launch {
                    playQueue(queue, podcast, index, entryPoint, initialPositionMs, sourceContext)
                }
                return true
            }
        }
        return false
    }

    /** Moves to the item at [mediaIndex] and plays it from [initialPositionMs], or from its saved place without one. */
    fun restorePositionAndSeek(
        controller: androidx.media3.session.MediaController,
        targetEpisodeId: String,
        mediaIndex: Int,
        entryPointKey: String?,
        initialPositionMs: Long? = null,
    ) {
        scope.launch {
            val isSavedPlace = initialPositionMs == null
            val startPosMs = initialPositionMs ?: resolveInitialSeekMs(targetEpisodeId, entryPointKey)
            android.util.Log.d(
                "PlaybackRepo",
                "skipToEpisode: Starting at ${startPosMs}ms for $targetEpisodeId (entry=$entryPointKey, saved=$isSavedPlace)",
            )
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (mediaIndex != controller.currentMediaItemIndex) {
                    PlaybackActivationRequest.set(
                        targetEpisodeId,
                        startPosMs,
                        applyIntroTrim = isSavedPlace && startPosMs == 0L,
                        resumesSavedProgress = isSavedPlace && startPosMs > 0L,
                    )
                } else {
                    PlaybackActivationRequest.clear()
                }
                controller.seekTo(mediaIndex, startPosMs)
                controller.play()
            }
        }
    }

    /** Plays the queue's episode at [index] from [initialPositionMs], or from its saved place without one. */
    fun skipToEpisode(
        index: Int,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
        sourceContext: android.os.Bundle? = null,
        initialPositionMs: Long? = null,
    ) {
        val controller = mediaHandle.controller
        android.util.Log.d(
            "PlaybackRepo",
            "skipToEpisode: index=$index, controller=${controller != null}, mediaItemCount=${controller?.mediaItemCount ?: -1}",
        )

        if (controller == null) {
            skipOnceConnected(index, entryPoint, sourceContext, initialPositionMs)
            return
        }

        val entryPointContext =
            sourceContext?.takeIf { it.getString("entry_point") != null }
                ?: if (entryPoint != PlaybackEntryPoint.GENERIC) {
                    android.os.Bundle().apply {
                        putString("entry_point", entryPoint.name.lowercase())
                    }
                } else {
                    null
                }

        if (reinitializePlaybackIfEmpty(controller, index, entryPoint, entryPointContext, initialPositionMs)) {
            return
        }

        val targetEpisode = playerStateFlow.value.queue.getOrNull(index)
        if (targetEpisode != null) {
            for (i in 0 until controller.mediaItemCount) {
                if (PlaybackMediaIdPolicy.stripMediaIdPrefixes(controller.getMediaItemAt(i).mediaId) == targetEpisode.id) {
                    android.util.Log.d("PlaybackRepo", "skipToEpisode: Found mediaId=${targetEpisode.id} at Media3 index $i")

                    storePendingEntryPoint(entryPointContext)

                    cx.aswin.boxlore.core.analytics.AnalyticsHelper
                        .setSeekSource("transition")
                    restorePositionAndSeek(
                        controller,
                        targetEpisode.id,
                        i,
                        PlaybackMediaIdPolicy.parseEntryPointString(entryPointContext),
                        initialPositionMs,
                    )
                    return
                }
            }
            android.util.Log.e("PlaybackRepo", "skipToEpisode: mediaId=${targetEpisode.id} NOT found in Media3!")
        } else {
            android.util.Log.e(
                "PlaybackRepo",
                "skipToEpisode: index $index out of bounds for queue size ${playerStateFlow.value.queue.size}!",
            )
        }
    }

    /**
     * [skipToEpisode] for a player still connecting, as when a link has just opened the app: skips once it
     * answers, to wherever the episode at [index] is by then, since the queue can change meanwhile.
     */
    private fun skipOnceConnected(index: Int, entryPoint: PlaybackEntryPoint, sourceContext: android.os.Bundle?, initialPositionMs: Long?) {
        val episodeId = playerStateFlow.value.queue.getOrNull(index)?.id ?: return
        scope.launch {
            withContext(PlaybackThreadPolicy.mainDispatcher) {
                if (mediaHandle.awaitController() == null) return@withContext
                val indexNow = playerStateFlow.value.queue.indexOfFirst { it.id == episodeId }
                if (indexNow >= 0) skipToEpisode(indexNow, entryPoint, sourceContext, initialPositionMs)
            }
        }
    }

    fun skipToNextEpisode() {
        val currentEpisodeId = playerStateFlow.value.currentEpisode?.id ?: return
        val currentIndex = playerStateFlow.value.queue.indexOfFirst { it.id == currentEpisodeId }
        if (currentIndex != -1 && currentIndex < playerStateFlow.value.queue.size - 1) {
            skipToEpisode(currentIndex + 1)
        }
    }

    fun skipToPreviousEpisode() {
        val currentEpisodeId = playerStateFlow.value.currentEpisode?.id ?: return
        val currentIndex = playerStateFlow.value.queue.indexOfFirst { it.id == currentEpisodeId }
        if (currentIndex > 0) {
            skipToEpisode(currentIndex - 1)
        }
    }
}
