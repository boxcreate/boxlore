package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.network.model.EpisodeItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class QueueManager(private val queueRepository: QueueRepository, private val playbackRepository: PlaybackRepository,) {
    private val TAG = "QueueManager"
    private val scope = CoroutineScope(Dispatchers.Main)

    // NOTE: auto-refill is intentionally NOT handled here. BoxLorePlaybackService owns the
    // single guarded refill path (it works with the UI closed and can't race a second
    // trigger); this class only orchestrates explicit user actions.

    /**
     * Maps the rich "entry_point" string carried in the source bundle back to the coarse
     * [PlaybackEntryPoint] enum, which drives mixtape reset logic. The full string is still
     * forwarded separately as sourceContext so analytics keeps the precise origin (e.g.
     * "episode_info_screen", "home_hero_new_episodes_grid") instead of collapsing to GENERIC.
     */
    private fun resolveEntryPoint(entryPointContext: android.os.Bundle?): PlaybackEntryPoint = PlaybackEntryPointResolve.fromSourceContext(entryPointContext)

    fun playEpisode(
        episode: EpisodeItem,
        podcast: cx.aswin.boxlore.core.model.Podcast?,
        preferredSort: String? = null,
        entryPointContext: android.os.Bundle? = null,
        initialPositionMs: Long? = null,
    ) {
        scope.launch {
            android.util.Log.d(TAG, "playEpisode called: ${episode.title}, sort=$preferredSort")

            if (podcast != null) {
                val effectivePodcast =
                    if (preferredSort != null) {
                        podcast.copy(preferredSort = preferredSort)
                    } else {
                        podcast
                    }
                val entryPoint = resolveEntryPoint(entryPointContext)
                val contextSourceId =
                    entryPointContext?.getString("source_entry_point")
                        ?: entryPointContext?.getString("entry_point")
                        ?: entryPoint.name.lowercase()

                // 1. Clear current queue for a fresh start
                queueRepository.clearQueue()

                // 2. Add selected episode & Persist
                queueRepository.addToQueue(episode, effectivePodcast, contextSourceId = contextSourceId)

                // 3. Start playback IMMEDIATELY with just the current episode
                // The playback service auto-fills more episodes when the queue runs low
                val domainEpisode = episode.toDomain(effectivePodcast).copy(contextSourceId = contextSourceId)
                playbackRepository.playQueue(
                    listOf(domainEpisode),
                    effectivePodcast,
                    0,
                    entryPoint,
                    initialPositionMs,
                    sourceContext = entryPointContext,
                )
            } else {
                android.util.Log.e(TAG, "Podcast is null!")
            }
        }
    }

    fun addToQueue(
        episode: EpisodeItem,
        podcast: cx.aswin.boxlore.core.model.Podcast?,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
    ) {
        android.util.Log.d(
            TAG,
            "addToQueue called: episodeId=${episode.id}, title=${episode.title}, podcast=${podcast?.title}, entryPoint=$entryPoint",
        )
        scope.launch {
            if (podcast != null) {
                // Lore items carry their own contextType so queue-type detection is
                // robust across restarts (see Lore queue independence).
                val contextType = if (entryPoint == PlaybackEntryPoint.LEARN) QueueMath.CONTEXT_TYPE_LORE else "MANUAL"

                // Persist
                queueRepository.addToQueue(episode, podcast, contextType = contextType)

                // Add to Player (carry provenance so the queue sheet can label the row)
                val domainEpisode = episode.toDomain(podcast).copy(contextType = contextType)
                val added = playbackRepository.addToQueue(domainEpisode, podcast, entryPoint)
                android.util.Log.d(TAG, "addToQueue: Complete. added=$added queue size: ${playbackRepository.playerState.value.queue.size}")
                if (added) {
                    cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackQueueModified(
                        action = "add",
                        episodeId = domainEpisode.id,
                        podcastId = podcast.id,
                        queueSize = playbackRepository.playerState.value.queue.size,
                        source = entryPoint.name.lowercase(),
                    )
                }
            } else {
                android.util.Log.e(TAG, "addToQueue: Podcast is null, ignoring!")
            }
        }
    }

    fun addToQueue(
        episode: cx.aswin.boxlore.core.model.Episode,
        podcast: cx.aswin.boxlore.core.model.Podcast?,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
    ) {
        val item = episode.toEpisodeItem(podcast)
        addToQueue(item, podcast, entryPoint)
    }

    /** Plays [episode] from [initialPositionMs], or from its saved place without one; a queue of its show that holds it stays. */
    fun playEpisode(
        episode: cx.aswin.boxlore.core.model.Episode,
        podcast: cx.aswin.boxlore.core.model.Podcast?,
        preferredSort: String? = null,
        entryPointContext: android.os.Bundle? = null,
        initialPositionMs: Long? = null,
    ) {
        val currentQueue = playbackRepository.playerState.value.queue
        val currentPodcast = playbackRepository.playerState.value.currentPodcast
        val entryPoint = resolveEntryPoint(entryPointContext)

        if (episode.id.startsWith("briefing_") && podcast != null) {
            scope.launch {
                android.util.Log.d(TAG, "playEpisode briefing intercepted: ${episode.id}")
                queueRepository.clearQueue()
                queueRepository.replaceQueue(listOf(episode))
                playbackRepository.playQueue(listOf(episode), podcast, 0, entryPoint, initialPositionMs, sourceContext = entryPointContext)
            }
            return
        }

        // Check if we can just skip to the episode in the existing queue
        if (podcast != null && currentPodcast?.id == podcast.id) {
            val index = currentQueue.indexOfFirst { it.id == episode.id }
            if (index != -1) {
                playbackRepository.skipToEpisode(index, entryPoint, sourceContext = entryPointContext, initialPositionMs = initialPositionMs)
                return
            }
        }

        val item = episode.toEpisodeItem(podcast)
        playEpisode(item, podcast, preferredSort, entryPointContext, initialPositionMs)
    }

    fun playEpisodes(
        episodes: List<cx.aswin.boxlore.core.model.Episode>,
        fallbackPodcast: cx.aswin.boxlore.core.model.Podcast,
        startIndex: Int = 0,
    ) {
        scope.launch {
            android.util.Log.d(TAG, "playEpisodes called: count=${episodes.size}, startIndex=$startIndex")
            if (episodes.isNotEmpty()) {
                queueRepository.clearQueue()
                queueRepository.replaceQueue(episodes)
                playbackRepository.playQueue(episodes, fallbackPodcast, startIndex)
            }
        }
    }

    /** Always replaces the old queue with the selected New Episodes list snapshot. */
    fun playContextEpisodes(
        episodes: List<cx.aswin.boxlore.core.model.Episode>,
        fallbackPodcast: cx.aswin.boxlore.core.model.Podcast,
    ) {
        val queue = PlaybackQueueContext.episodes(episodes)
        if (queue.isEmpty()) return
        PlaybackActivationRequest.clear()
        scope.launch {
            queueRepository.replaceQueue(queue)
            val context = android.os.Bundle().apply {
                putString("entry_point", PlaybackQueueContext.NEW_EPISODES)
                putString("source_entry_point", PlaybackQueueContext.NEW_EPISODES)
            }
            playbackRepository.playQueue(queue, fallbackPodcast, sourceContext = context)
        }
    }

    /**
     * Plays a playlist: replaces the queue with its first batch [episodes] (worked out by
     * `PlaylistRepository.nextEpisodes`) tagged as [playlistId]'s, so Smart Queue waits and the
     * service tops the queue up from the playlist when its last episode ends.
     */
    fun playPlaylist(
        playlistId: String,
        episodes: List<cx.aswin.boxlore.core.model.Episode>,
        fallbackPodcast: cx.aswin.boxlore.core.model.Podcast,
    ) {
        val queue = PlaybackQueueContext.playlistEpisodes(episodes, playlistId)
        if (queue.isEmpty()) return
        PlaybackActivationRequest.clear()
        scope.launch {
            queueRepository.replaceQueue(queue)
            val context = android.os.Bundle().apply {
                putString("entry_point", PlaybackQueueContext.PLAYLIST)
                putString("source_entry_point", PlaybackQueueContext.PLAYLIST)
            }
            playbackRepository.playQueue(queue, fallbackPodcast, sourceContext = context)
        }
    }

    /** The queue now, for Undo after a list replaces it; null when nothing is queued or playing. */
    fun upNextSnapshot(): UpNextSnapshot? = UpNextSnapshot.of(playbackRepository.playerState.value)

    /**
     * Undo: puts [snapshot]'s queue back with its episode where it was: playing again when it was
     * playing, otherwise loaded paused, so no audio starts.
     */
    fun restoreUpNext(snapshot: UpNextSnapshot) {
        if (snapshot.episodes.isEmpty()) return
        PlaybackActivationRequest.clear()
        scope.launch {
            queueRepository.replaceQueue(snapshot.episodes)
            if (snapshot.wasPlaying) {
                playbackRepository.playQueue(snapshot.episodes, snapshot.podcast, snapshot.currentIndex, initialPositionMs = snapshot.positionMs)
            } else {
                playbackRepository.queueCoordinator.loadQueuePaused(snapshot.episodes, snapshot.podcast, snapshot.currentIndex, snapshot.positionMs)
            }
        }
    }

    fun dismissSameShowContinuation() {
        playbackRepository.dismissSameShowContinuation()
    }

    fun addSameShowContinuationEpisodes() {
        scope.launch {
            playbackRepository.addSameShowContinuationEpisodes()
        }
    }

    private fun cx.aswin.boxlore.core.model.Episode.toEpisodeItem(podcast: cx.aswin.boxlore.core.model.Podcast?): EpisodeItem = EpisodeItem(
        id = this.id.toLongOrNull() ?: 0L,
        title = this.title,
        description = this.description,
        enclosureUrl = this.audioUrl,
        duration = this.duration,
        datePublished = this.publishedDate,
        image = this.imageUrl,
        feedImage = this.podcastImageUrl ?: podcast?.imageUrl,
        // Podcast 2.0
        chaptersUrl = this.chaptersUrl,
        transcriptUrl = this.transcriptUrl,
        persons =
        this.persons?.map {
            cx.aswin.boxlore.core.network.model
                .PersonItem(name = it.name, role = it.role, img = it.img, href = it.href)
        },
        transcripts =
        this.transcripts?.map {
            cx.aswin.boxlore.core.network.model
                .TranscriptItem(url = it.url, type = it.type)
        },
        episodeType = this.episodeType,
        enclosureType = this.enclosureType,
    )

    /**
     * Canonical conversion: EpisodeItem + Podcast -> Domain Episode
     * Ensures ALL podcast metadata fields are populated.
     */
    private fun EpisodeItem.toDomain(podcast: cx.aswin.boxlore.core.model.Podcast): cx.aswin.boxlore.core.model.Episode {
        val resolvedTranscriptUrl =
            this.transcripts
                ?.firstOrNull {
                    it.type == "application/srt" ||
                        it.type == "text/vtt" ||
                        it.type == "application/x-subrip" ||
                        it.url.contains(".srt", ignoreCase = true) ||
                        it.url.contains(".vtt", ignoreCase = true)
                }?.url
                ?: this.transcriptUrl?.takeIf {
                    it.contains(".srt", ignoreCase = true) ||
                        it.contains(".vtt", ignoreCase = true)
                }
                ?: this.transcriptUrl
                ?: this.transcripts?.firstOrNull()?.url
        return cx.aswin.boxlore.core.model.Episode(
            id = this.id.toString(),
            title = this.title,
            description = this.description ?: "",
            audioUrl = this.enclosureUrl ?: "",
            imageUrl = (this.image?.takeIf { it.isNotBlank() } ?: this.feedImage?.takeIf { it.isNotBlank() }) ?: podcast.imageUrl,
            podcastImageUrl = this.feedImage?.takeIf { it.isNotBlank() } ?: podcast.imageUrl,
            podcastTitle = podcast.title,
            podcastId = podcast.id,
            podcastGenre = podcast.genre,
            podcastArtist = podcast.artist,
            duration = this.duration ?: 0,
            publishedDate = this.datePublished ?: 0L,
            // Podcast 2.0
            chaptersUrl = this.chaptersUrl,
            transcriptUrl = resolvedTranscriptUrl,
            persons =
            this.persons?.map {
                cx.aswin.boxlore.core.model.Person(
                    name = it.name,
                    role = it.role,
                    img = it.img,
                    href = it.href,
                )
            },
            transcripts =
            this.transcripts?.map {
                cx.aswin.boxlore.core.model
                    .Transcript(url = it.url, type = it.type)
            },
            episodeType = this.episodeType,
            enclosureType = this.enclosureType,
        )
    }
}
