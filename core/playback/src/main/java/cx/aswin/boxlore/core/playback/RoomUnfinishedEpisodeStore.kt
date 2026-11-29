package cx.aswin.boxlore.core.playback

import androidx.room.withTransaction
import cx.aswin.boxlore.core.database.BoxLoreDatabase
import cx.aswin.boxlore.core.database.EpisodeListenerStore
import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.episodeListenerStore
import cx.aswin.boxlore.core.database.isDismissed

/**
 * [UnfinishedEpisodeStore] on the app database. Reads project each episode once across its IDs
 * ([EpisodeListenerStore.projectRows]); writes go to each episode's owner row and reach its other
 * trusted IDs and group settings, as every listener write does (docs/EPISODE_IDS.md §5).
 *
 * - **Played** keeps the progress and marks the row a bulk completion, like Mark all as played, so
 *   it never counts as listening or seeds recommendations. Its play time moves on by one
 *   millisecond from the episode's latest play, so the change wins in sync while the episode keeps
 *   its place in time.
 * - **Start over** sets the progress to 0, the same way.
 * - **Not for me** archives ([EpisodeListenerStore.setDismissed]).
 *
 * Undo writes the rows back, one millisecond on again, unless the episode was played or changed since.
 */
internal class RoomUnfinishedEpisodeStore(private val database: BoxLoreDatabase) : UnfinishedEpisodeStore {
    private val dao get() = database.listeningHistoryDao()
    private val listeners: EpisodeListenerStore get() = database.episodeListenerStore()

    override suspend fun idleUnfinished(nowMs: Long, excludedEpisodeIds: Collection<String>): List<UnfinishedEpisode> {
        val rows = listeners.projectRows(dao.getIdleUnfinished(playedAtOrBefore = nowMs - UnfinishedEpisodeRules.IDLE_AFTER_MS))
        return UnfinishedEpisodeRules.select(rows, nowMs, everyIdOf(excludedEpisodeIds))
    }

    override suspend fun lastSessionEpisodeId(): String? = listeners.lastPlayedSession(unfinishedOnly = true)?.episodeId

    override suspend fun apply(
        action: UnfinishedTidyUpAction,
        episodes: List<UnfinishedEpisode>,
        nowMs: Long,
        excludedEpisodeIds: Collection<String>,
    ): UnfinishedTidyUpUndo {
        val distinct = episodes.distinctBy { it.episodeId }
        if (distinct.isEmpty()) return UnfinishedTidyUpUndo(action, emptyList())
        return database.withTransaction {
            val targets = stillIdle(distinct, nowMs, everyIdOf(excludedEpisodeIds))
            when {
                targets.isEmpty() -> UnfinishedTidyUpUndo(action, emptyList())
                action == UnfinishedTidyUpAction.NOT_FOR_ME -> archive(targets, nowMs)
                else -> rewrite(action, targets, nowMs)
            }
        }
    }

    override suspend fun undo(undo: UnfinishedTidyUpUndo, nowMs: Long): List<UnfinishedEpisode> {
        if (undo.episodes.isEmpty()) return emptyList()
        return database.withTransaction {
            if (undo.action == UnfinishedTidyUpAction.NOT_FOR_ME) {
                val current = listeners.projectedHistoryOf(undo.episodes.map { it.episodeId })
                val archived = undo.episodes.filter { current[it.episodeId]?.isDismissed == true }
                if (archived.isNotEmpty()) listeners.setDismissed(archived.map { it.episodeId }, dismissed = false, nowMs = nowMs)
                archived
            } else {
                restore(undo, nowMs)
            }
        }
    }

    /** [ids] with every other trusted ID of their episodes. */
    private suspend fun everyIdOf(ids: Collection<String>): Set<String> {
        val given = ids.filter { it.isNotBlank() }
        return if (given.isEmpty()) emptySet() else listeners.withAllAliases(given)
    }

    /**
     * [episodes] as they read now, still idle unfinished and not [excluded] (the player's episode,
     * under any of its IDs): one played since the list was read, here or by a sync pull, finished or
     * archived keeps that newer state.
     */
    private suspend fun stillIdle(
        episodes: List<UnfinishedEpisode>,
        nowMs: Long,
        excluded: Set<String>,
    ): List<Pair<UnfinishedEpisode, ListeningHistoryEntity>> {
        val current = listeners.projectedHistoryOf(episodes.map { it.episodeId })
        return episodes.mapNotNull { episode ->
            if (episode.episodeId in excluded) return@mapNotNull null
            current[episode.episodeId]
                ?.takeIf { it.progressMs > 0L && !it.isCompleted && !it.isDismissed && it.lastPlayedAt <= nowMs - UnfinishedEpisodeRules.IDLE_AFTER_MS }
                ?.let { episode to it }
        }
    }

