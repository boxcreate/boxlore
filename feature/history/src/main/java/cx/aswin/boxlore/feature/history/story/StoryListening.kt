package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.PodcastGenres
import cx.aswin.boxlore.feature.history.insights.InsightsLogic
import cx.aswin.boxlore.feature.history.insights.InsightsParts
import cx.aswin.boxlore.feature.history.timeline.HistoryTimelineLogic
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * One month's listening and what came before it, as a story reads it: only episodes played for at
 * least a minute, without boxlore's own briefs or shows without a name.
 */
internal class StoryMonthData(
    val month: YearMonth,
    val rows: List<ListeningDayEpisode>,
    val previous: List<ListeningDayEpisode>,
    private val past: StoryPast,
    /**
     * False for a month from before listening was timed: its rows come from the episode history, one for
     * each episode on the day it was last played, all weighing the same ([StoryListening.EPISODE_MS]).
     */
    val timed: Boolean = true,
) {
    val firstTimed: LocalDate? get() = past.firstTimed
    val history: Map<String, ListeningHistoryItem> get() = past.history
    val totalMs: Long = rows.sumOf { it.consumedMs }
    val previousMs: Long = previous.sumOf { it.consumedMs }
    val episodes: Set<String> = rows.mapTo(LinkedHashSet()) { it.episodeId }
    val listenedDays: Set<Long> = rows.mapTo(LinkedHashSet()) { it.localDay }

    /** The month's shows, the most played first. */
    val shows: List<StoryShow> = shows(rows)

    /** The day before this month each show was last played with its listening timed. */
    val lastTimedBefore: Map<String, LocalDate> by lazy {
        past.timed.filter { it.localDay < month.atDay(1).toEpochDay() }.groupBy { it.podcastId }.mapValues { (_, rows) -> LocalDate.ofEpochDay(rows.maxOf { it.localDay }) }
    }

    /** Every show played before this month, timed or not. */
    private val showsBefore: Set<String> by lazy {
        val start = month.atDay(1).atStartOfDay(past.zoneId).toInstant().toEpochMilli()
        lastTimedBefore.keys + past.history.values.filter { StoryListening.heard(it) && (it.lastPlayedAt < start || it.firstPlayedAt?.let { first -> first < start } == true) }.map { it.podcastId }
    }

    /**
     * The shows first played this month, by a listener who had played others before. The day a show was first
     * played has to be known: a month from before boxlore recorded it has none.
     */
    val newShows: Set<String> by lazy {
        if (showsBefore.isEmpty()) emptySet() else shows.map { it.podcastId }.filterTo(HashSet()) { it !in showsBefore && isInMonth(past.firstPlayed[it] ?: 0L) }
    }

    /** The months before this one whose listening was timed from their start, newest first, each with its rows. */
    val timedMonthsBefore: List<Pair<YearMonth, List<ListeningDayEpisode>>> by lazy {
        past.byMonth.filterKeys { it < month && past.timedFromStart(it) }.mapValues { (_, rows) -> past.counted(rows) }.filterValues { it.isNotEmpty() }.toList().sortedByDescending { it.first }
    }

    /** Whether [month] was timed from its start, so it can be compared with. */
    fun timedFromStart(month: YearMonth): Boolean = past.timedFromStart(month)

    /**
     * [ids] as the history has them; null when it misses more than one in ten. An episode the listener marked as
     * played themselves is not in it, so without those nothing true can be said about finishing.
     */
    fun known(ids: Collection<String>): List<ListeningHistoryItem>? = ids.mapNotNull { history[it] }.takeIf { it.isNotEmpty() && it.size >= ids.size * KNOWN_SHARE }

    /** Whether [item] was finished, by what was heard of it. */
    fun finished(item: ListeningHistoryItem): Boolean = past.finished(item)

    /** The share of an episode that was played: all of it only once [finished], also when its position was moved to the end. */
    fun played(item: ListeningHistoryItem): Float = when {
        finished(item) -> 1f
        item.durationMs <= 0L -> 0f
        // A finished episode's position is back at its start: what was heard of it is known by its listening.
        else -> (maxOf(item.progressMs, if (item.isCompleted) past.heardMs(item) else 0L).toFloat() / item.durationMs).coerceIn(0f, UNFINISHED_MOST)
    }

    fun isInMonth(at: Long): Boolean = YearMonth.from(Instant.ofEpochMilli(at).atZone(past.zoneId)) == month

    /** The day a show was last played, over everything timed. */
    fun lastDayOf(podcastId: String): LocalDate? = past.lastDayOf[podcastId]

    fun genre(podcastId: String): String? = past.genres[podcastId]

    fun shows(of: List<ListeningDayEpisode>): List<StoryShow> =
        of.groupBy { it.podcastId }.map { (id, show) -> show(id, show.sumOf { it.consumedMs }) }.sortedWith(compareByDescending<StoryShow> { it.ms }.thenBy { it.podcastId })

    fun show(podcastId: String, ms: Long): StoryShow = past.names[podcastId]?.copy(ms = ms) ?: StoryShow(podcastId, "", null, ms)

    private companion object {
        const val KNOWN_SHARE = 0.9f

        /** The most of an episode that wasn't finished. */
        const val UNFINISHED_MOST = 0.99f
    }
}

