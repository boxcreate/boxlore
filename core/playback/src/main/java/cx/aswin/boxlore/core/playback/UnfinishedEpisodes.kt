package cx.aswin.boxlore.core.playback

import cx.aswin.boxlore.core.database.ListeningHistoryEntity
import cx.aswin.boxlore.core.database.isDismissed

/**
 * A started episode the listener left alone for a while, as Home's tidy-up lists it: one entry per
 * episode, under the ID its projected history row carries, with that row's progress.
 */
data class UnfinishedEpisode(
    val episodeId: String,
    val podcastId: String,
    val title: String,
    val podcastName: String,
    val imageUrl: String?,
    val podcastImageUrl: String?,
    val progressMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
) {
    /** Time left to the end, or null when the episode's length isn't known. */
    val remainingMs: Long? get() = durationMs.takeIf { it > 0L }?.let { (it - progressMs).coerceAtLeast(0L) }
}

/** What a tidy-up does to an episode. */
enum class UnfinishedTidyUpAction {
    /** Played, quietly: it leaves Jump back in and Daily Mix and never counts as listening. */
    MARK_PLAYED,

    /** Archived: it leaves every list and stops seeding recommendations. */
    NOT_FOR_ME,

    /** Unplayed from the start: its place is forgotten. */
    START_OVER,
}

/**
 * What one tidy-up wrote, kept in memory for its Undo. [previousRows] are the history rows the write
 * replaced (played and start over); [episodes] carry the progress the listener saw.
 */
data class UnfinishedTidyUpUndo(
    val action: UnfinishedTidyUpAction,
    val episodes: List<UnfinishedEpisode>,
    val previousRows: List<ListeningHistoryEntity> = emptyList(),
    /** The play time the tidy-up wrote to each row, by row ID; a row whose time moved since was changed and is left alone. */
    val tidiedPlayedAt: Map<String, Long> = emptyMap(),
)

/**
 * Reads and writes behind Home's tidy-up of unfinished episodes. Every write goes through the
 * listener store, so it reaches every ID of an episode and is pushed with the next sync.
 */
interface UnfinishedEpisodeStore {
    /**
     * Every idle unfinished episode ([UnfinishedEpisodeRules.select]) at [nowMs], oldest first,
     * never one of [excludedEpisodeIds] (the player's episode), under any of its IDs.
     */
    suspend fun idleUnfinished(nowMs: Long, excludedEpisodeIds: Collection<String>): List<UnfinishedEpisode>

    /** The episode the last session restores into the player: the most recently played unfinished one. */
    suspend fun lastSessionEpisodeId(): String?

    /**
     * Applies [action] to [episodes] that are still idle unfinished at [nowMs] (checked in the same
     * transaction) and not one of [excludedEpisodeIds] under any of its IDs; returns what Undo needs,
     * holding only the episodes it changed.
     */
    suspend fun apply(
        action: UnfinishedTidyUpAction,
        episodes: List<UnfinishedEpisode>,
        nowMs: Long,
        excludedEpisodeIds: Collection<String>,
    ): UnfinishedTidyUpUndo

    /** Puts back what [undo] recorded, unless an episode was played or changed since; returns the episodes put back. */
    suspend fun undo(undo: UnfinishedTidyUpUndo, nowMs: Long): List<UnfinishedEpisode>
}

/** Which unfinished episodes the tidy-up counts, and when the automatic clean-up runs. Pure. */
object UnfinishedEpisodeRules {
    private const val DAY_MS = 24L * 60L * 60L * 1_000L

    /** An episode counts as idle once it hasn't been played for this long. */
    const val IDLE_AFTER_MS = 7L * DAY_MS

    /** The automatic clean-up marks an episode played once it hasn't been played for longer than this. */
    const val AUTO_MARK_AFTER_MS = 30L * DAY_MS

    /** The automatic clean-up runs at most once in this long. */
    const val AUTO_RUN_GAP_MS = DAY_MS

    /**
     * Idle unfinished episodes among [rows] (projected history rows, one per episode): started, not
     * finished, not archived, last played at least [IDLE_AFTER_MS] before [nowMs], and not one of
     * [excludedIds] (the episode in the player). Oldest first.
     */
    fun select(rows: List<ListeningHistoryEntity>, nowMs: Long, excludedIds: Set<String>): List<UnfinishedEpisode> = rows
        .asSequence()
        .filter { it.progressMs > 0L && !it.isCompleted && !it.isDismissed }
        .filter { it.lastPlayedAt <= nowMs - IDLE_AFTER_MS }
        .filter { it.episodeId !in excludedIds }
        .distinctBy { it.episodeId }
        .sortedWith(compareBy<ListeningHistoryEntity>({ it.lastPlayedAt }, { it.episodeId }))
        .map { it.toUnfinishedEpisode() }
        .toList()

    /**
     * The episodes the Home card and list count. With the automatic clean-up on, only those idle up
     * to [AUTO_MARK_AFTER_MS]: older ones are the clean-up's.
     */
    fun counted(episodes: List<UnfinishedEpisode>, nowMs: Long, autoCleanupOn: Boolean): List<UnfinishedEpisode> =
        if (autoCleanupOn) episodes.filter { it.lastPlayedAt >= nowMs - AUTO_MARK_AFTER_MS } else episodes

    /** The episodes the automatic clean-up marks played: idle for longer than [AUTO_MARK_AFTER_MS]. */
    fun autoCleanupTargets(episodes: List<UnfinishedEpisode>, nowMs: Long): List<UnfinishedEpisode> =
        episodes.filter { it.lastPlayedAt < nowMs - AUTO_MARK_AFTER_MS }

    /** Time left across [episodes]; an episode of unknown length adds nothing. */
    fun totalRemainingMs(episodes: List<UnfinishedEpisode>): Long = episodes.sumOf { it.remainingMs ?: 0L }

    /** Whether the automatic clean-up may run at [nowMs] after its last run at [lastRunMs] (0: never). A clock set back counts as due. */
    fun isAutoCleanupDue(lastRunMs: Long, nowMs: Long): Boolean = lastRunMs <= 0L || nowMs < lastRunMs || nowMs - lastRunMs >= AUTO_RUN_GAP_MS

    private fun ListeningHistoryEntity.toUnfinishedEpisode() = UnfinishedEpisode(
        episodeId = episodeId,
        podcastId = podcastId,
        title = episodeTitle,
        podcastName = podcastName,
        imageUrl = episodeImageUrl?.takeIf { it.isNotBlank() } ?: podcastImageUrl,
        podcastImageUrl = podcastImageUrl,
        progressMs = progressMs,
        durationMs = durationMs,
        lastPlayedAt = lastPlayedAt,
    )
}
