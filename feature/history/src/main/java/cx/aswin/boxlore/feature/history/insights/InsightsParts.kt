package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import cx.aswin.boxlore.feature.history.timeline.HistoryCalendarLogic
import cx.aswin.boxlore.feature.history.timeline.HistoryTimelineLogic
import java.time.LocalDate
import java.time.YearMonth

/** The Insights cards' parts ([InsightsLogic.build]): the streak, the month, records, what was left hanging, and the little-data state. */
internal object InsightsParts {
    const val TOP_SHOWS = 5
    private const val SHOWS_BY_EPISODES = 3
    private val MILESTONES = listOf(10, 25, 50, 100, 200, 300, 500, 1_000)
    private const val MILESTONE_STEP_AFTER = 500

    internal data class ShowMeta(val name: String, val imageUrl: String?)

    fun showInfo(history: List<ListeningHistoryItem>, played: List<ListeningPlayedShow>): Map<String, ShowMeta> {
        val fromHistory = history.groupBy { it.podcastId }.mapValues { (_, rows) -> rows.maxBy { it.lastPlayedAt }.let { ShowMeta(known(it.podcastName), it.podcastImageUrl ?: it.episodeImageUrl) } }
        val fromPlayed = played.associate { it.podcastId to ShowMeta(known(it.podcastName), it.imageUrl) }
        return fromPlayed + fromHistory.mapValues { (id, meta) -> meta.copy(name = meta.name.ifBlank { fromPlayed[id]?.name.orEmpty() }, imageUrl = meta.imageUrl ?: fromPlayed[id]?.imageUrl) }
    }

    /** What a show is saved as while its name isn't known yet. */
    private val PLACEHOLDER_NAMES = setOf("Loading...", "Unknown Podcast", "Unknown")

    private fun known(name: String): String = if (name in PLACEHOLDER_NAMES) "" else name

    /** The streak up to today or yesterday, over all [days] with listening. */
    fun streak(days: Set<LocalDate>, today: LocalDate): Streak {
        val last = listOf(today, today.minusDays(1)).firstOrNull { it in days }
        val current = last?.let { end -> generateSequence(end) { it.minusDays(1) }.takeWhile { it in days }.toSet() }.orEmpty()
        val best = InsightsLogic.longestRun(days - current)?.first ?: 0
        val state = when {
            current.isEmpty() -> StreakState.BROKEN
            last != today -> StreakState.WAITING
            current.size > best -> StreakState.LONGEST
            current.size == best -> StreakState.LEVEL
            else -> StreakState.BEHIND
        }
        return Streak(current.size, best, state, (WEEK - 1 downTo 0L).map { today.minusDays(it) }.map { StreakDay(it, it in days) })
    }

    private const val WEEK = 7L

    fun month(input: InsightsLogic.Input): MonthDays {
        val month = YearMonth.from(input.today)
        val info = showInfo(input.history, input.playedShows)
        val byDay = input.listening.filter { it.consumedMs > 0L }.groupBy { LocalDate.ofEpochDay(it.localDay) }.filterKeys { YearMonth.from(it) == month }
        val listened = byDay.mapValues { (_, rows) -> rows.sumOf { it.consumedMs } }
        // One or two days say nothing about which of them was big.
        val big = listened.maxByOrNull { it.value }?.takeIf { listened.size >= BIG_DAY_FROM_DAYS }?.let { (date, ms) ->
            val shows = byDay.getValue(date).groupBy { it.podcastId }.mapValues { (_, rows) -> rows.sumOf { it.consumedMs } }
            val (top, topMs) = shows.maxBy { it.value }
            BigDay(date, ms, info[top]?.name?.takeIf { it.isNotBlank() && topMs * 2 >= ms }, shows.size)
        }
        return MonthDays(month, HistoryCalendarLogic.cells(month), listened, big)
    }

    private const val BIG_DAY_FROM_DAYS = 3

    fun records(inPeriod: List<ListeningDayEpisode>, finished: Int): Records {
        val most = inPeriod.filter { it.consumedMs > 0L }.groupBy { it.localDay }.values.maxOfOrNull { rows -> rows.distinctBy { it.episodeId }.size } ?: 0
        return Records(if (most > 1) most else 0, milestone(finished))
    }

    /** The last [LEFT_HANGING] episodes left partway, newest first; boxlore's own briefs aren't worth going back for. */
    fun leftHanging(history: List<ListeningHistoryItem>): LeftHanging {
        val going = history.filter { ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs) && !HistoryTimelineLogic.isBrief(it) }
        return LeftHanging(going.sortedByDescending { it.lastPlayedAt }.take(LEFT_HANGING).map(HistoryTimelineLogic::episodeOf), going.size)
    }

    private const val LEFT_HANGING = 3

    fun milestone(finished: Int): FinishedMilestone {
        val next = MILESTONES.firstOrNull { it > finished } ?: ((finished / MILESTONE_STEP_AFTER) + 1) * MILESTONE_STEP_AFTER
        return FinishedMilestone(finished, next)
    }

    fun early(input: InsightsLogic.Input, timedDays: Collection<LocalDate>): EarlyInsights {
        val month = YearMonth.from(input.today)
        val shows =
            input.history.groupBy { it.podcastId }.map { (podcastId, rows) ->
                val latest = rows.maxBy { it.lastPlayedAt }
                ShowByEpisodes(
                    podcastId = podcastId,
                    name = latest.podcastName,
                    imageUrl = latest.podcastImageUrl ?: latest.episodeImageUrl,
                    episodes = rows.size,
                    finished = rows.count { InsightsLogic.finished(it) },
                    isBrief = rows.all { HistoryTimelineLogic.isBrief(it) },
                )
            }.sortedWith(compareByDescending<ShowByEpisodes> { it.episodes }.thenByDescending { it.finished })
        val timingSince = timedDays.minOrNull()
        val firstPlay = input.history.minOfOrNull { InsightsLogic.date(it.firstPlayedAt?.takeIf { at -> at > 0L } ?: it.lastPlayedAt, input.zoneId) }
        return EarlyInsights(
            finished = input.history.count { InsightsLogic.finished(it) },
            inProgress = input.history.count { ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs) },
            // Days with timed listening count too: an episode heard over several days was last played on one.
            playedDaysThisMonth = (input.history.map { InsightsLogic.date(it.lastPlayedAt, input.zoneId) } + timedDays).filter { YearMonth.from(it) == month }.distinct().size,
            timingSince = timingSince,
            showsByEpisodes = shows.take(SHOWS_BY_EPISODES),
            timedDays = timedDays.size,
            timedDaysNeeded = (InsightsLogic.TIMED_DAYS_FOR_INSIGHTS - timedDays.size).coerceAtLeast(0),
            historyBeforeTiming = firstPlay != null && (timingSince == null || firstPlay < timingSince),
        )
    }
}
