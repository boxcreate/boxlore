package cx.aswin.boxlore.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest

@Dao
interface ListeningHistoryDao {
    /** Writes [history] whole, keeping the stored row's listening dates ([keepingListeningDatesOf]). */
    @Transaction
    suspend fun upsert(history: ListeningHistoryEntity) {
        replaceRow(history.keepingListeningDatesOf(storedListeningDates(listOf(history.episodeId)).firstOrNull()))
    }

    /** Writes every row of [historyItems] whole, each keeping its stored listening dates. */
    @Transaction
    suspend fun upsertAll(historyItems: List<ListeningHistoryEntity>) {
        if (historyItems.isEmpty()) return
        val stored =
            historyItems
                .map { it.episodeId }
                .distinct()
                .chunked(LISTENING_DATES_CHUNK)
                .flatMap { storedListeningDates(it) }
                .associateBy { it.episodeId }
        replaceRows(historyItems.map { it.keepingListeningDatesOf(stored[it.episodeId]) })
    }

    // Raw whole-row writes for upsert/upsertAll only: they replace the listening dates as given.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceRow(history: ListeningHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceRows(historyItems: List<ListeningHistoryEntity>)

    @Query(
        """
        SELECT episodeId, firstPlayedAt, finishedAt FROM listening_history WHERE episodeId IN (:episodeIds)
        """,
    )
    suspend fun storedListeningDates(episodeIds: List<String>): List<StoredListeningDates>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(history: ListeningHistoryEntity): Long

    @Query(
        """
        UPDATE listening_history
        SET podcastId = CASE WHEN podcastId = '' THEN :podcastId ELSE podcastId END,
            episodeTitle = CASE WHEN episodeTitle = '' THEN :episodeTitle ELSE episodeTitle END,
            episodeImageUrl = COALESCE(episodeImageUrl, :episodeImageUrl),
            podcastImageUrl = COALESCE(podcastImageUrl, :podcastImageUrl),
            episodeAudioUrl = COALESCE(episodeAudioUrl, :episodeAudioUrl),
            podcastName = CASE WHEN podcastName = '' THEN :podcastName ELSE podcastName END,
            durationMs = CASE WHEN durationMs <= 0 AND :durationMs > 0 THEN :durationMs ELSE durationMs END,
            enclosureType = COALESCE(enclosureType, :enclosureType),
            episodeDescription = COALESCE(episodeDescription, :episodeDescription)
        WHERE episodeId = :episodeId
        """,
    )
    @Suppress("LongParameterList", "kotlin:S107")
    suspend fun enrichMetadataIfMissing(
        episodeId: String,
        podcastId: String,
        episodeTitle: String,
        episodeImageUrl: String?,
        podcastImageUrl: String?,
        episodeAudioUrl: String?,
        podcastName: String,
        durationMs: Long,
        enclosureType: String?,
        episodeDescription: String?,
    )

