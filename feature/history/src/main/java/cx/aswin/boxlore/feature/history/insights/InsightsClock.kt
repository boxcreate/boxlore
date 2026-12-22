package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.feature.history.story.StoryMonthData
import cx.aswin.boxlore.feature.history.story.StoryShow

/** When in the day a period's listening falls ([ListeningClock]). */
internal object InsightsClock {
    private const val HOURS = 24

    /** The hours of plays have to hold this much of the period's listening to stand for all of it. */
    private const val HOURS_COVER = 0.8f

    /** A part of the day names the listener from this share of the listening. */
    private const val LEADS_FROM = 0.35f

    private val AFTER_MIDNIGHT = 0..4
    private val PART_HOURS = mapOf(
        DayPart.MORNING to (5..10).toList(),
        DayPart.AFTERNOON to (11..16).toList(),
        DayPart.EVENING to (17..21).toList(),
        DayPart.NIGHT to listOf(22, 23) + AFTER_MIDNIGHT,
    )

    /** From the period's [rows] and its listening by the hour ([hours], empty when unknown); null without listening. */
    fun of(rows: List<ListeningDayEpisode>, hours: List<Long>, data: StoryMonthData?): ListeningClock? {
        val total = rows.sumOf { it.consumedMs }
        val exact = total > 0L && hours.size == HOURS && hours.sum() >= total * HOURS_COVER
        val day = if (exact) exactDay(hours) else roughDay(rows)
        if (day.timed <= 0L) return null
        val lead = lead(day)
        val curve = smooth(day.perHour)
        // Known hours have a busiest one, wherever it falls; otherwise it's somewhere in the part that leads.
        val peak = (if (exact) curve.indices.toList() else lead.hours).maxBy { curve[it] }
        val most = curve.max()
        return ListeningClock(
            curve = curve.map { it / most },
            kind = lead.kind,
            kindMs = lead.ms,
            peakHour = peak.takeIf { exact },
            centerHour = if (exact || lead.kind == ClockKind.ALL_DAY) peak else lead.hours[lead.hours.size / 2],
            top = data?.let { top(it, partOf(peak)) },
        )
    }

    /** A period's listening by part of the day and by the hour, and how much of it was after midnight. */
    private class DayListening(val parts: Map<DayPart, Long>, val perHour: List<Float>, val afterMidnight: Long) {
        val timed = parts.values.sum()
    }

    /** The time of day that names the listener, the listening known to fall in it and its hours. */
    private class Lead(val kind: ClockKind, val ms: Long, val hours: List<Int>)

    private fun exactDay(hours: List<Long>) = DayListening(
        parts = PART_HOURS.mapValues { (_, within) -> within.sumOf { hours[it] } },
        perHour = hours.map { it.toFloat() },
        afterMidnight = AFTER_MIDNIGHT.sumOf { hours[it] },
    )

    /** Without the hours, each part of the day is spread evenly over its own. */
    private fun roughDay(rows: List<ListeningDayEpisode>): DayListening {
        val parts = DayPart.entries.associateWith { part -> rows.sumOf { it.inPart(part) } }
        val perHour = (0 until HOURS).map { hour -> partOf(hour).let { parts.getValue(it).toFloat() / PART_HOURS.getValue(it).size } }
        return DayListening(parts, perHour, afterMidnight = 0L)
    }

    private fun lead(day: DayListening): Lead {
        val (part, ms) = day.parts.maxBy { it.value }
        val share = ms.toFloat() / day.timed
        val midnight = day.afterMidnight.toFloat() / day.timed
        return when {
            share < LEADS_FROM -> Lead(ClockKind.ALL_DAY, day.timed, (0 until HOURS).toList())
            part == DayPart.NIGHT && midnight >= LEADS_FROM -> Lead(ClockKind.MIDNIGHT, day.afterMidnight, AFTER_MIDNIGHT.toList())
            else -> Lead(ClockKind.valueOf(part.name), ms, PART_HOURS.getValue(part))
        }
    }

    private fun top(data: StoryMonthData, part: DayPart): StoryShow? =
        data.rows.groupBy { it.podcastId }.mapValues { (_, rows) -> rows.sumOf { it.inPart(part) } }.filterValues { it > 0L }.maxByOrNull { it.value }?.let { (id, ms) -> data.show(id, ms) }

    private fun partOf(hour: Int): DayPart = PART_HOURS.entries.first { hour in it.value }.key

    /** [hours] as a soft curve around the clock: each hour leans on the ones beside it. */
    private fun smooth(hours: List<Float>): List<Float> {
        var curve = hours
        repeat(SMOOTHING) {
            val last = curve
            curve = last.indices.map { SIDE * last[(it + HOURS - 1) % HOURS] + MIDDLE * last[it] + SIDE * last[(it + 1) % HOURS] }
        }
        return curve
    }

    private const val SMOOTHING = 3
    private const val SIDE = 0.27f
    private const val MIDDLE = 0.46f

    private fun ListeningDayEpisode.inPart(part: DayPart): Long = when (part) {
        DayPart.MORNING -> morningMs
        DayPart.AFTERNOON -> afternoonMs
        DayPart.EVENING -> eveningMs
        DayPart.NIGHT -> nightMs
    }
}
