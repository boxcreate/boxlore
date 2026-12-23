package cx.aswin.boxlore.core.playback

import android.content.SharedPreferences
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cx.aswin.boxlore.core.model.Episode
import cx.aswin.boxlore.core.model.PlaybackEntryPoint
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.playback.PlayerState
import cx.aswin.boxlore.core.playback.QueueMath
import cx.aswin.boxlore.core.playback.QueueRepository
import cx.aswin.boxlore.core.playback.QueueSkipMemory
import cx.aswin.boxlore.core.ranking.CandidateSource
import cx.aswin.boxlore.core.ranking.FeedbackTarget
import cx.aswin.boxlore.core.ranking.RankingAction
import cx.aswin.boxlore.core.ranking.RankingFeedbackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Queue play / mutate / reconcile APIs for [cx.aswin.boxlore.core.playback.PlaybackRepository].
 */
@Suppress("LongParameterList")
internal class PlaybackQueueCoordinator(
    private val scope: CoroutineScope,
    private val playerStateFlow: MutableStateFlow<PlayerState>,
    private val mediaHandle: PlaybackMediaControllerHandle,
    private val queueRepository: QueueRepository,
    private val rankingFeedbackRepository: RankingFeedbackRepository,
    private val queueSkipMemory: QueueSkipMemory,
    private val prefs: SharedPreferences,
    private val playerDismissedKey: String,
    private val queueMaxSize: Int,
    private val checkSavedProgress: suspend (String?, Long?, PlaybackEntryPoint, android.os.Bundle?) -> Pair<Long, Boolean>,
    private val onPlaybackStarted: () -> Unit,
    private val storePendingEntryPoint: (android.os.Bundle?) -> Unit,
    private val ensureCurrentHistoryRow: suspend () -> Unit,
    private val stopProgressTicker: () -> Unit,
    /** Called whenever a queue starts from a listener action, so stream-failure counting starts fresh. */
    private val onQueueStarted: () -> Unit = {},
    /** Every stored ID of an episode ([QueueAliasPolicy]); just the ID when it has no other. */
    private val episodeAliases: suspend (String) -> List<String> = { listOf(it) },
    /** IDs whose episode's completed download is held by another of its IDs, mapped to that ID. */
    private val downloadHolders: suspend (List<String>) -> Map<String, String> = { emptyMap() },
) {
    private val castQueueSnapshotPolicy = CastQueueSnapshotPolicy()

    /** Saved-queue episodes kept while casting that the Cast queue left out; they go back into the phone's player. */
    private val castSkippedIds = mutableSetOf<String>()
    private var castQueueRecheckJob: Job? = null

    suspend fun syncQueueToDb() {
        try {
            val currentQueue = playerStateFlow.value.queue
            queueRepository.replaceQueue(currentQueue)
            android.util.Log.d("PlaybackRepo", "syncQueueToDb: Synced ${currentQueue.size} items to DB")
        } catch (e: Exception) {
            android.util.Log.e("PlaybackRepo", "syncQueueToDb: Failed", e)
        }
    }

    fun applyRemoteQueueToPlayer(newQueue: List<Episode>) {
        val currentIds = playerStateFlow.value.queue.map { it.id }
        val newIds = newQueue.map { it.id }
        if (currentIds == newIds) return
        val currentEpisode = playerStateFlow.value.currentEpisode
        val finalQueue = if (currentEpisode != null && newQueue.none { it.id == currentEpisode.id }) {
            listOf(currentEpisode) + newQueue
        } else {
            newQueue
        }
        playerStateFlow.value = playerStateFlow.value.copy(queue = finalQueue)
    }

    /**
     * Rebuilds PlayerState.queue from the controller's playlist when the two diverge —
     * e.g. after the playback service auto-refilled the queue or Android Auto appended
     * items directly to the player. Episode metadata is resolved from the in-memory
     * queue first, then the persisted queue rows (which carry contextType/source for
     * the queue-sheet labels), then the MediaItem itself as a last resort.
     */
    fun reconcileQueueWithController() {
        val controller = mediaHandle.controller ?: return
        if (controller.mediaItemCount == 0) return

        removeDuplicateUpcomingItems(controller)
        val orderedIds = controller.upcomingEpisodeIds()
        if (orderedIds == playerStateFlow.value.queue.map { it.id }) return

        scope.launch {
            reconcileQueueSnapshot(orderedIds)
        }
    }

    fun removeDuplicateUpcomingItems(controller: Player) {
        val seenIds = mutableSetOf<String>()
        val duplicateIndices = mutableListOf<Int>()
        for (index in controller.currentMediaItemIndex.coerceAtLeast(0) until controller.mediaItemCount) {
            val id = QueueMath.stripMediaIdPrefixes(controller.getMediaItemAt(index).mediaId)
            if (!seenIds.add(id)) duplicateIndices += index
        }
        if (duplicateIndices.isEmpty()) return

        android.util.Log.w(
            "PlaybackRepo",
            "reconcileQueueWithController: Removing ${duplicateIndices.size} duplicate media items",
        )
        duplicateIndices.asReversed().forEach(controller::removeMediaItem)
    }

    private fun Player.upcomingEpisodeIds(): List<String> {
        val start = currentMediaItemIndex.coerceAtLeast(0)
        return (start until mediaItemCount).map { index ->
            QueueMath.stripMediaIdPrefixes(getMediaItemAt(index).mediaId)
        }
    }

    suspend fun reconcileQueueSnapshot(orderedIds: List<String>) {
        var dbItems = loadPersistedQueueById()

        // The service persists refill rows just before appending to the player; give
        // a slow write one retry before falling back to bare MediaItem metadata.
        val knownNow = playerStateFlow.value.queue.associateBy { it.id }
        if (orderedIds.any { it !in knownNow && it !in dbItems }) {
            kotlinx.coroutines.delay(400)
            dbItems = loadPersistedQueueById(dbItems)
        }

        // Re-read the controller: the playlist may have changed again meanwhile.
        val controllerNow = mediaHandle.controller ?: return
        if (controllerNow.mediaItemCount == 0) return
        val startNow = controllerNow.currentMediaItemIndex.coerceAtLeast(0)
        val idsNow = controllerNow.upcomingEpisodeIds()
        val latestQueue = playerStateFlow.value.queue
        if (idsNow == latestQueue.map { it.id }) return
        val skipped = castSkipped(controllerNow, latestQueue, idsNow) ?: return
        val localIds = latestQueue.map(Episode::id) - skipped.mapTo(HashSet(), Episode::id)
        if (idsNow == localIds) return
        if (
            castQueueSnapshotPolicy.shouldPreserveLocalQueue(
                remoteIds = idsNow,
                localIds = localIds,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
        ) {
            android.util.Log.d(
                "PlaybackRepo",
                "Ignoring partial Cast queue snapshot (${idsNow.size}/${latestQueue.size}) while receiver connects",
            )
            if (castQueueRecheckJob?.isActive != true) {
                castQueueRecheckJob =
                    scope.launch {
                        delay(CastQueueSnapshotPolicy.STABILITY_WINDOW_MS)
                        reconcileQueueSnapshot(idsNow)
                    }
            }
            return
        }

        val known = latestQueue.associateBy { it.id }
        val fromPlayer =
            idsNow
                .mapIndexedNotNull { offset, id ->
                    val currentEpisode = known[id]
                    val persistedEpisode = dbItems[id]
                    when {
                        currentEpisode != null -> currentEpisode
                        persistedEpisode != null -> persistedEpisode
                        else -> ReconciledQueueEpisode.fromMediaItem(controllerNow.getMediaItemAt(startNow + offset), id)
                    }
                }.distinctBy { it.id }
        val newQueue = CastSkippedEpisodes.withSkipped(fromPlayer, latestQueue, skipped)
        android.util.Log.d("PlaybackRepo", "reconcileQueueWithController: ${latestQueue.size} -> ${newQueue.size} items")
        playerStateFlow.value = playerStateFlow.value.copy(queue = newQueue)
        syncQueueToDb()
    }

    /**
     * While casting: the saved-queue episodes the Cast queue leaves out because no receiver can fetch
     * them, which stay saved and are remembered. On the phone: none, or null when this put remembered
     * ones back into the player, which the next reconcile then sees.
     */
    private suspend fun castSkipped(controller: Player, latestQueue: List<Episode>, idsNow: List<String>): List<Episode>? {
        if (!CastSkippedEpisodes.isCasting(controller)) return if (restoreCastSkipped(controller, latestQueue)) null else emptyList()
        return CastSkippedEpisodes.skipped(latestQueue, idsNow).also { skipped -> castSkippedIds += skipped.map(Episode::id) }
    }

    /** Puts the episodes the Cast queue left out back into the phone's player; true when it changed the player. */
    private suspend fun restoreCastSkipped(controller: Player, latestQueue: List<Episode>): Boolean {
        if (castSkippedIds.isEmpty()) return false
        val playerIds = (0 until controller.mediaItemCount).map { QueueMath.stripMediaIdPrefixes(controller.getMediaItemAt(it).mediaId) }
        val missing = castSkippedIds.filterTo(HashSet()) { it !in playerIds }
        castSkippedIds.clear()
        val plan = CastSkippedEpisodes.insertions(latestQueue, playerIds, controller.currentMediaItemIndex, missing)
        if (plan.isEmpty()) return false
        val episodes = plan.map { it.second }
        val podcast = playerStateFlow.value.currentPodcast ?: Podcast(id = "", title = "", artist = "", imageUrl = "")
        val items = buildMediaItems(episodes, podcast, null, downloadHolders(episodes.map(Episode::id)))
        plan.zip(items).forEach { (step, item) -> controller.addMediaItem(step.first, item) }
        return true
    }

    suspend fun loadPersistedQueueById(fallback: Map<String, Episode> = emptyMap()): Map<String, Episode> =
        try {
            queueRepository.getQueueEpisodeSnapshot().associateBy { it.id }
        } catch (exception: kotlinx.coroutines.CancellationException) {
            throw exception
        } catch (exception: Exception) {
            android.util.Log.w("PlaybackRepo", "Unable to read persisted queue snapshot", exception)
            fallback
        }

    /**
     * Media items for [episodes]. [cacheIds] maps an episode ID to the ID whose downloaded bytes
     * play it ([downloadHolders]); an episode not in it plays from its own cache key, as before.
     */
    fun buildMediaItems(
        episodes: List<Episode>,
        podcast: Podcast,
        entryPointContext: android.os.Bundle?,
        cacheIds: Map<String, String> = emptyMap(),
    ): List<MediaItem> {
        val entryPoint = PlaybackMediaIdPolicy.parseEntryPointString(entryPointContext)
        val isLearn = PlaybackMediaIdPolicy.isLearnEntryPoint(entryPoint)
        return episodes.map { episode ->
            val resolvedUrl = PlaybackArtworkResolver.resolveEpisodeImageUrl(episode, podcast)
            Log.d(
                "PlaybackRepo",
                "playQueue: epId=${episode.id}, title='${episode.title}', resolvedImageUrl='$resolvedUrl', isLearn=$isLearn",
            )
            val metadata =
                androidx.media3.common.MediaMetadata
                    .Builder()
                    .setTitle(episode.title)
                    .setArtist(episode.podcastTitle ?: podcast.title)
                    .setArtworkUri(PlaybackUris.parseOrNull(resolvedUrl))
                    .setDisplayTitle(episode.title)
                    .setSubtitle(episode.podcastTitle ?: podcast.title)
                    .setGenre(episode.podcastGenre ?: podcast.genre)
                    .setExtras(PlaybackArtworkMetadata.extras(episode, podcast, PlaybackQueueContext.extras(episode, entryPointContext)))
                    .build()

            val mediaId = PlaybackMediaIdPolicy.encodeMediaId(episode.id, isLearn)
            MediaItem
                .Builder()
                .setUri(episode.audioUrl)
                .setMimeType(episode.enclosureType)
                .setMediaMetadata(metadata)
                .setMediaId(mediaId)
                .setCustomCacheKey(
                    PlaybackMediaIdPolicy.customCacheKey(cacheIds[episode.id] ?: episode.id, episode.audioUrl),
                ).build()
        }
    }

    /**
     * Starts a new queue of [episodes] under [podcast]. Episodes without a show of their own take
     * [podcast]'s, in the saved queue too ([QueueShowPolicy.withShow]); episodes of another show keep
     * theirs.
     */
    suspend fun playQueue(
        episodes: List<Episode>,
        podcast: Podcast,
        startIndex: Int = 0,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
        initialPositionMs: Long? = null,
        sourceContext: android.os.Bundle? = null,
    ) = startQueue(episodes, podcast, startIndex, entryPoint, initialPositionMs, sourceContext, QueueStart.NEW)

    /** [playQueue] loaded paused at [initialPositionMs] (Undo of a paused queue): no audio, no play start. */
    suspend fun loadQueuePaused(episodes: List<Episode>, podcast: Podcast, startIndex: Int, initialPositionMs: Long) =
        startQueue(episodes, podcast, startIndex, PlaybackEntryPoint.GENERIC, initialPositionMs, null, QueueStart.NEW_PAUSED)

    /**
     * Reloads the current queue's [episodes] from [startIndex]. Their shows stay as queued: [podcast]
     * is the start episode's show and never relabels the others.
     */
    suspend fun replayQueue(
        episodes: List<Episode>,
        podcast: Podcast,
        startIndex: Int = 0,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
        initialPositionMs: Long? = null,
        sourceContext: android.os.Bundle? = null,
    ) = startQueue(episodes, podcast, startIndex, entryPoint, initialPositionMs, sourceContext, QueueStart.RELOAD)

    /** How [startQueue] loads: a new queue gives show-less episodes the given show; [NEW_PAUSED] loads without playing. */
    private enum class QueueStart(val isNewQueue: Boolean, val startPaused: Boolean) {
        NEW(isNewQueue = true, startPaused = false),
        NEW_PAUSED(isNewQueue = true, startPaused = true),
        RELOAD(isNewQueue = false, startPaused = false),
    }

    /** Loads [episodes] into the player and the queue as [start] says. */
    private suspend fun startQueue(
        episodes: List<Episode>,
        podcast: Podcast,
        startIndex: Int,
        entryPoint: PlaybackEntryPoint,
        initialPositionMs: Long?,
        sourceContext: android.os.Bundle?,
        start: QueueStart,
    ) {
        val (isNewQueue, startPaused) = start.isNewQueue to start.startPaused
        Log.d("PlaybackRepo", "playQueue() called: count=${episodes.size}, start=$startIndex, podcastGenre='${podcast.genre}'")
        // Every listener-started queue (play, play episode, play from queue, skip to an episode) lands here.
        onQueueStarted()
        val requestedStartId = episodes.getOrNull(startIndex)?.id
        val uniqueEpisodes = episodes.distinctBy { it.id }
        val uniqueStartIndex =
            requestedStartId
                ?.let { id -> uniqueEpisodes.indexOfFirst { it.id == id } }
                ?.takeIf { it >= 0 }
                ?: 0
        if (uniqueEpisodes.size != episodes.size) {
            Log.w(
                "PlaybackRepo",
                "playQueue: Removed ${episodes.size - uniqueEpisodes.size} duplicate episode IDs",
            )
        }

        prefs.edit().putBoolean(playerDismissedKey, false).apply()

        mediaHandle.awaitController() ?: return

        // A rich source bundle (e.g. "episode_info_screen", "home_hero_*") always wins.
        // Otherwise fall back to a bundle derived from the coarse enum. Note the key must
        // be "entry_point" — the playback service only reads that key.
        val entryPointContext =
            sourceContext?.takeIf { it.getString("entry_point") != null }
                ?: if (entryPoint != PlaybackEntryPoint.GENERIC) {
                    android.os.Bundle().apply {
                        putString("entry_point", entryPoint.name.lowercase())
                    }
                } else {
                    null
                }
        val episodesWithSource =
            enrichWithContextSourceId(uniqueEpisodes, entryPoint, sourceContext)
                .let { list -> if (isNewQueue) list.map { QueueShowPolicy.withShow(it, podcast) } else list }
        val mediaItems =
            buildMediaItems(episodesWithSource, podcast, entryPointContext, downloadHolders(episodesWithSource.map { it.id }))

        val startEpisodeId = episodesWithSource.getOrNull(uniqueStartIndex)?.id
        val (startPosMs, initialLikeState) = checkSavedProgress(startEpisodeId, initialPositionMs, entryPoint, entryPointContext)
        val currentEp = episodesWithSource.getOrNull(uniqueStartIndex)

        // MediaController only accepts calls on the main thread, whichever dispatcher the caller is on.
        val started =
            withContext(PlaybackThreadPolicy.mainDispatcher) {
                val controller = mediaHandle.controller ?: return@withContext false
                // While casting, an episode no receiver can fetch can't start: the Cast queue plays on, untouched.
                if (!CastSkippedEpisodes.canStart(controller, mediaItems.getOrNull(uniqueStartIndex))) return@withContext false
                if (currentEp != null) {
                    val speed = controller.playbackParameters.speed
                    publishQueueStart(startPaused) { QueueStartState.optimistic(it, currentEp, podcast, startPosMs, episodesWithSource, initialLikeState, speed) }
                }
                QueueStartState.markStartSignals(startEpisodeId, startPosMs, initialPositionMs)
                QueueStartState.load(controller, mediaItems, uniqueStartIndex, startPosMs, startPaused) { storePendingEntryPoint(entryPointContext) }
                true
            }
        if (!started) return
        syncQueueToDb()
        ensureCurrentHistoryRow()
    }

    /** [publishOptimisticStart], or for a paused load ([startPaused]) the queue shown paused, with no play start. */
    private fun publishQueueStart(startPaused: Boolean, started: (PlayerState) -> PlayerState) {
        if (startPaused) playerStateFlow.value = started(playerStateFlow.value).copy(isPlaying = false) else publishOptimisticStart(started)
    }

    /**
     * Publishes [started] ahead of the real MediaController callback. Because isPlaying flips to true
     * here, the onIsPlayingChanged edge-trigger won't see a false->true transition, so the start is signalled explicitly.
     */
    private fun publishOptimisticStart(started: (PlayerState) -> PlayerState) {
        val wasPlaying = playerStateFlow.value.isPlaying
        playerStateFlow.value = started(playerStateFlow.value)
        if (!wasPlaying) onPlaybackStarted()
    }

    private fun enrichWithContextSourceId(
        episodes: List<Episode>,
        entryPoint: PlaybackEntryPoint,
        sourceContext: android.os.Bundle?,
    ): List<Episode> {
        val entryPointFallback =
            if (entryPoint != PlaybackEntryPoint.GENERIC) {
                entryPoint.name.lowercase()
            } else {
                null
            }
        val sourceId =
            sourceContext?.getString("source_entry_point")
                ?: sourceContext?.getString("entry_point")
                ?: entryPointFallback
                ?: return episodes
        return episodes.map { ep ->
            if (ep.contextSourceId == null) {
                ep.copy(contextSourceId = sourceId)
            } else {
                ep
            }
        }
    }

    /**
     * Appends [episode] to the queue under its own show, else [podcast]'s; false when it is already
     * queued under any of its IDs, the queue is full or no controller connects.
     */
    suspend fun addToQueue(
        episode: Episode,
        podcast: Podcast,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
    ): Boolean {
        Log.d("PlaybackRepo", "addToQueue called: episodeId=${episode.id}, title=${episode.title}, entryPoint=$entryPoint")

        // Prevent duplicates in the active queue, by any stored ID of the episode
        val aliases = episodeAliases(episode.id).toSet()
        if (playerStateFlow.value.queue.any { it.id in aliases }) {
            Log.w("PlaybackRepo", "addToQueue: Episode ${episode.title} already in active queue (ID match). Skipping.")
            return false
        }

        // ID-based dedup is sufficient — title matching is too fragile
        // (podcasts reuse titles like "Bonus Episode", "Q&A", etc.)

        // Enforce queue size cap
        if (playerStateFlow.value.queue.size >= queueMaxSize) {
            Log.w("PlaybackRepo", "addToQueue: Queue at max capacity ($queueMaxSize). Skipping.")
            return false
        }

        mediaHandle.awaitController()

        mediaHandle.controller?.let { controller ->
            Log.d("PlaybackRepo", "addToQueue: mediaHandle.controller ready, mediaItemCount=${controller.mediaItemCount}")
            val resolvedUrl = PlaybackArtworkResolver.resolveEpisodeImageUrl(episode, podcast)
            Log.d("PlaybackRepo", "addToQueue: epId=${episode.id}, resolvedImageUrl='$resolvedUrl'")
            val metadata =
                androidx.media3.common.MediaMetadata
                    .Builder()
                    .setTitle(episode.title)
                    .setArtist(podcast.title)
                    .setArtworkUri(PlaybackUris.parseOrNull(resolvedUrl))
                    .setDisplayTitle(episode.title)
                    .setSubtitle(podcast.title)
                    .setGenre(episode.podcastGenre ?: podcast.genre)
                    .setExtras(PlaybackArtworkMetadata.extras(episode, podcast))
                    .build()

            val isLearn = PlaybackMediaIdPolicy.isLearnEntryPoint(entryPoint)
            val mediaId = PlaybackMediaIdPolicy.encodeMediaId(episode.id, isLearn)
            val cacheId = downloadHolders(listOf(episode.id))[episode.id] ?: episode.id
            val mediaItem =
                MediaItem
                    .Builder()
                    .setUri(episode.audioUrl)
                    .setMimeType(episode.enclosureType)
                    .setMediaMetadata(metadata)
                    .setMediaId(mediaId)
                    .setCustomCacheKey(
                        PlaybackMediaIdPolicy.customCacheKey(cacheId, episode.audioUrl),
                    ) // Match DownloadRequest custom key
                    .build()

            // Smart Queue's picks stay last, so an added episode never waits behind them or splits a story they run through.
            val currentQueue = playerStateFlow.value.queue
            val insertAt = QueueMath.handAddedIndex(currentQueue, playerStateFlow.value.currentEpisode?.id)
            controller.addQueuedMediaItem(mediaItem, currentQueue, insertAt)
            Log.d("PlaybackRepo", "addToQueue: Added to Media3, new mediaItemCount=${controller.mediaItemCount}")

            // Update local state; the entry keeps its own show for when it becomes current
            val newQueue = currentQueue.toMutableList().apply { add(insertAt, QueueShowPolicy.withShow(episode, podcast)) }
            playerStateFlow.value = playerStateFlow.value.copy(queue = newQueue)
            Log.d("PlaybackRepo", "addToQueue: Updated local state, queue size=${playerStateFlow.value.queue.size}")
            syncQueueToDb()
            rankingFeedbackRepository.recordAction(
                target =
                    FeedbackTarget(
                        episodeId = episode.id,
                        podcastId = podcast.id,
                        genre = episode.podcastGenre ?: podcast.genre,
                        source =
                            if (entryPoint == PlaybackEntryPoint.LEARN) {
                                CandidateSource.CURATED_INTENT
                            } else {
                                null
                            },
                    ),
                action = RankingAction.EXPLICIT_QUEUE,
            )
            return true
        } ?: Log.e("PlaybackRepo", "addToQueue: mediaHandle.controller still NULL after await!")
        return false
    }

    /**
     * Puts [episode] right after the current item under its own show, else [podcast]'s; an episode
     * already queued under any of its IDs moves there instead.
     */
    suspend fun addToQueueNext(
        episode: Episode,
        podcast: Podcast,
    ) {
        mediaHandle.awaitController()

        mediaHandle.controller?.let { controller ->
            val currentId = playerStateFlow.value.currentEpisode?.id
            val aliases = episodeAliases(episode.id)
            if (currentId != null && currentId in aliases) return
            val mediaIds = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
            // An episode already queued under another of its IDs is moved, never added twice.
            val existingIndex = QueueAliasPolicy.indexOfAny(mediaIds, aliases)
            val queued = playerStateFlow.value.queue.firstOrNull { it.id in aliases && it.id != episode.id }
            if (existingIndex >= 0) {
                // Already queued: move it up instead of adding a duplicate (lists key rows by id).
                val currentIndex = controller.currentMediaItemIndex
                if (existingIndex != currentIndex) {
                    controller.moveMediaItem(existingIndex, QueueMath.playNextTargetIndex(existingIndex, currentIndex))
                }
            } else {
                val resolvedUrl = PlaybackArtworkResolver.resolveEpisodeImageUrl(episode, podcast)
                Log.d("PlaybackRepo", "addToQueueNext: epId=${episode.id}, resolvedImageUrl='$resolvedUrl'")
                val metadata =
                    androidx.media3.common.MediaMetadata
                        .Builder()
                        .setTitle(episode.title)
                        .setArtist(podcast.title)
                        .setArtworkUri(PlaybackUris.parseOrNull(resolvedUrl))
                        .setDisplayTitle(episode.title)
                        .setSubtitle(podcast.title)
                        .setGenre(episode.podcastGenre ?: podcast.genre)
                        .setExtras(PlaybackArtworkMetadata.extras(episode, podcast))
                        .build()

                val cacheId = downloadHolders(listOf(episode.id))[episode.id] ?: episode.id
                val mediaItem =
                    MediaItem
                        .Builder()
                        .setUri(episode.audioUrl)
                        .setMimeType(episode.enclosureType)
                        .setMediaMetadata(metadata)
                        .setMediaId(episode.id)
                        .setCustomCacheKey(
                            PlaybackMediaIdPolicy.customCacheKey(cacheId, episode.audioUrl),
                        ) // Match DownloadRequest custom key
                        .build()

                // Insert after the current item; an empty player gets it at index 0.
                val insertIndex = if (controller.mediaItemCount > 0) controller.currentMediaItemIndex + 1 else 0
                controller.addMediaItem(insertIndex, mediaItem)
            }

            // A new entry keeps its own show for when it becomes current.
            val entry = queued ?: QueueShowPolicy.withShow(episode, podcast)
            val newQueue = QueueMath.placeNext(playerStateFlow.value.queue, currentId, entry) { it.id }
            playerStateFlow.value = playerStateFlow.value.copy(queue = newQueue)
            syncQueueToDb()
        }
    }

    /**
     * Inserts same-show continuation [episodes] after the current item, tagged with [podcast]'s show
     * and as Smart Queue fill; skips episodes queued under any of their IDs and stops at the queue cap.
     */
    suspend fun addEpisodesAfterCurrent(
        episodes: List<Episode>,
        podcast: Podcast,
    ): Boolean {
        if (episodes.isEmpty()) return false

        val currentQueue = playerStateFlow.value.queue
        val playingId = playerStateFlow.value.currentEpisode?.id
        val existingIds = currentQueue.map { it.id }.toSet()

        val uniqueCandidates =
            episodes
                .distinctBy { it.id }
                // Every stored ID of the candidate's episode, itself included, must be new to the queue.
                .filter { candidate -> episodeAliases(candidate.id).none { it == playingId || it in existingIds } }
        if (uniqueCandidates.isEmpty()) return false

        val spaceLeft = (queueMaxSize - currentQueue.size).coerceAtLeast(0)
        val episodesToAdd = uniqueCandidates.take(spaceLeft)
        if (episodesToAdd.isEmpty()) return false

        val taggedEpisodes =
            episodesToAdd.map { ep ->
                QueueShowPolicy.withShow(ep, podcast).copy(
                    contextType = "AUTO_FILL",
                    contextSourceId = SmartQueueEngine.SOURCE_SAME_PODCAST,
                )
            }

        mediaHandle.awaitController()

        val controller = mediaHandle.controller
        if (controller == null) {
            Log.w("PlaybackRepo", "addEpisodesAfterCurrent: mediaHandle.controller NULL after await!")
            return false
        }

        val cacheIds = downloadHolders(taggedEpisodes.map { it.id })
        val mediaItems =
            taggedEpisodes.map { ep ->
                val resolvedUrl = PlaybackArtworkResolver.resolveEpisodeImageUrl(ep, podcast)
                val metadata =
                    androidx.media3.common.MediaMetadata
                        .Builder()
                        .setTitle(ep.title)
                        .setArtist(podcast.title)
                        .setArtworkUri(PlaybackUris.parseOrNull(resolvedUrl))
                        .setDisplayTitle(ep.title)
                        .setSubtitle(podcast.title)
                        .setGenre(ep.podcastGenre ?: podcast.genre)
                        .setExtras(PlaybackArtworkMetadata.extras(ep, podcast))
                        .build()

                MediaItem
                    .Builder()
                    .setUri(ep.audioUrl)
                    .setMimeType(ep.enclosureType)
                    .setMediaMetadata(metadata)
                    .setMediaId(ep.id)
                    .setCustomCacheKey(
                        PlaybackMediaIdPolicy.customCacheKey(cacheIds[ep.id] ?: ep.id, ep.audioUrl),
                    ).build()
            }

        val insertIndex =
            if (controller.mediaItemCount > 0) {
                (controller.currentMediaItemIndex + 1).coerceIn(0, controller.mediaItemCount)
            } else {
                0
            }
        controller.addMediaItems(insertIndex, mediaItems)

        val newQueue =
            if (currentQueue.isNotEmpty()) {
                val mutable = currentQueue.toMutableList()
                val currentIndex =
                    if (playingId != null) mutable.indexOfFirst { it.id == playingId } else -1
                val targetIndex = if (currentIndex != -1) currentIndex + 1 else 1.coerceAtMost(mutable.size)
                mutable.addAll(targetIndex, taggedEpisodes)
                mutable.toList()
            } else {
                listOfNotNull(playerStateFlow.value.currentEpisode) + taggedEpisodes
            }

        playerStateFlow.value = playerStateFlow.value.copy(queue = newQueue)
        syncQueueToDb()
        return true
    }

    /**
     * Removes an episode from the queue (Media3 + in-memory + DB).
     *
     * Snapshot of a removed queue item is returned so the UI can offer Undo and so the
     * skip signal (analytics + skip memory) can be deferred until the undo window lapses.
     *
     * @param deferSkipSignal when true, the AUTO_FILL rejection signal is NOT recorded
     *   here — the caller must invoke [confirmQueueRemoval] once the undo window lapses
     *   (or [undoQueueRemoval] if the user undoes), so an undone remove doesn't count
     *   as a rejection.
     * @return removal info for undo, or null if the episode wasn't in the queue.
     */
    suspend fun removeFromQueue(
        episodeId: String,
        deferSkipSignal: Boolean = false,
    ): RemovedQueueItem? {
        mediaHandle.awaitController()

        val queueItem =
            try {
                queueRepository.getQueueItemByEpisodeId(episodeId)
            } catch (e: Exception) {
                null
            }

        val currentQueue = playerStateFlow.value.queue
        val queueIndex = currentQueue.indexOfFirst { it.id == episodeId }

        var mediaIndex = -1
        mediaHandle.controller?.let { controller ->
            val mediaIds = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
            mediaIndex = QueueMath.mediaIndexOfEpisode(mediaIds, episodeId)
        }

        val removedInfo =
            if (queueIndex != -1) {
                val episode = currentQueue[queueIndex]
                RemovedQueueItem(
                    episode =
                        episode.copy(
                            contextType = queueItem?.contextType ?: episode.contextType,
                            contextSourceId = queueItem?.contextSourceId ?: episode.contextSourceId,
                        ),
                    queueIndex = queueIndex,
                    mediaIndex = mediaIndex,
                    contextType = queueItem?.contextType ?: episode.contextType,
                    contextSourceId = queueItem?.contextSourceId ?: episode.contextSourceId,
                )
            } else {
                null
            }

        if (!deferSkipSignal && removedInfo != null) {
            confirmQueueRemoval(removedInfo)
        }

        var removedFromController = false
        mediaHandle.controller?.let { controller ->
            if (mediaIndex != -1) {
                controller.removeMediaItem(mediaIndex)
                removedFromController = true
            }
            // The same episode queued under another of its IDs leaves too (never the playing item).
            val remaining = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
            QueueAliasPolicy
                .otherAliasIndices(remaining, episodeAliases(episodeId), episodeId, controller.currentMediaItemIndex)
                .forEach(controller::removeMediaItem)
        }

        // Always update local state and sync to DB, even if the item wasn't in Media3 playlist
        val existsInLocalQueue = currentQueue.any { it.id == episodeId }

        if (existsInLocalQueue || !removedFromController) {
            val playingId = playerStateFlow.value.currentEpisode?.id
            val newQueue = QueueAliasPolicy.withoutEpisode(currentQueue, episodeId, episodeAliases(episodeId), playingId) { it.id }
            playerStateFlow.value = playerStateFlow.value.copy(queue = newQueue)
            // The playing item stays in Room too, as it stays in the player and the in-memory queue.
            queueRepository.removeFromQueue(episodeId, playingId = playingId)
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackQueueModified(
                action = "remove",
                episodeId = episodeId,
                podcastId = removedInfo?.episode?.podcastId,
                queueSize = newQueue.size,
            )
        }
        return removedInfo
    }

    /**
     * Records the rejection signal for a removed AUTO_FILL item: PostHog analytics plus
     * local skip memory (so the SmartQueueEngine stops re-suggesting it and can
     * down-rank the podcast). Called immediately on remove, or after the undo window.
     */
    fun confirmQueueRemoval(removed: RemovedQueueItem) {
        if (removed.contextType != "AUTO_FILL") return
        try {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackSmartQueueEpisodeSkipped(
                episodeId = removed.episode.id,
                recommendationSource = removed.contextSourceId ?: "unknown",
                positionInQueue = removed.mediaIndex,
            )
            queueSkipMemory.recordSkip(
                episodeId = removed.episode.id,
                podcastId = removed.episode.podcastId,
                source = removed.contextSourceId,
            )
            scope.launch {
                rankingFeedbackRepository.recordAction(
                    target =
                        FeedbackTarget(
                            episodeId = removed.episode.id,
                            podcastId = removed.episode.podcastId.orEmpty(),
                            genre = removed.episode.podcastGenre,
                            source = CandidateSource.SERVER_RECOMMENDATION,
                        ),
                    action = RankingAction.REMOVE_AUTOFILLED,
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("PlaybackRepo", "Failed to record queue removal signal for ${removed.episode.id}", e)
        }
    }

    /** Re-inserts a removed episode at its original position (Media3 + state + DB). */
    suspend fun undoQueueRemoval(removed: RemovedQueueItem) {
        val episode = removed.episode
        if (playerStateFlow.value.queue.any { it.id == episode.id }) return
        mediaHandle.awaitController()
        val controller = mediaHandle.controller ?: return

        val isLore = removed.contextType == QueueMath.CONTEXT_TYPE_LORE
        val mediaId = PlaybackMediaIdPolicy.encodeMediaId(episode.id, isLore)
        val resolvedUrl =
            PlaybackArtworkResolver
                .resolveEpisodeImageUrl(
                    episodeImageUrl = episode.imageUrl,
                    episodePodcastImageUrl = episode.podcastImageUrl,
                    podcastImageUrl = null,
                ).orEmpty()
        val metadata =
            androidx.media3.common.MediaMetadata
                .Builder()
                .setTitle(episode.title)
                .setArtist(episode.podcastTitle ?: "")
                .setArtworkUri(PlaybackUris.parseOrNull(resolvedUrl))
                .setDisplayTitle(episode.title)
                .setSubtitle(episode.podcastTitle ?: "")
                .setGenre(episode.podcastGenre ?: "Podcast")
                .setExtras(PlaybackArtworkMetadata.extras(episode, null))
                .build()
        val mediaItem =
            MediaItem
                .Builder()
                .setUri(episode.audioUrl)
                .setMimeType(episode.enclosureType)
                .setMediaMetadata(metadata)
                .setMediaId(mediaId)
                .setCustomCacheKey(
                    PlaybackMediaIdPolicy.customCacheKey(
                        downloadHolders(listOf(episode.id))[episode.id] ?: episode.id,
                        episode.audioUrl,
                    ),
                ).build()

        val insertMediaIndex =
            removed.mediaIndex
                .takeIf { it in 0..controller.mediaItemCount }
                ?: controller.mediaItemCount
        controller.addMediaItem(insertMediaIndex, mediaItem)

        val currentQueue = playerStateFlow.value.queue.toMutableList()
        val insertQueueIndex = removed.queueIndex.coerceIn(0, currentQueue.size)
        currentQueue.add(insertQueueIndex, episode)
        playerStateFlow.value = playerStateFlow.value.copy(queue = currentQueue.toList())
        syncQueueToDb()
        // Compensating add: remove analytics already fired; undo must emit the inverse.
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackQueueModified(
            action = "add",
            episodeId = episode.id,
            podcastId = episode.podcastId,
            queueSize = currentQueue.size,
            source = "undo",
        )
    }

    /**
     * Moves a queue item to a new position, updating all three layers in order:
     * Media3 playlist (no playback interruption), in-memory PlayerState.queue, and —
     * via [persistQueueOrder], typically debounced to drag end — the Room queue table.
     *
     * Indices are PlayerState.queue indices; index 0 (the playing item) is pinned.
     */
    fun moveQueueItem(
        fromQueueIndex: Int,
        toQueueIndex: Int,
    ) {
        val queue = playerStateFlow.value.queue
        if (fromQueueIndex == toQueueIndex) return
        if (fromQueueIndex !in queue.indices || toQueueIndex !in queue.indices) return
        if (fromQueueIndex == 0 || toQueueIndex == 0) return

        val controller = mediaHandle.controller ?: return
        val episode = queue[fromQueueIndex]

        // Resolve Media3 indices by mediaId (with learn-prefix stripped), never by raw
        // queue index: the playlist can retain already-played items before the current one.
        val mediaIds = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
        val fromMedia = QueueMath.mediaIndexOfEpisode(mediaIds, episode.id)
        if (fromMedia != -1) {
            val base =
                QueueMath
                    .mediaIndexOfEpisode(mediaIds, queue[0].id)
                    .takeIf { it != -1 } ?: controller.currentMediaItemIndex.coerceAtLeast(0)
            val toMedia = (base + toQueueIndex).coerceIn(0, controller.mediaItemCount - 1)
            controller.moveMediaItem(fromMedia, toMedia)
        }

        playerStateFlow.value =
            playerStateFlow.value.copy(
                queue = QueueMath.moveItem(queue, fromQueueIndex, toQueueIndex),
            )
    }

    /**
     * Persists the current queue order to Room (called once on drag end so rapid moves
     * don't thrash the DB) and emits the reorder analytics event.
     */
    suspend fun persistQueueOrder(
        movedEpisodeId: String? = null,
        fromQueueIndex: Int = -1,
        toQueueIndex: Int = -1,
    ) {
        val queue = playerStateFlow.value.queue
        try {
            queueRepository.reorderQueue(queue.map { it.id })
        } catch (e: Exception) {
            android.util.Log.e("PlaybackRepo", "persistQueueOrder: Failed", e)
        }
        if (movedEpisodeId != null && fromQueueIndex != toQueueIndex && fromQueueIndex >= 0 && toQueueIndex >= 0) {
            val movedEpisode = queue.firstOrNull { it.id == movedEpisodeId }
            val contextType = movedEpisode?.contextType
            cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackQueueReordered(
                episodeId = movedEpisodeId,
                fromPosition = fromQueueIndex,
                toPosition = toQueueIndex,
                contextType = contextType,
            )
            movedEpisode?.let { episode ->
                rankingFeedbackRepository.recordAction(
                    target =
                        FeedbackTarget(
                            episodeId = episode.id,
                            podcastId = episode.podcastId.orEmpty(),
                            genre = episode.podcastGenre,
                        ),
                    action =
                        if (toQueueIndex < fromQueueIndex) {
                            RankingAction.MOVE_UP
                        } else {
                            RankingAction.MOVE_DOWN
                        },
                )
            }
        }
    }

    /**
     * True when the current queue contains any normal (non-Lore) item. Checks the live
     * player first, then the persisted queue rows (which survive process restarts).
     */
    suspend fun hasNonLoreQueue(): Boolean {
        mediaHandle.awaitController()
        val controller = mediaHandle.controller
        if (controller != null && controller.mediaItemCount > 0) {
            val mediaIds = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
            return QueueMath.hasNonLoreMediaIds(mediaIds)
        }
        val snapshot =
            try {
                queueRepository.getQueueEpisodeSnapshot()
            } catch (e: Exception) {
                emptyList()
            }
        return snapshot.isNotEmpty() && QueueMath.hasNonLoreContextTypes(snapshot.map { it.contextType })
    }

    /**
     * Stops playback and clears the queue everywhere (player + state + DB). Used when
     * the user confirms starting a fresh Lore queue over an existing normal queue.
     */
    suspend fun stopAndClearQueue() {
        val previous = playerStateFlow.value
        val controllerSpeed = mediaHandle.controller?.playbackParameters?.speed
        mediaHandle.controller?.stop()
        mediaHandle.controller?.clearMediaItems()
        stopProgressTicker()
        // Preserve speed / seek sizes — ExoPlayer still holds the persisted rate.
        playerStateFlow.value =
            PlaybackControlSync.clearedStatePreservingControls(previous, controllerSpeed)
        // A new queue is about to start; don't block session restore on next launch.
        prefs.edit().putBoolean(playerDismissedKey, false).apply()
        try {
            // Only the Lore conflict dialog stops and clears, after the listener chose to start Lore.
            queueRepository.clearQueue(listenerSource = "lore_conflict")
        } catch (e: Exception) {
            android.util.Log.e("PlaybackRepo", "stopAndClearQueue: Failed to clear DB queue", e)
        }
    }

    suspend fun playEpisode(
        episode: Episode,
        podcast: Podcast,
        entryPoint: PlaybackEntryPoint = PlaybackEntryPoint.GENERIC,
        initialPositionMs: Long? = null,
    ) {
        playQueue(listOf(episode), podcast, 0, entryPoint, initialPositionMs)
    }

    /**
     * Play an episode from the provided queue list, reloading into Media3 from that point.
     * Pass the queue list directly to avoid stale state issues.
     */
    suspend fun playFromQueueIndex(
        episodeId: String,
        queueList: List<Episode>,
        podcast: Podcast,
    ) {
        val index = queueList.indexOfFirst { it.id == episodeId }

        if (index == -1) {
            android.util.Log.e("PlaybackRepo", "playFromQueueIndex: episode $episodeId not found in provided queue!")
            return
        }

        // Slice queue from this episode onwards
        val slicedQueue = queueList.drop(index)
        android.util.Log.d("PlaybackRepo", "playFromQueueIndex: slicing from index $index, newQueueSize=${slicedQueue.size}")

        // Reload into Media3 with the sliced queue
        replayQueue(slicedQueue, podcast, 0)
    }
}
