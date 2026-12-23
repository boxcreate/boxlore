package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import cx.aswin.boxlore.feature.history.story.StoryInput
import cx.aswin.boxlore.feature.history.story.StoryLogic
import cx.aswin.boxlore.feature.history.story.StoryPatterns
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What the Insights tab tells about a period, from the whole history, every phone's timed listening
 * per day and episode, and the played shows' genres. Pure, for JVM tests; its parts are in
 * [InsightsParts], [InsightsClock] and [InsightsGenres], and the monthly story's own patterns.
 */
object InsightsLogic {
    /** Timed days needed before insights replace the little-data state. */
    const val TIMED_DAYS_FOR_INSIGHTS = 5

    /** The period before counts as timed when timing began at most this many days into it. */
    private const val PREVIOUS_MISSING_DAYS = 6L

    data class Input(
        val history: List<ListeningHistoryItem>,
        val listening: List<ListeningDayEpisode>,
        val playedShows: List<ListeningPlayedShow>,
        val period: ListeningPeriod,
        val today: LocalDate,
        val zoneId: ZoneId,
        /** The period's listening in each hour of the day, midnight first; empty when it isn't known. */
        val hours: List<Long> = emptyList(),
    )

    fun build(input: Input): InsightsContent {
        val timedDays = timedDays(input.listening)
        val range = periodRange(input.period, input.today, timedDays.firstOrNull())
        val before = previousRange(input.period, range, timedDays.firstOrNull())
        val inPeriod = input.listening.within(range)
        val data = StoryLogic.periodData(range, before, StoryInput(input.history, input.listening, input.playedShows, input.zoneId))
        return InsightsContent(
            early = InsightsParts.early(input, timedDays),
            hasEnoughTiming = timedDays.size >= TIMED_DAYS_FOR_INSIGHTS,
            clock = InsightsClock.of(inPeriod, input.hours, data),
            time = TimeListened(
                totalMs = inPeriod.sumOf { it.consumedMs },
                perDayMs = inPeriod.sumOf { it.consumedMs } / days(range),
                previousMs = before?.let { input.listening.within(it).sumOf { row -> row.consumedMs } },
            ),
            streak = InsightsParts.streak(timedDays, input.today),
            genres = data?.let { InsightsGenres.of(it, comparable = before != null) },
            topShows = data?.shows.orEmpty().take(InsightsParts.TOP_SHOWS),
            month = InsightsParts.month(input),
            records = InsightsParts.records(inPeriod, input.history.count { finished(it) }),
            finishes = data?.let(StoryPatterns::finishes),
            leftHanging = InsightsParts.leftHanging(input.history),
        )
    }

    /** The days in [period] today, for reading what else is known about them ([Input.hours]). */
    fun periodDays(period: ListeningPeriod, today: LocalDate, listening: List<ListeningDayEpisode>): ClosedRange<LocalDate> =
        periodRange(period, today, timedDays(listening).firstOrNull())

    private fun timedDays(listening: List<ListeningDayEpisode>) = listening.filter { it.consumedMs > 0L }.mapTo(sortedSetOf<LocalDate>()) { LocalDate.ofEpochDay(it.localDay) }

    private fun List<ListeningDayEpisode>.within(range: ClosedRange<LocalDate>) = filter { LocalDate.ofEpochDay(it.localDay) in range }

    /**
     * The period's days, today last: 7, 30 or 180 days, or from the first timed day for All. A first
     * timed day after today (a clock change, or a phone in a timezone ahead) starts All today.
     */
    fun periodRange(period: ListeningPeriod, today: LocalDate, firstTimedDay: LocalDate?): ClosedRange<LocalDate> = when (period) {
        ListeningPeriod.DAYS_7 -> today.minusDays(6)..today
        ListeningPeriod.DAYS_30 -> today.minusDays(29)..today
        ListeningPeriod.DAYS_180 -> today.minusDays(179)..today
        ListeningPeriod.ALL -> minOf(firstTimedDay ?: today, today)..today
    }

    /** As many days just before [range], when listening was timed nearly from their start; else there is nothing fair to compare with. */
    fun previousRange(period: ListeningPeriod, range: ClosedRange<LocalDate>, firstTimedDay: LocalDate?): ClosedRange<LocalDate>? {
        if (period == ListeningPeriod.ALL || firstTimedDay == null) return null
        val length = days(range)
        val before = range.start.minusDays(length)..range.start.minusDays(1)
        val missing = minOf(PREVIOUS_MISSING_DAYS, length / 7)
        return before.takeIf { firstTimedDay <= before.start.plusDays(missing) }
    }

    private fun days(range: ClosedRange<LocalDate>): Long = (ChronoUnit.DAYS.between(range.start, range.endInclusive) + 1).coerceAtLeast(1L)

    /** The longest run of consecutive [days]: its length, first and last day. */
    fun longestRun(days: Collection<LocalDate>): Triple<Int, LocalDate, LocalDate>? {
        val sorted = days.toSortedSet().toList()
        if (sorted.isEmpty()) return null
        var best = Triple(1, sorted.first(), sorted.first())
        var start = sorted.first()
        for (index in 1 until sorted.size) {
            if (sorted[index] != sorted[index - 1].plusDays(1)) start = sorted[index]
            val length = ChronoUnit.DAYS.between(start, sorted[index]).toInt() + 1
            if (length > best.first) best = Triple(length, start, sorted[index])
        }
        return best
    }

    internal fun finished(row: ListeningHistoryItem): Boolean = ListeningCompletionLogic.isCompleted(row.isCompleted, row.progressMs, row.durationMs)

    internal fun date(epochMs: Long, zoneId: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
}
