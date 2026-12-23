package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.feature.history.insights.DayPart
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

/** What a month tells about when the listener listens, and how much against their own usual month. */
internal object StoryTimeFacts {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS

    /** Enough days to tell the biggest of them. */
    private const val SOME_DAYS = 4

    /** This month's listening against the average of the months before it. */
    fun usual(data: StoryMonthData): StoryInsight? {
        val before = data.timedMonthsBefore.map { (_, rows) -> rows.sumOf { it.consumedMs } }
        if (!data.timed || !data.timedFromStart(data.month) || before.isEmpty()) return null
        val usual = before.average().toFloat()
        val apart = abs(data.totalMs - usual)
        if (apart < HOUR_MS) return null
        return StoryInsight.Compared(apart / maxOf(data.totalMs.toFloat(), usual) * StoryTypical.confidence(data.episodes.size), ComparedKind.USUAL, data.totalMs.toFloat(), usual, data.shows.take(1))
    }

    /** The time of day has to be known for nearly all the listening, as the card counts it against all of it. */
    private const val PARTS_KNOWN = 0.8f

    /** Six listened days say enough about a habit. */
    private const val HABIT_DAYS = 6f

    private const val CLOCK_DAYS = 3

    fun dayClock(data: StoryMonthData): StoryInsight? {
        // An evening or two don't make an evening listener.
        if (data.listenedDays.size < CLOCK_DAYS) return null
        val parts = parts(data.rows)
        if (parts.sum() < data.totalMs * PARTS_KNOWN || parts.sum() <= 0L) return null
        val shares = parts.shares()
        val at = shares.indices.maxBy { shares[it] - StoryTypical.PARTS[it] }
        // "A night listener" listens at night more than at any other time.
        if (shares[at] < shares.max()) return null
        val part = DayPart.entries[at]
        val show = data.shows(data.rows).maxBy { show -> data.rows.filter { it.podcastId == show.podcastId }.sumOf { it.inPart(part) } }
        val strength = (1.6f * (shares[at] - StoryTypical.PARTS[at])).coerceIn(0f, 1f) * (data.listenedDays.size / HABIT_DAYS).coerceAtMost(1f)
        return StoryInsight.DayClock(strength, part, shares, parts[at], data.totalMs, show)
    }

    private const val WEEKDAY_TIMES = 3

    /** One weekday with far more listening than the others, on at least three of them. */
    fun weekday(data: StoryMonthData): StoryInsight? {
        if (!data.timed) return null
        val days = data.rows.groupBy { LocalDate.ofEpochDay(it.localDay).dayOfWeek }
        val perDay = DayOfWeek.entries.map { day -> days[day].orEmpty().sumOf { it.consumedMs } }
        val day = days.filterValues { rows -> rows.distinctBy { it.localDay }.size >= WEEKDAY_TIMES }.keys.maxByOrNull { perDay[it.value - 1] } ?: return null
        val share = perDay[day.value - 1].toFloat() / data.totalMs
        if (share <= StoryTypical.WEEKDAY.median || perDay[day.value - 1] < perDay.max()) return null
        return StoryInsight.Week((StoryTypical.WEEKDAY.above(share) + share) / 2f, weekend = false, perDay, data.shows.take(1), day)
    }

    private const val BIG_DAY_MIN_MS = 45 * MINUTE_MS

    fun bigDay(data: StoryMonthData): StoryInsight? {
        val byDay = data.rows.groupBy { it.localDay }
        val (day, rows) = byDay.maxBy { (_, rows) -> rows.sumOf { it.consumedMs } }
        val ms = rows.sumOf { it.consumedMs }
        if (!data.timed || byDay.size < SOME_DAYS || ms < BIG_DAY_MIN_MS) return null
        val peak = StoryTypical.PEAK.above(ms * byDay.size.toFloat() / data.totalMs)
        val show = data.shows(rows).first()
        return StoryInsight.BigDay(
            strength = (peak + StoryTypical.BIG_DAY.rank(ms.toFloat() / HOUR_MS)) / 2f * (byDay.size / HABIT_DAYS).coerceAtMost(1f),
            date = LocalDate.ofEpochDay(day),
            perDay = (1..data.month.lengthOfMonth()).map { date -> byDay[data.month.atDay(date).toEpochDay()].orEmpty().sumOf { it.consumedMs } },
            show = show,
            episodes = rows.filter { it.podcastId == show.podcastId }.distinctBy { it.episodeId }.size,
        )
    }
}
