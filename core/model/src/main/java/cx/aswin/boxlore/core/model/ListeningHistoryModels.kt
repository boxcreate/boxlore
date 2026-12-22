package cx.aswin.boxlore.core.model

/**
 * UI/domain-facing listening history row. Room entities stay behind the playback boundary.
 */
data class ListeningHistoryItem(
    val episodeId: String,
    val podcastId: String,
    val episodeTitle: String,
    val episodeImageUrl: String?,
    val podcastImageUrl: String?,
    val episodeAudioUrl: String?,
    val podcastName: String,
    val progressMs: Long,
    val durationMs: Long,
    val isCompleted: Boolean,
    val isLiked: Boolean,
    val lastPlayedAt: Long,
    val enclosureType: String? = null,
    val episodeDescription: String? = null,
    /** First play: null when not known yet, 0 when before boxlore recorded it, else epoch ms. */
    val firstPlayedAt: Long? = null,
    /** First finish by listening: null when not known, 0 when before boxlore recorded it, else epoch ms. */
    val finishedAt: Long? = null,
    /** The archive decision as stored (0 never, positive archived at, negative brought back at), so a history Undo keeps it. */
    val dismissedAt: Long = 0L,
)

enum class ListeningPeriod {
    DAYS_7,
    DAYS_30,
    DAYS_180,
    ALL,
}

enum class ListeningTimeBucket {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT,
}

data class ListeningTopShow(
    val podcastId: String,
    val podcastName: String,
    val podcastImageUrl: String?,
    val consumedMs: Long,
    val sessionCount: Int,
)

/** One local calendar day's listening total for activity charts. */
data class ListeningDayActivity(val localDay: Long, val consumedMs: Long,)

/**
 * Timed listening of one episode on one local day, summed over every phone's sessions and daily
 * summaries (Room v40): what Listening History shows as a day's, a month's and a show's time.
 *
 * @property localDay the local calendar day, as an epoch day
 * @property lastListenedAt when that day's listening of the episode ended, epoch ms
 */
data class ListeningDayEpisode(
    val localDay: Long,
    val episodeId: String,
    val podcastId: String,
    val consumedMs: Long,
    val sessionCount: Int,
    val lastListenedAt: Long,
    val morningMs: Long = 0L,
    val afternoonMs: Long = 0L,
    val eveningMs: Long = 0L,
    val nightMs: Long = 0L,
    /** The longest single sitting known: a session's time, or a summed day of one session; 0 when not known. */
    val longestSessionMs: Long = 0L,
    /** Where the listening was heard (Room v40 sessions, v41 summaries); all 0 when not known. */
    val speakerMs: Long = 0L,
    val headphonesMs: Long = 0L,
    val bluetoothMs: Long = 0L,
    val carMs: Long = 0L,
    val castMs: Long = 0L,
    /** Listening started from Lore or the Smart Queue, and of episodes out a week or less; known where an output is. */
    val loreMs: Long = 0L,
    val smartQueueMs: Long = 0L,
    val newReleaseMs: Long = 0L,
    /**
     * Listening of episodes with a known release date (Room v40 sessions, v42 summaries); 0 when not
     * known. Where it is known, [newReleaseMs] is part of it.
     */
    val releaseKnownMs: Long = 0L,
) {
    /** The listening heard on a known output: the part whose details (output, source, release) are known. */
    val outputKnownMs: Long get() = speakerMs + headphonesMs + bluetoothMs + carMs + castMs

    /** Of [newReleaseMs], what counts against [releaseKnownMs]: none while that isn't known. */
    val newOfReleaseKnownMs: Long get() = if (releaseKnownMs > 0L) minOf(newReleaseMs, releaseKnownMs) else 0L
}

/**
 * One play of an episode on one phone, from play to pause, with its clock times (epoch ms).
 *
 * @property startedByItself the queue moved on to it, rather than the listener picking it
 */
data class ListeningPlay(
    val episodeId: String,
    val podcastId: String,
    val startedAt: Long,
    val endedAt: Long,
    val consumedMs: Long,
    val completed: Boolean,
    val startedByItself: Boolean,
)

/** A show the listener played (Room v40 `played_shows`), with its genre when known. */
data class ListeningPlayedShow(
    val podcastId: String,
    val podcastName: String,
    val imageUrl: String?,
    val genre: String?,
    val firstPlayedAt: Long,
    val lastPlayedAt: Long,
)