/** Everything the phone knows about the listening, split once for all the months of a story shelf. */
internal class StoryPast(input: StoryInput) {
    val zoneId = input.zoneId
    val history = input.history.associateBy { it.episodeId }
    val names = InsightsParts.showInfo(input.history, input.played).mapValues { (id, meta) -> StoryShow(id, meta.name, meta.imageUrl, 0L) }

    // A show can be filed under several genres: the first is its main one. Genres that mean the same share a name.
    val genres = input.played.mapNotNull { show -> genreName(show.genre)?.let { show.podcastId to it } }.toMap()
    val firstPlayed: Map<String, Long> = input.played.associate { it.podcastId to it.firstPlayedAt }
    val timed = input.listening.filter { it.consumedMs > 0L }
    val firstTimed: LocalDate? = timed.minOfOrNull { it.localDay }?.let(LocalDate::ofEpochDay)
    val lastDayOf = timed.groupBy { it.podcastId }.mapValues { (_, rows) -> LocalDate.ofEpochDay(rows.maxOf { it.localDay }) }
    val byMonth: Map<YearMonth, List<ListeningDayEpisode>> = timed.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.localDay)) }

    /** Timing has to have started by this day of a month, or it holds only part of it. */
    fun timedFromStart(month: YearMonth): Boolean = firstTimed != null && firstTimed <= month.atDay(FULL_FROM_DAY)

    /** Episodes played for at least a minute in those days; boxlore's own briefs say nothing about taste, and a show without a name can't be told about. */
    fun counted(rows: List<ListeningDayEpisode>): List<ListeningDayEpisode> =
        rows.filterNot { HistoryTimelineLogic.isBrief(it.episodeId, it.podcastId) || names[it.podcastId]?.name.isNullOrBlank() }
            .groupBy { it.episodeId }.values.filter { rows -> rows.sumOf { it.consumedMs } >= StoryListening.EPISODE_MS }.flatten()

    private val heard: Map<String, Long> by lazy { timed.groupBy { it.episodeId }.mapValues { (_, rows) -> rows.sumOf { it.consumedMs } } }

    /** All the listening timed for [item], in any month. */
    fun heardMs(item: ListeningHistoryItem): Long = heard[item.episodeId] ?: 0L

    /**
     * Whether [item] was finished. An episode skipped or marked as played also counts as completed, so once all
     * its listening was timed, at least half of it has to have been heard.
     */
    fun finished(item: ListeningHistoryItem): Boolean {
        if (!InsightsLogic.finished(item)) return false
        val start = firstTimed?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli() ?: return true
        val allTimed = item.durationMs > 0L && (item.firstPlayedAt ?: 0L) >= start
        return !allTimed || heardMs(item) * 2 >= item.durationMs
    }

    private fun genreName(filed: String?): String? {
        val first = filed?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() && !PodcastGenres.isPlaceholder(it) } ?: return null
        return PodcastGenres.canonicalize(first) ?: first
    }

    private companion object {
        const val FULL_FROM_DAY = 7
    }
}

/** The listening of every month: timed by the day where it was, else told by the episodes of the history. */
internal class StoryListening(input: StoryInput) {
    private val past = StoryPast(input)

