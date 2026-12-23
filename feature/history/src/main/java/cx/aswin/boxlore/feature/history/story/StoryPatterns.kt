package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsLogic
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * The patterns that are only there when they are clear ([StoryFacts] and [StoryShowRoles] tell the rest of
 * a month): one that isn't there is null, and its card isn't made.
 */
internal object StoryPatterns {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS

    // Nearly always finished

    private const val FINISH_MIN_EPISODES = 3
    private const val FINISH_RATE = 0.8f
    private const val FINISH_SHOWS = 3

    /** The shows nearly always heard to the end, those never left first. */
    fun finishes(data: StoryMonthData): ShowFinishes? {
        val finishers = data.rows.groupBy { it.podcastId }.mapNotNull { (podcastId, rows) -> finishedShow(podcastId, rows, data) }
            .filter { it.episodes.size >= FINISH_MIN_EPISODES && it.finished >= it.episodes.size * FINISH_RATE }
            .sortedWith(compareByDescending<FinishedShow> { it.finished == it.episodes.size }.thenByDescending { it.finished })
            .take(FINISH_SHOWS)
        return finishers.takeIf { it.isNotEmpty() }?.let(::ShowFinishes)
    }

    /** How far each of a show's episodes was played, in the order they were first played; null when too few are known. */
    fun finishedShow(podcastId: String, rows: List<ListeningDayEpisode>, data: StoryMonthData): FinishedShow? {
        val first = rows.groupBy { it.episodeId }.mapValues { (_, played) -> played.minOf { it.localDay } }
        val items = data.known(first.keys.sortedBy { first[it] }) ?: return null
        return FinishedShow(data.show(podcastId, rows.sumOf { it.consumedMs }), items.map(data::played), items.count(data::finished))
    }

    // The biggest binge

    private const val BINGE_EPISODES = 3
    private const val BINGE_MIN_MS = 45 * MINUTE_MS

    /** A binge is a good part of the month's episodes of its show. */
    private const val BINGE_SHARE = 0.4f

    /** The most episodes of [podcastId] in a day, the longest of those when several days tie. */
    fun binge(data: StoryMonthData, podcastId: String): StoryInsight.Binge? {
        val own = data.rows.filter { it.podcastId == podcastId }
        // All of them, also the ones heard in bits of under a minute a day.
        val inMonth = own.distinctBy { it.episodeId }.size
        val (day, rows) = own.filter { it.consumedMs >= MINUTE_MS }.groupBy { it.localDay }.entries
            .filter { (_, rows) -> rows.size >= BINGE_EPISODES && rows.size >= inMonth * BINGE_SHARE && rows.sumOf { heardMs(it, data) } >= BINGE_MIN_MS }
            .maxWithOrNull(compareBy({ it.value.size }, { it.value.sumOf { row -> row.consumedMs } }, { it.key })) ?: return null
        return StoryInsight.Binge(
            strength = (0.4f + rows.size / 12f + 0.3f * rows.size / inMonth).coerceAtMost(1f),
            show = data.show(podcastId, rows.sumOf { it.consumedMs }),
            date = LocalDate.ofEpochDay(day),
            episodes = rows.sortedBy { it.lastListenedAt }.map { BingeEpisode(it.episodeId, data.history[it.episodeId]?.episodeTitle.orEmpty(), heardMs(it, data)) },
            inMonth = inMonth,
        )
    }

    /** What was heard of an episode that day; in a month that wasn't timed, how far it was played. */
    private fun heardMs(row: ListeningDayEpisode, data: StoryMonthData): Long {
        if (data.timed) return row.consumedMs
        val item = data.history[row.episodeId] ?: return row.consumedMs
        return if (InsightsLogic.finished(item)) maxOf(item.durationMs, item.progressMs) else item.progressMs
    }

    private const val SAME_GO_GAP_MS = 5 * MINUTE_MS

    /** The queue moves on within seconds; a listener picking the next episode takes longer. */
    private const val BY_ITSELF_GAP_MS = 30 * 1_000L
    private const val PLAYS_COVER = 0.9f
    private const val NIGHT_FROM = 22
    private const val NIGHT_UNTIL = 7

    /** [binge] with its clock times and order from the day's [plays], or unchanged when they hold too little of it. */
    fun withPlays(binge: StoryInsight.Binge, plays: List<ListeningPlay>, zoneId: ZoneId): StoryInsight.Binge {
        val ids = binge.episodes.mapTo(HashSet()) { it.episodeId }
        val own = plays.filter { it.episodeId in ids && it.consumedMs > 0L }.sortedBy { it.startedAt }
        if (own.mapTo(HashSet()) { it.episodeId } != ids || own.sumOf { it.consumedMs } < binge.episodes.sumOf { it.ms } * PLAYS_COVER) return binge
        val order = own.map { it.episodeId }.distinct()
        val inOneGo = own.zipWithNext().all { (a, b) -> b.startedAt - a.endedAt <= SAME_GO_GAP_MS }
        val start = own.first().startedAt
        // Everything played from the first of them to the last, other episodes too: one picked in between is another tap.
        val between = plays.filter { it.startedAt in start..own.last().startedAt }.sortedBy { it.startedAt }
        val oneTap = inOneGo && !own.first().startedByItself && between.zipWithNext().all { (a, b) -> followedByItself(a, b) }
        val end = own.maxOf { it.endedAt }
        val endHour = Instant.ofEpochMilli(end).atZone(zoneId).hour
        return binge.copy(
            episodes = binge.episodes.sortedBy { order.indexOf(it.episodeId) },
            times = BingeTimes(start, end, inOneGo, oneTap, lateNight = endHour >= NIGHT_FROM || endHour < NIGHT_UNTIL),
        )
    }