data class ListeningInsightSummary(
    val period: ListeningPeriod,
    val trackingSinceEpochMs: Long?,
    /** Seek-excluding consumed audio from sessions/rollups (precise). */
    val totalConsumedMs: Long,
    val previousPeriodConsumedMs: Long,
    /**
     * Progress-based library estimate used only when precise session data is not yet available.
     * Never mixed into [totalConsumedMs].
     */
    val estimatedLibraryMs: Long = 0L,
    val completedCount: Int,
    val inProgressCount: Int,
    val likedCount: Int,
    val sessionCount: Int,
    val averageSessionMs: Long,
    val longestSessionMs: Long,
    val streakDays: Int,
    val activeDaysInPeriod: Int,
    val peakBucket: ListeningTimeBucket?,
    val morningMs: Long,
    val afternoonMs: Long,
    val eveningMs: Long,
    val nightMs: Long,
    val topShow: ListeningTopShow?,
    /** Per-day totals for the selected period (precise when available, else estimated). */
    val dailyActivity: List<ListeningDayActivity> = emptyList(),
    /** True when at least one precise session/rollup contributes to listening time. */
    val hasEnoughData: Boolean,
)

/** Snapshot of analytics rows for snackbar undo after per-episode history removal. */
data class ListeningSessionSnapshot(
    val sessionId: String,
    val episodeId: String,
    val podcastId: String,
    val startedAt: Long,
    val endedAt: Long,
    val consumedMs: Long,
    val completed: Boolean,
    val localDay: Long,
    val timeBucket: Int,
    val deviceId: String? = null,
    val wallMs: Long? = null,
    val source: String? = null,
    val output: String? = null,
    val episodePublishedAt: Long? = null,
)

data class ListeningRollupSnapshot(
    val localDay: Long,
    val episodeId: String,
    val podcastId: String,
    val consumedMs: Long,
    val sessionCount: Int,
    val completionCount: Int,
    val lastListenedAt: Long,
    val morningMs: Long,
    val afternoonMs: Long,
    val eveningMs: Long,
    val nightMs: Long,
    val deviceId: String = "",
    val wallMs: Long = 0L,
    /** The summary's richer totals (Room v41), so Undo puts them back; 0 when not known. */
    val longestSessionMs: Long = 0L,
    val speakerMs: Long = 0L,
    val headphonesMs: Long = 0L,
    val bluetoothMs: Long = 0L,
    val carMs: Long = 0L,
    val castMs: Long = 0L,
    val loreMs: Long = 0L,
    val smartQueueMs: Long = 0L,
    val newReleaseMs: Long = 0L,
    /** The time with a known release date (Room v42); 0 when not known. */
    val releaseKnownMs: Long = 0L,
)

/**
 * One removed history row exactly as it was stored, so Undo puts it back unchanged: the like and
 * completion decision times and how the episode was completed decide an episode's state across
 * its IDs, and [ListeningHistoryItem] doesn't carry them.
 *
 * Added in P4 of the own-episode-IDs plan (plan section 8, history removal across IDs).
 */
data class ListeningHistoryRowSnapshot(
    val item: ListeningHistoryItem,
    val likedAt: Long,
    val isDirty: Boolean,
    val syncedAt: Long,
    val isManualCompletion: Boolean,
    val isBulkCompletion: Boolean,
)

/**
 * An episode's like, completion and archive settings shared by its stored IDs, removed with its history
 * and put back by Undo.
 *
 * Added in P4 of the own-episode-IDs plan (plan section 8, history removal across IDs).
 */
data class ListeningGroupStateSnapshot(
    val podcastId: String,
    val catalogKey: String,
    val likedAt: Long,
    val likeClearedAt: Long,
    val completedAt: Long,
    val completeClearedAt: Long,
    val version: Long,
    val dismissedAt: Long = 0L,
    val dismissClearedAt: Long = 0L,
)

/**
 * What removing one episode from history took away, so Undo can put it back.
 *
 * @property item the removed row the listener chose
 * @property sessions listening sessions of every removed row
 * @property rollups daily listening totals of every removed row
 * @property rows when the episode is stored under several IDs, every removed row (including
 *   [item]'s) exactly as stored, so Undo restores them unchanged; empty for an episode stored
 *   under one ID, whose Undo writes [item] back as before (own-episode-IDs P4, plan section 8)
 * @property groupState the episode's shared like and completion settings, removed with its rows
 */
data class ListeningHistoryRemoval(
    val item: ListeningHistoryItem,
    val sessions: List<ListeningSessionSnapshot> = emptyList(),
    val rollups: List<ListeningRollupSnapshot> = emptyList(),
    val rows: List<ListeningHistoryRowSnapshot> = emptyList(),
    val groupState: ListeningGroupStateSnapshot? = null,
)

object ListeningCompletionLogic {
    fun isCompleted(isCompleted: Boolean, progressMs: Long, durationMs: Long,): Boolean = isCompleted || (durationMs > 0 && progressMs > durationMs * 0.9f)

    fun isInProgress(isCompleted: Boolean, progressMs: Long, durationMs: Long,): Boolean = !isCompleted(isCompleted, progressMs, durationMs) && progressMs > 0
}