    private suspend fun archive(targets: List<Pair<UnfinishedEpisode, ListeningHistoryEntity>>, nowMs: Long): UnfinishedTidyUpUndo {
        listeners.setDismissed(targets.map { it.first.episodeId }, dismissed = true, nowMs = nowMs)
        return UnfinishedTidyUpUndo(UnfinishedTidyUpAction.NOT_FOR_ME, targets.map { it.first })
    }

    private suspend fun rewrite(
        action: UnfinishedTidyUpAction,
        targets: List<Pair<UnfinishedEpisode, ListeningHistoryEntity>>,
        nowMs: Long,
    ): UnfinishedTidyUpUndo {
        val ownerIds = listeners.historyIds(targets.map { it.first.episodeId })
        val kept = ArrayList<UnfinishedEpisode>(targets.size)
        val previous = ArrayList<ListeningHistoryEntity>(targets.size)
        val written = ArrayList<ListeningHistoryEntity>(targets.size)
        for ((episode, projected) in targets) {
            val ownerId = ownerIds[episode.episodeId] ?: episode.episodeId
            val stored = dao.getHistoryItem(ownerId) ?: projected.copy(episodeId = ownerId)
            kept += episode.copy(progressMs = projected.progressMs)
            previous += stored
            written += rewritten(action, stored, projected)
        }
        dao.upsertAll(written)
        if (action == UnfinishedTidyUpAction.MARK_PLAYED) listeners.recordCompletions(written.map { it.episodeId }, completed = true, nowMs = nowMs)
        return UnfinishedTidyUpUndo(action, kept, previous, written.associate { it.episodeId to it.lastPlayedAt })
    }

    private fun rewritten(action: UnfinishedTidyUpAction, stored: ListeningHistoryEntity, projected: ListeningHistoryEntity,): ListeningHistoryEntity {
        val playedAt = maxOf(stored.lastPlayedAt, projected.lastPlayedAt) + 1L
        return when (action) {
            UnfinishedTidyUpAction.MARK_PLAYED -> stored.copy(
                progressMs = projected.progressMs,
                isCompleted = true,
                isManualCompletion = false,
                isBulkCompletion = true,
                lastPlayedAt = playedAt,
                isDirty = true,
            )
            else -> stored.copy(
                progressMs = 0L,
                isCompleted = false,
                isManualCompletion = false,
                isBulkCompletion = false,
                lastPlayedAt = playedAt,
                isDirty = true,
            )
        }
    }

    /** Writes back each row still as the tidy-up left it; returns the episodes put back. */
    private suspend fun restore(undo: UnfinishedTidyUpUndo, nowMs: Long): List<UnfinishedEpisode> {
        val restored = undo.episodes.zip(undo.previousRows).mapNotNull { (episode, before) ->
            val now = dao.getHistoryItem(before.episodeId) ?: return@mapNotNull null
            if (!stillAsTidied(undo, now)) return@mapNotNull null
            // Likes and archive decisions made since stay as they are now.
            episode.copy(lastPlayedAt = maxOf(episode.lastPlayedAt, now.lastPlayedAt + 1L)) to before.copy(
                progressMs = episode.progressMs,
                isLiked = now.isLiked,
                likedAt = now.likedAt,
                dismissedAt = now.dismissedAt,
                lastPlayedAt = now.lastPlayedAt + 1L,
                isDirty = true,
            )
        }
        if (restored.isEmpty()) return emptyList()
        val rows = restored.map { it.second }
        dao.upsertAll(rows)
        if (undo.action == UnfinishedTidyUpAction.MARK_PLAYED) listeners.recordCompletions(rows.map { it.episodeId }, completed = false, nowMs = nowMs)
        return restored.map { it.first }
    }

    /** [row] is as [undo]'s tidy-up left it: nothing played or saved it since (a save at 0 moves its play time too). */
    private fun stillAsTidied(undo: UnfinishedTidyUpUndo, row: ListeningHistoryEntity): Boolean {
        val untouched = undo.tidiedPlayedAt[row.episodeId]?.let { it == row.lastPlayedAt } ?: true
        val asLeft = when (undo.action) {
            UnfinishedTidyUpAction.MARK_PLAYED -> row.isCompleted && row.isBulkCompletion
            UnfinishedTidyUpAction.START_OVER -> !row.isCompleted && row.progressMs == 0L
            UnfinishedTidyUpAction.NOT_FOR_ME -> true
        }
        return untouched && asLeft
    }
}