    private fun followedByItself(before: ListeningPlay, after: ListeningPlay): Boolean =
        after.startedByItself && before.completed && before.episodeId != after.episodeId && after.startedAt - before.endedAt <= BY_ITSELF_GAP_MS

    // Different shows for different times of day

    private const val PART_MIN_MS = 30 * MINUTE_MS
    private const val PART_SHARE = 0.4f

    fun dayParts(data: StoryMonthData): StoryInsight.DayParts? {
        val leads = DayPart.entries.mapNotNull { part ->
            val total = data.rows.sumOf { it.inPart(part) }
            if (total < PART_MIN_MS) return@mapNotNull null
            val (podcastId, ms) = data.rows.groupBy { it.podcastId }.mapValues { (_, rows) -> rows.sumOf { it.inPart(part) } }.maxBy { it.value }.toPair()
            PartLead(part, data.show(podcastId, ms), total).takeIf { ms >= total * PART_SHARE }
        }.sortedByDescending { it.show.ms }
        val first = leads.firstOrNull() ?: return null
        val second = leads.firstOrNull { it.show.podcastId != first.show.podcastId } ?: return null
        val (earlier, later) = listOf(first, second).sortedBy { it.part }
        val share = (first.show.ms.toFloat() / first.totalMs + second.show.ms.toFloat() / second.totalMs) / 2f
        return StoryInsight.DayParts(score(0.85f, (share - PART_SHARE) / 0.5f), earlier, later)
    }

    // Weekend or weekday

    private const val WEEK_MIN_DAYS = 5
    private const val WEEKEND_FROM = 0.45f
    private const val WEEKDAY_BELOW = 0.12f

    fun week(data: StoryMonthData): StoryInsight.Week? {
        if (!data.timed || data.totalMs < HOUR_MS || data.rows.distinctBy { it.localDay }.size < WEEK_MIN_DAYS) return null
        val perDay = LongArray(7)
        data.rows.forEach { perDay[LocalDate.ofEpochDay(it.localDay).dayOfWeek.value - 1] += it.consumedMs }
        val share = perDay.drop(StoryInsight.WEEKDAYS).sum().toFloat() / data.totalMs
        val strength = when {
            share >= WEEKEND_FROM -> (share - WEEKEND_FROM) / 0.4f
            share <= WEEKDAY_BELOW -> (WEEKDAY_BELOW - share) / WEEKDAY_BELOW
            else -> return null
        }
        return StoryInsight.Week(score(0.75f, strength), weekend = share >= WEEKEND_FROM, perDay.toList(), data.shows.take(1))
    }

    // Short against long episodes

    private const val SHORT_UNDER_MS = 30 * MINUTE_MS
    private const val LONG_FROM_MS = 45 * MINUTE_MS
    private const val LENGTH_MIN_EPISODES = 3
    private const val RATE_APART = 0.3f

    fun length(data: StoryMonthData): StoryInsight.Length? {
        if (!data.timed) return null
        val items = data.episodes.mapNotNull { data.history[it] }.filter { it.durationMs > 0L }.map { LengthEpisode(it.durationMs, data.played(it), data.finished(it)) }
        val short = items.filter { it.durationMs < SHORT_UNDER_MS }
        val long = items.filter { it.durationMs >= LONG_FROM_MS }
        val apart = abs(StoryInsight.rate(short) - StoryInsight.rate(long))
        if (short.size < LENGTH_MIN_EPISODES || long.size < LENGTH_MIN_EPISODES || apart < RATE_APART) return null
        return StoryInsight.Length(score(0.75f, (apart - RATE_APART) / 0.6f), short, long, data.shows.take(1))
    }

    // A show that went quiet

    private const val QUIET_EPISODES = 2
    private const val QUIET_MIN_MS = 30 * MINUTE_MS

    fun wentQuiet(data: StoryMonthData): StoryInsight.WentQuiet? {
        if (!data.timed) return null
        val now = data.shows.mapTo(HashSet()) { it.podcastId }
        val show = data.shows(data.previous).firstOrNull { show ->
            show.podcastId !in now && show.ms >= QUIET_MIN_MS && data.previous.filter { it.podcastId == show.podcastId }.distinctBy { it.episodeId }.size >= QUIET_EPISODES
        } ?: return null
        val last = data.previous.filter { it.podcastId == show.podcastId }.maxWith(compareBy({ it.localDay }, { it.lastListenedAt }))
        val left = data.history[last.episodeId]?.takeIf { it.durationMs > 0L && ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs) }
        return StoryInsight.WentQuiet(
            strength = score(0.65f, show.ms / (5f * HOUR_MS)),
            show = show,
            lastPlayed = LocalDate.ofEpochDay(last.localDay),
            resume = left,
            backSince = data.lastDayOf(show.podcastId)?.let { it > data.month.atEndOfMonth() } == true,
        )
    }

    /** How striking a pattern is: [most] at its clearest, half of it when it only just shows. */
    fun score(most: Float, clearness: Float): Float = most * (0.5f + 0.5f * clearness.coerceIn(0f, 1f))
}