    /** The episodes the history knows were played, each on the last day it was. */
    private val played: Map<YearMonth, List<ListeningDayEpisode>> by lazy {
        reallyPlayed(input.history).map { item ->
            countedOnce(Instant.ofEpochMilli(item.lastPlayedAt).atZone(input.zoneId).toLocalDate().toEpochDay(), item.episodeId, item.podcastId, item.lastPlayedAt)
        }.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.localDay)) }
    }

    /** Every month with something played. */
    val months: Set<YearMonth> get() = past.byMonth.keys + played.keys

    fun month(month: YearMonth): StoryMonthData? {
        val timed = past.counted(past.byMonth[month].orEmpty())
        val fromHistory = past.counted(played[month].orEmpty())
        // Timing that began late in a month holds only its end, unless the history knows of nothing else played in it.
        val timedIds = timed.mapTo(HashSet()) { it.episodeId }
        val isTimed = timed.isNotEmpty() && (past.timedFromStart(month) || fromHistory.all { it.episodeId in timedIds })
        val rows = if (isTimed) timed else withTimed(fromHistory, timed)
        if (rows.isEmpty()) return null
        val before = month.minusMonths(1)
        return StoryMonthData(month, rows, past.counted((if (isTimed) past.byMonth else played)[before].orEmpty()), past, isTimed)
    }

    /** The days in [range], against the days in [before]; null when nothing was timed yet. */
    fun days(range: ClosedRange<LocalDate>, before: ClosedRange<LocalDate>?): StoryMonthData? {
        if (past.firstTimed == null) return null
        val within = { days: ClosedRange<LocalDate> -> past.counted(past.timed.filter { LocalDate.ofEpochDay(it.localDay) in days }) }
        return StoryMonthData(YearMonth.from(range.endInclusive), within(range), before?.let(within).orEmpty(), past)
    }

    /** [fromHistory] with the episodes only [timed] knows were played that month: the history has them on a later day. */
    private fun withTimed(fromHistory: List<ListeningDayEpisode>, timed: List<ListeningDayEpisode>): List<ListeningDayEpisode> {
        val known = fromHistory.mapTo(HashSet()) { it.episodeId }
        return fromHistory + timed.filterNot { it.episodeId in known }.groupBy { it.episodeId }.values.map { rows -> rows.maxBy { it.localDay }.let { countedOnce(it.localDay, it.episodeId, it.podcastId, it.lastListenedAt) } }
    }

    /** An episode of a month that wasn't timed: only that it was played, and when last. */
    private fun countedOnce(day: Long, episodeId: String, podcastId: String, at: Long) =
        ListeningDayEpisode(day, episodeId, podcastId, consumedMs = EPISODE_MS, sessionCount = 1, lastListenedAt = at)

    internal companion object {
        /** Listeners play at most this many times faster than an episode was recorded. */
        private const val FASTEST = 4

        /**
         * [history] without the episodes that were only marked as played, which old months hold many of: marked
         * many at once, they carry times no listening could, within a minute of each other or sooner after
         * another episode than they take to hear. An episode whose first play is known too was really played,
         * however soon after another it ended. The history of older versions knows no first play, so two episodes
         * finished within a minute can't be told from two that were marked: both are left out, as a story had
         * better miss an episode than tell of one that was never heard.
         */
        fun reallyPlayed(history: List<ListeningHistoryItem>): List<ListeningHistoryItem> {
            val items = history.filter { it.lastPlayedAt > 0L && heard(it) }.sortedBy { it.lastPlayedAt }
            return items.filterIndexed { index, item ->
                val since = items.getOrNull(index - 1)?.let { item.lastPlayedAt - it.lastPlayedAt } ?: Long.MAX_VALUE
                val until = items.getOrNull(index + 1)?.let { it.lastPlayedAt - item.lastPlayedAt } ?: Long.MAX_VALUE
                !item.isCompleted || playedSinceBefore(item) || minOf(since, until) >= EPISODE_MS && since >= item.durationMs / FASTEST
            }
        }

        /** Whether [item] was first played a while before it was last; marking an episode as played sets no first play. */
        private fun playedSinceBefore(item: ListeningHistoryItem): Boolean = item.firstPlayedAt.let { it != null && it > 0L && item.lastPlayedAt - it >= EPISODE_MS }

        /** An episode counts from a minute on; in a month that wasn't timed, each weighs exactly that. */
        const val EPISODE_MS = 60_000L

        /** Whether the history says [item] was really played, not only started. */
        fun heard(item: ListeningHistoryItem): Boolean = InsightsLogic.finished(item) || item.progressMs >= EPISODE_MS
    }
}