    // Fetch Top 7 items for the new Split UI (1st is Hero, 2-7 are Grid)
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl, 
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted, 
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType, 
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history 
        WHERE isCompleted = 0 AND progressMs > 0 AND dismissedAt <= 0
        ORDER BY lastPlayedAt DESC 
        LIMIT 7
    """,
    )
    fun getResumeItems(): Flow<List<ListeningHistoryEntity>>

    /**
     * Started, unfinished, unarchived rows last played at or before [playedAtOrBefore], oldest
     * first, without descriptions: the stored rows behind the idle unfinished episodes Home offers
     * to tidy up. Callers project them per episode and filter again on the projected values.
     */
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        WHERE isCompleted = 0 AND progressMs > 0 AND dismissedAt <= 0 AND lastPlayedAt <= :playedAtOrBefore
        ORDER BY lastPlayedAt ASC, episodeId ASC
    """,
    )
    suspend fun getIdleUnfinished(playedAtOrBefore: Long): List<ListeningHistoryEntity>

    // Suspend version for Android Auto browse tree (non-Flow, one-shot)
    @Query("SELECT * FROM listening_history WHERE isCompleted = 0 AND progressMs > 0 AND dismissedAt <= 0 ORDER BY lastPlayedAt DESC LIMIT 20")
    suspend fun getResumeItemsList(): List<ListeningHistoryEntity>

    /**
     * Recent history for screens and ranking, newest first, without descriptions: the newest rows
     * and the newest rows of real listening ([countsAsListening]). One "Mark all as played" stamps
     * every row it marks as played now, so the newest rows alone could be only marked rows and hide
     * the listening behind them. Bounded, so ranking never counts old plays without limit and each
     * read stays on the indexes. Not the whole history: played state comes from the completed IDs
     * and progress from [getInProgressHistory].
     */
    @Query(RECENT_HISTORY_SQL)
    fun getRecentHistory(): Flow<List<ListeningHistoryEntity>>

    /**
     * Every episode started and not finished, newest first, without descriptions. Unlike the
     * recent history it has no cap, so a screen showing progress finds every started episode. For
     * status only, never ranking: an abandoned play would count for as long as it stays unfinished.
     */
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        WHERE isCompleted = 0 AND progressMs > 0
        ORDER BY lastPlayedAt DESC
    """,
    )
    fun getInProgressHistory(): Flow<List<ListeningHistoryEntity>>

    @Query("SELECT * FROM listening_history WHERE isDirty = 1")
    suspend fun getDirtyItems(): List<ListeningHistoryEntity>

    @Query("SELECT COUNT(*) FROM listening_history WHERE isDirty = 1")
    fun getDirtyCountFlow(): Flow<Int>

    /** Whether any row waits to be pushed, without reading the rows. */
    @Query("SELECT EXISTS(SELECT 1 FROM listening_history WHERE isDirty = 1)")
    suspend fun hasDirtyListeningHistory(): Boolean

    /** Rows waiting to be pushed other than [excludedIds] (the episode that is playing). */
    @Query("SELECT COUNT(*) FROM listening_history WHERE isDirty = 1 AND episodeId NOT IN (:excludedIds)")
    fun getDirtyCountExcludingFlow(excludedIds: List<String>): Flow<Int>

    /** Whether any of [episodeIds] waits to be pushed. */
    @Query("SELECT EXISTS(SELECT 1 FROM listening_history WHERE isDirty = 1 AND episodeId IN (:episodeIds))")
    fun hasDirtyHistoryForFlow(episodeIds: List<String>): Flow<Boolean>

    @Query("UPDATE listening_history SET isDirty = 0, syncedAt = :timestamp WHERE episodeId IN (:ids)")
    suspend fun markAsSynced(ids: List<String>, timestamp: Long,)

    @Query("DELETE FROM listening_history WHERE episodeId = :episodeId")
    suspend fun delete(episodeId: String)

    @Query("DELETE FROM listening_history")
    suspend fun deleteAll()

    @Query("SELECT * FROM listening_history WHERE episodeId = :episodeId LIMIT 1")
    suspend fun getHistoryItem(episodeId: String): ListeningHistoryEntity?

    /**
     * History rows of these IDs, in no particular order; callers pass at most 500 IDs per call.
     * Used to read every stored ID of one episode ([EpisodeListenerStore]).
     *
     * Added in P4 of the own-episode-IDs plan (plan section 8, projected listener state).
     */
    @Query("SELECT * FROM listening_history WHERE episodeId IN (:episodeIds)")
    suspend fun getHistoryItems(episodeIds: List<String>): List<ListeningHistoryEntity>

    /**
     * Writes one like decision to the rows of these IDs (an episode's trusted IDs), marking them for
     * sync. [now] is the decision time, the same for every row. Returns the rows written.
     *
     * Added in P4 of the own-episode-IDs plan (plan section 8, absolute like writes).
     */
    @Query("UPDATE listening_history SET isLiked = :isLiked, likedAt = :now, isDirty = 1 WHERE episodeId IN (:episodeIds)")
    suspend fun setLikeStatusForIds(episodeIds: List<String>, isLiked: Boolean, now: Long,): Int

    /**
     * Sets the completion of the rows of these IDs (an episode's IDs other than the one playback
     * wrote) and marks changed rows for sync. Clearing also clears how the episode was completed.
     * Progress is left alone: it is read from the episode's owner only. Returns the rows changed.
     *
     * Added in P4 of the own-episode-IDs plan (plan section 8, absolute completion writes).
     */
    @Query(
        """
        UPDATE listening_history
        SET isCompleted = :isCompleted,
            isManualCompletion = CASE WHEN :isCompleted THEN isManualCompletion ELSE 0 END,
            isBulkCompletion = CASE WHEN :isCompleted THEN isBulkCompletion ELSE 0 END,
            isDirty = 1
        WHERE episodeId IN (:episodeIds) AND isCompleted != :isCompleted
        """,
    )
    suspend fun setCompletionForIds(episodeIds: List<String>, isCompleted: Boolean,): Int

    @Query("SELECT * FROM listening_history WHERE podcastId = :podcastId")
    suspend fun getHistoryForPodcast(podcastId: String): List<ListeningHistoryEntity>

    /**
     * Every started or finished row of the shows [podcastIds] (one show under all its show IDs),
     * last played first: where a listener is in a show, however long ago it was played.
     */
    @Query(
        """
        SELECT * FROM listening_history
        WHERE podcastId IN (:podcastIds) AND (isCompleted = 1 OR progressMs > 0)
        ORDER BY lastPlayedAt DESC
        """,
    )
    suspend fun getPlayedHistoryForShows(podcastIds: List<String>): List<ListeningHistoryEntity>

    @Query("SELECT * FROM listening_history WHERE episodeId = :episodeId LIMIT 1")
    fun getHistoryItemFlow(episodeId: String): Flow<ListeningHistoryEntity?>

    // Get the most recent incomplete session (for resume cards)
    @Query("SELECT * FROM listening_history WHERE isCompleted = 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun getLastPlayedSession(): ListeningHistoryEntity?

    /** The most recently played rows, finished or not: what a linked watch is told about. */
    @Query("SELECT * FROM listening_history WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getMostRecentlyPlayed(limit: Int): List<ListeningHistoryEntity>

    /** Marks rows merged from a linked watch, so the next cloud push carries them. */
    @Query("UPDATE listening_history SET isDirty = 1 WHERE episodeId IN (:episodeIds)")
    suspend fun markDirty(episodeIds: List<String>)

    // Get the most recent session regardless of completion (for miniplayer restore)
    @Query("SELECT * FROM listening_history ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun getLastPlayedSessionAny(): ListeningHistoryEntity?

    // Like Feature
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl, 
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted, 
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType, 
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history 
        WHERE isLiked = 1 
        ORDER BY lastPlayedAt DESC
    """,
    )
    fun getLikedEpisodes(): Flow<List<ListeningHistoryEntity>>

    @Query("SELECT * FROM listening_history WHERE isLiked = 1 ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getLikedEpisodesList(limit: Int = 50): List<ListeningHistoryEntity>

    @Query("UPDATE listening_history SET isLiked = :isLiked, likedAt = :now, isDirty = 1 WHERE episodeId = :episodeId")
    suspend fun setLikeStatus(episodeId: String, isLiked: Boolean, now: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE listening_history
        SET progressMs = :progressMs,
            durationMs = :durationMs,
            lastPlayedAt = :lastPlayedAt,
            firstPlayedAt = COALESCE(firstPlayedAt, :lastPlayedAt),
            isDirty = 1
        WHERE episodeId = :episodeId AND isCompleted = 0
        """,
    )
    suspend fun updateProgress(episodeId: String, progressMs: Long, durationMs: Long, lastPlayedAt: Long,): Int

    @Query(
        """
        UPDATE listening_history
        SET progressMs = :progressMs,
            durationMs = :durationMs,
            isCompleted = 0,
            isManualCompletion = 0,
            isBulkCompletion = 0,
            lastPlayedAt = :lastPlayedAt,
            firstPlayedAt = COALESCE(firstPlayedAt, :lastPlayedAt),
            isDirty = 1
        WHERE episodeId = :episodeId
        """,
    )
    suspend fun reopenProgress(
        episodeId: String,
        progressMs: Long,
        durationMs: Long,
        lastPlayedAt: Long,
    ): Int

    @Query(
        """
        UPDATE listening_history
        SET lastPlayedAt = :lastPlayedAt, firstPlayedAt = COALESCE(firstPlayedAt, :lastPlayedAt), isDirty = 1
        WHERE episodeId = :episodeId
        """,
    )
    suspend fun updateLastPlayedAt(episodeId: String, lastPlayedAt: Long,)

    @Query(
        """
        UPDATE listening_history
        SET progressMs = 0,
            durationMs = :durationMs,
            finishedAt = CASE WHEN :isManualCompletion = 0 AND finishedAt IS NULL THEN :lastPlayedAt ELSE finishedAt END,
            firstPlayedAt = CASE WHEN :isManualCompletion = 0 THEN COALESCE(firstPlayedAt, :lastPlayedAt) ELSE firstPlayedAt END,
            isCompleted = 1,
            isManualCompletion = :isManualCompletion,
            isBulkCompletion = 0,
            lastPlayedAt = :lastPlayedAt,
            isDirty = 1
        WHERE episodeId = :episodeId
        """,
    )
    suspend fun completeFromPlayback(episodeId: String, durationMs: Long, lastPlayedAt: Long, isManualCompletion: Boolean,)

    @Query("UPDATE listening_history SET isCompleted = :isCompleted, isDirty = 1 WHERE episodeId = :episodeId")
    suspend fun setCompletionStatus(episodeId: String, isCompleted: Boolean,)

    /**
     * Writes one archive decision ([ListeningHistoryEntity.dismissedAt]: positive archived, negative
     * brought back) on these IDs' rows and marks them for sync; callers pass at most 500 IDs. Returns
     * the rows written; 0 means none of them has a row yet. Progress and completion stay as they are.
     */
    @Query("UPDATE listening_history SET dismissedAt = :dismissedAt, isDirty = 1 WHERE episodeId IN (:episodeIds)")
    suspend fun setDismissedForIds(episodeIds: List<String>, dismissedAt: Long,): Int

    /** IDs whose own row is archived. Few: the listener archives them one selection at a time. */
    @Query("SELECT episodeId FROM listening_history WHERE dismissedAt > 0")
    suspend fun getDismissedEpisodeIds(): List<String>

    /** Rows holding an archive decision, either way. */
    @Query("SELECT * FROM listening_history WHERE dismissedAt != 0")
    suspend fun getDismissDecidedRows(): List<ListeningHistoryEntity>

    /**
     * A value that changes when an archive decision is written to a row or to the shared settings,
     * and stays the same through a progress save. Room emits it on every write; callers drop the repeats.
     */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM listening_history WHERE dismissedAt != 0) AS decidedRows,
            (SELECT COALESCE(SUM(dismissedAt), 0) FROM listening_history WHERE dismissedAt != 0) AS rowDecisionSum,
            (SELECT COALESCE(SUM(dismissedAt), 0) + COALESCE(SUM(dismissClearedAt), 0) FROM episode_group_state) AS groupDecisionSum
        """,
    )
    fun dismissedHistorySignal(): Flow<DismissedHistorySignal>

    /** Every archived ID by its own row, read again only when [dismissedHistorySignal] changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getDismissedEpisodeIdsFlow(): Flow<List<String>> =
        dismissedHistorySignal().distinctUntilChanged().mapLatest { getDismissedEpisodeIds() }

    // Get all episode IDs that have been fully played (for "unplayed" filtering in queue).
    // Listeners with tens of thousands of completed episodes (bulk "mark all played") overflowed a
    // single cursor read ("Couldn't read row ... from CursorWindow"), so reads are paged.
    @Query("SELECT episodeId FROM listening_history WHERE isCompleted = 1 ORDER BY episodeId LIMIT :limit OFFSET :offset")
    suspend fun getCompletedEpisodeIdsPage(limit: Int, offset: Int): List<String>

    /** Emits whenever listening_history changes; the value is only a change signal. */
    @Query("SELECT COUNT(*) FROM listening_history WHERE isCompleted = 1")
    fun completedEpisodeCountFlow(): Flow<Int>

    /**
     * A value that changes when the set of completed rows or a shared completion setting changes,
     * and stays the same through a progress save (which only writes unfinished rows). Room emits
     * it on every write; callers drop the repeats.
     */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM listening_history WHERE isCompleted = 1) AS completedRows,
            (SELECT COALESCE(SUM(lastPlayedAt), 0) FROM listening_history WHERE isCompleted = 1) AS completedPlayedAtSum,
            (SELECT COALESCE(MAX(rowid), 0) FROM listening_history WHERE isCompleted = 1) AS newestCompletedRow,
            (SELECT COALESCE(SUM(completedAt), 0) + COALESCE(SUM(completeClearedAt), 0) FROM episode_group_state) AS groupCompletionSum
        """,
    )
    fun completedHistorySignal(): Flow<CompletedHistorySignal>

    @Transaction
    suspend fun getCompletedEpisodeIds(): List<String> {
        val ids = ArrayList<String>()
        var offset = 0
        while (true) {
            val page = getCompletedEpisodeIdsPage(COMPLETED_IDS_PAGE_SIZE, offset)
            ids.addAll(page)
            if (page.size < COMPLETED_IDS_PAGE_SIZE) return ids
            offset += COMPLETED_IDS_PAGE_SIZE
        }
    }

    /** Every completed ID, read again only when [completedHistorySignal] changes, not on each progress save. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getCompletedEpisodeIdsFlow(): Flow<List<String>> =
        completedHistorySignal().distinctUntilChanged().mapLatest { getCompletedEpisodeIds() }

    // Every stored row without descriptions, one page at a time along the primary key (each page
    // seeks to its start, so a long history reads in linear time). Screens keep getRecentHistory's
    // recent rows; the library backup and insights need all of it.
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        ORDER BY episodeId
        LIMIT :limit
    """,
    )
    suspend fun getFirstStoredHistoryPage(limit: Int): List<ListeningHistoryEntity>

    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        WHERE episodeId > :afterEpisodeId
        ORDER BY episodeId
        LIMIT :limit
    """,
    )
    suspend fun getStoredHistoryPageAfter(afterEpisodeId: String, limit: Int): List<ListeningHistoryEntity>

    /** Every stored row, newest first (ties by ID), read in pages in one transaction (see [getCompletedEpisodeIds]). */
    @Transaction
    suspend fun getAllStoredHistory(): List<ListeningHistoryEntity> {
        val rows = ArrayList<ListeningHistoryEntity>()
        var page = getFirstStoredHistoryPage(STORED_HISTORY_PAGE_SIZE)
        while (true) {
            rows.addAll(page)
            if (page.size < STORED_HISTORY_PAGE_SIZE) break
            page = getStoredHistoryPageAfter(page.last().episodeId, STORED_HISTORY_PAGE_SIZE)
        }
        rows.sortWith(compareByDescending<ListeningHistoryEntity> { it.lastPlayedAt }.thenBy { it.episodeId })
        return rows
    }

    /**
     * One page of rows with a known listening date (after [afterEpisodeId], by ID), without
     * descriptions: the cloud sync's one-time date backfill (Room v40). "Before recording" (0) is
     * known too, and the cloud may hold nothing for it.
     */
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        WHERE episodeId > :afterEpisodeId AND (firstPlayedAt IS NOT NULL OR finishedAt IS NOT NULL)
        ORDER BY episodeId
        LIMIT :limit
    """,
    )
    suspend fun getHistoryWithListeningDatesAfter(afterEpisodeId: String, limit: Int,): List<ListeningHistoryEntity>

    /** Emits whenever listening_history changes; the value is only a change signal. */
    @Query("SELECT COUNT(*) FROM listening_history")
    fun historyChangeSignal(): Flow<Int>

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAllStoredHistory(): Flow<List<ListeningHistoryEntity>> = historyChangeSignal().mapLatest { getAllStoredHistory() }

    companion object {
        const val COMPLETED_IDS_PAGE_SIZE = 1_000
        const val STORED_HISTORY_PAGE_SIZE = 500

        /** IDs per listening-dates read, under SQLite's 999 bound parameters. */
        const val LISTENING_DATES_CHUNK = 900
    }

    // Get unique podcast IDs played after the given timestamp
    @Query("SELECT DISTINCT podcastId FROM listening_history WHERE lastPlayedAt > :sinceTimestamp")
    suspend fun getRecentlyPlayedPodcasts(sinceTimestamp: Long): List<String>

    @Query("SELECT * FROM listening_history ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getRecentHistoryList(limit: Int): List<ListeningHistoryEntity>

    /**
     * The newest [limit] rows and the newest [limit] rows of real listening ([countsAsListening]),
     * newest first: what ranking reads, so rows only marked played can't push the listening out.
     */
    @Query(RECENT_WITH_LISTENING_SQL)
    suspend fun getRecentHistoryWithListeningList(limit: Int): List<ListeningHistoryEntity>

    /**
     * The newest [limit] rows of real listening ([countsAsListening]), newest first: filtered
     * before the limit, so episodes only marked played, or marked unplayed again without being
     * heard, neither show nor push the listening out.
     */
    @Query("SELECT * FROM listening_history WHERE $LISTENING_ROW ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getRecentListeningList(limit: Int): List<ListeningHistoryEntity>

    /** [getInProgressHistory] read once. */
    @Query("SELECT * FROM listening_history WHERE isCompleted = 0 AND progressMs > 0 ORDER BY lastPlayedAt DESC")
    suspend fun getInProgressHistoryList(): List<ListeningHistoryEntity>

    /**
     * The newest [limit] rows a recommendation can learn from: played for at least a minute or
     * finished by listening, never only marked played or archived. Filtered before the limit, so
     * marked or archived rows can't leave the request with nothing.
     */
    @Query(
        """
        SELECT * FROM listening_history
        WHERE isManualCompletion = 0 AND isBulkCompletion = 0 AND dismissedAt <= 0
          AND (isCompleted = 1 OR progressMs >= $MIN_RECOMMENDATION_PROGRESS_MS)
        ORDER BY lastPlayedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun getRecommendationHistoryList(limit: Int): List<ListeningHistoryEntity>

    @Query("SELECT * FROM listening_history WHERE isDirty = 1")
    suspend fun getDirtyListeningHistory(): List<ListeningHistoryEntity>

    @Query("UPDATE listening_history SET isDirty = 1")
    suspend fun markAllHistoryDirty(): Int

    @Query("UPDATE listening_history SET isDirty = 1 WHERE syncedAt = 0")
    suspend fun markAllUnsyncedHistoryDirty(): Int

    @Query("UPDATE listening_history SET isDirty = 0, syncedAt = :timestamp WHERE episodeId IN (:ids)")
    suspend fun markListeningHistorySynced(ids: List<String>, timestamp: Long)

    @Query(
        """
        UPDATE listening_history 
        SET isDirty = 0, syncedAt = :syncedAt 
        WHERE episodeId = :episodeId 
          AND lastPlayedAt = :snapshotLastPlayedAt 
          AND likedAt = :snapshotLikedAt
          AND progressMs = :snapshotProgressMs
          AND isCompleted = :snapshotIsCompleted
          AND isLiked = :snapshotIsLiked
          AND dismissedAt = :snapshotDismissedAt
        """,
    )
    @Suppress("LongParameterList", "kotlin:S107") // One parameter per column the snapshot compares.
    suspend fun markHistorySyncedIfUnchanged(
        episodeId: String,
        snapshotLastPlayedAt: Long,
        snapshotLikedAt: Long,
        snapshotProgressMs: Long,
        snapshotIsCompleted: Boolean,
        snapshotIsLiked: Boolean,
        syncedAt: Long,
        snapshotDismissedAt: Long = 0L,
    ): Int

    @Query("UPDATE listening_history SET isDirty = 1 WHERE episodeTitle IS NOT NULL AND episodeTitle != ''")
    suspend fun markAllHistoryWithTitlesDirty(): Int

    /**
     * One cloud push batch: up to [limit] rows waiting for the push, the most recently played
     * first, without the episode description (the push never sends it). A first sync or a bulk
     * "mark all played" can leave tens of thousands of rows waiting; each push reads only its own
     * batch, so the read never holds them all, nor their descriptions, in one cursor.
     *
     * Added in P4 PR 11 of the own-episode-IDs plan (plan section 8, cloud sync identity).
     */
    @Query(
        """
        SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
               episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
               isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
               isManualCompletion, isBulkCompletion, NULL AS episodeDescription, firstPlayedAt, finishedAt, dismissedAt
        FROM listening_history
        WHERE isDirty = 1
        ORDER BY lastPlayedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun getDirtyListeningHistoryBatch(limit: Int): List<ListeningHistoryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM listening_history WHERE episodeTitle = '' OR episodeTitle IS NULL LIMIT 1)")
    suspend fun hasAnyHistoryWithBlankTitle(): Boolean

    /**
     * Older builds could save the player's Android Auto artwork link (`content://<app>.collage/...`),
     * which dies with its cover. Swaps each for the episode's own cover from the local or RSS
     * catalogue, else the show's, else the row's own show cover, else nothing so the next play or
     * sync fills it in. A row is marked for sync only when every dead link found a real cover, so
     * an emptied field never overwrites a cover another device already uploaded. Returns the rows
     * changed; once none are left it changes nothing.
     */
    @Query(
        """
        UPDATE listening_history SET
            episodeImageUrl = CASE WHEN episodeImageUrl LIKE $PLAYER_ONLY_ART THEN $HISTORY_EPISODE_COVER ELSE episodeImageUrl END,
            podcastImageUrl = CASE WHEN podcastImageUrl LIKE $PLAYER_ONLY_ART THEN $HISTORY_SHOW_COVER ELSE podcastImageUrl END,
            isDirty = CASE WHEN (IFNULL(episodeImageUrl, '') NOT LIKE $PLAYER_ONLY_ART OR $HISTORY_EPISODE_COVER IS NOT NULL)
                AND (IFNULL(podcastImageUrl, '') NOT LIKE $PLAYER_ONLY_ART OR $HISTORY_SHOW_COVER IS NOT NULL)
                THEN 1 ELSE isDirty END
        WHERE episodeImageUrl LIKE $PLAYER_ONLY_ART OR podcastImageUrl LIKE $PLAYER_ONLY_ART
        """,
    )
    suspend fun repairPlaybackArtworkLinks(): Int
}

/** How many of the newest rows, and of the newest listening rows, the recent history holds. */
private const val RECENT_HISTORY_ROWS = 300

/** [countsAsListening] as SQL over `listening_history`. */
private const val LISTENING_ROW = """(isManualCompletion = 0 AND isBulkCompletion = 0
    AND (isCompleted = 1 OR progressMs > 0 OR firstPlayedAt IS NOT NULL OR finishedAt IS NOT NULL OR isLiked = 1))"""

/**
 * [ListeningHistoryDao.getRecentHistory]: the newest rows and the newest listening rows, each one
 * bounded set read along the `lastPlayedAt` index, then looked up by ID rather than by walking
 * the table, so no read scans the whole history.
 */
internal const val RECENT_HISTORY_SQL = """
    SELECT episodeId, podcastId, episodeTitle, episodeImageUrl, podcastImageUrl,
           episodeAudioUrl, podcastName, progressMs, durationMs, isCompleted,
           isLiked, likedAt, lastPlayedAt, isDirty, syncedAt, enclosureType,
           isManualCompletion, isBulkCompletion, NULL as episodeDescription, firstPlayedAt, finishedAt, dismissedAt
    FROM listening_history
    WHERE episodeId IN (
        SELECT episodeId FROM (SELECT episodeId FROM listening_history ORDER BY lastPlayedAt DESC LIMIT $RECENT_HISTORY_ROWS)
        UNION
        SELECT episodeId FROM (SELECT episodeId FROM listening_history WHERE $LISTENING_ROW ORDER BY lastPlayedAt DESC LIMIT $RECENT_HISTORY_ROWS)
    )
    ORDER BY lastPlayedAt DESC
"""

/** [ListeningHistoryDao.getRecentHistoryWithListeningList], as [RECENT_HISTORY_SQL] with `:limit` rows of each. */
internal const val RECENT_WITH_LISTENING_SQL = """
    SELECT * FROM listening_history
    WHERE episodeId IN (
        SELECT episodeId FROM (SELECT episodeId FROM listening_history ORDER BY lastPlayedAt DESC LIMIT :limit)
        UNION
        SELECT episodeId FROM (SELECT episodeId FROM listening_history WHERE $LISTENING_ROW ORDER BY lastPlayedAt DESC LIMIT :limit)
    )
    ORDER BY lastPlayedAt DESC
"""

/** Listening a recommendation counts: at least a minute played (`HistoryRecommendationLogic.MIN_PROGRESS_MS`). */
private const val MIN_RECOMMENDATION_PROGRESS_MS = 60_000

/** A player-only artwork link (`content://<app>.collage/...`), as a LIKE pattern. */
private const val PLAYER_ONLY_ART = "'content://%.collage/%'"

/** A history row's real episode cover: catalogue episode, then catalogue show, then the row's own show cover. */
private const val HISTORY_EPISODE_COVER = """COALESCE(
    (SELECT imageUrl FROM local_episodes WHERE local_episodes.episodeId = listening_history.episodeId
        AND imageUrl != '' AND imageUrl NOT LIKE $PLAYER_ONLY_ART),
    (SELECT imageUrl FROM rss_episodes WHERE rss_episodes.episodeId = listening_history.episodeId
        AND imageUrl != '' AND imageUrl NOT LIKE $PLAYER_ONLY_ART),
    (SELECT imageUrl FROM podcasts WHERE podcasts.podcastId = listening_history.podcastId
        AND imageUrl != '' AND imageUrl NOT LIKE $PLAYER_ONLY_ART),
    CASE WHEN listening_history.podcastImageUrl != '' AND listening_history.podcastImageUrl NOT LIKE $PLAYER_ONLY_ART
        THEN listening_history.podcastImageUrl END
)"""

/** A history row's real show cover from the catalogue. */
private const val HISTORY_SHOW_COVER = """(SELECT imageUrl FROM podcasts WHERE podcasts.podcastId = listening_history.podcastId
    AND imageUrl != '' AND imageUrl NOT LIKE $PLAYER_ONLY_ART)"""
