package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsLogic
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/**
 * One month's listening and the one before's, as the patterns read it: only episodes played for at
 * least a minute, without boxlore's own briefs.
 */
internal class StoryMonthData(
    val month: YearMonth,
    val rows: List<ListeningDayEpisode>,
    val previous: List<ListeningDayEpisode>,
    /** The first day any listening was timed. */
    val firstTimed: LocalDate,
    /** The day each show was last played, over everything timed. */
    val lastDayOf: Map<String, LocalDate>,
    val history: Map<String, ListeningHistoryItem>,
    private val names: Map<String, StoryShow>,
    private val genres: Map<String, String>,
) {
    val totalMs: Long = rows.sumOf { it.consumedMs }
    val previousMs: Long = previous.sumOf { it.consumedMs }
    val episodes: Set<String> = rows.mapTo(LinkedHashSet()) { it.episodeId }

    /** The month's shows, the most played first. */
    val shows: List<StoryShow> = shows(rows)

    fun genre(podcastId: String): String? = genres[podcastId]

    fun shows(of: List<ListeningDayEpisode>): List<StoryShow> =
        of.groupBy { it.podcastId }.map { (id, show) -> show(id, show.sumOf { it.consumedMs }) }.sortedWith(compareByDescending<StoryShow> { it.ms }.thenBy { it.podcastId })

    fun show(podcastId: String, ms: Long): StoryShow = names[podcastId]?.copy(ms = ms) ?: StoryShow(podcastId, "", null, ms)
}

/**
 * The eight patterns a monthly story can tell. Each is found only when it is clear: a pattern that
 * isn't there is null, and its card isn't made.
 */
internal object StoryPatterns {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS

    fun all(data: StoryMonthData): List<StoryInsight> =
        listOfNotNull(StoryChangePattern.find(data), oneShow(data), finishes(data), binge(data), dayParts(data), week(data), length(data), wentQuiet(data))

    // One show takes half

    private const val ONE_SHOW_SHARE = 0.5f
    private const val ONE_SHOW_MIN_SHOWS = 3
    private const val ONE_SHOW_OTHERS = 4

    fun oneShow(data: StoryMonthData): StoryInsight.OneShow? {
        val top = data.shows.firstOrNull() ?: return null
        val share = top.ms.toFloat() / data.totalMs
        if (data.shows.size < ONE_SHOW_MIN_SHOWS || share <= ONE_SHOW_SHARE || data.totalMs < HOUR_MS) return null
        return StoryInsight.OneShow(score(0.8f, (share - ONE_SHOW_SHARE) / 0.4f), top, data.shows.drop(1).take(ONE_SHOW_OTHERS), data.shows.size - 1, data.totalMs)
    }

    // Nearly always finished

    private const val FINISH_MIN_EPISODES = 3
    private const val FINISH_RATE = 0.8f
    private const val FINISH_SHOWS = 3

    fun finishes(data: StoryMonthData): StoryInsight.Finishes? {
        val order = data.rows.groupBy { it.episodeId }.mapValues { (_, rows) -> rows.minOf { it.localDay } }
        val finishers = data.rows.groupBy { it.podcastId }.mapNotNull { (podcastId, rows) ->
            val items = rows.map { it.episodeId }.distinct().sortedBy { order[it] }.mapNotNull { data.history[it] }
            val done = items.count { InsightsLogic.finished(it) }
            if (items.size < FINISH_MIN_EPISODES || done < items.size * FINISH_RATE) return@mapNotNull null
            FinishedShow(data.show(podcastId, rows.sumOf { it.consumedMs }), items.map(::played), done) to items
        }.sortedWith(compareByDescending<Pair<FinishedShow, List<ListeningHistoryItem>>> { it.first.finished == it.first.episodes.size }.thenByDescending { it.first.finished })
            .take(FINISH_SHOWS)
        if (finishers.isEmpty()) return null
        val gotAway = finishers.flatMap { it.second }.filter { ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs) }.minByOrNull(::played)
        return StoryInsight.Finishes(
            strength = score(0.8f, finishers.sumOf { it.first.finished } / 12f),
            finishers = finishers.map { it.first },
            gotAway = gotAway?.let { GotAway(it.episodeTitle, it.progressMs) },
        )
    }

    /** The share of an episode that was played: all of it once finished. */
    private fun played(item: ListeningHistoryItem): Float = when {
        InsightsLogic.finished(item) -> 1f
        item.durationMs > 0L -> (item.progressMs.toFloat() / item.durationMs).coerceIn(0f, 1f)
        else -> 0f
    }

    // The biggest binge

    private const val BINGE_EPISODES = 3
    private const val BINGE_MIN_MS = 45 * MINUTE_MS

    /** The most episodes of one show in a day, the longest of those when several days tie. */
    fun binge(data: StoryMonthData): StoryInsight.Binge? {
        val (key, rows) = data.rows.filter { it.consumedMs >= MINUTE_MS }.groupBy { it.localDay to it.podcastId }.entries
            .filter { (_, rows) -> rows.size >= BINGE_EPISODES && rows.sumOf { it.consumedMs } >= BINGE_MIN_MS }
            .maxWithOrNull(compareBy({ it.value.size }, { it.value.sumOf { row -> row.consumedMs } }, { it.key.first })) ?: return null
        return StoryInsight.Binge(
            strength = score(0.8f, (rows.size - 2) / 8f),
            show = data.show(key.second, rows.sumOf { it.consumedMs }),
            date = LocalDate.ofEpochDay(key.first),
            episodes = rows.sortedBy { it.lastListenedAt }.map { BingeEpisode(it.episodeId, data.history[it.episodeId]?.episodeTitle.orEmpty(), it.consumedMs) },
        )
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

    private fun ListeningDayEpisode.inPart(part: DayPart): Long = when (part) {
        DayPart.MORNING -> morningMs
        DayPart.AFTERNOON -> afternoonMs
        DayPart.EVENING -> eveningMs
        DayPart.NIGHT -> nightMs
    }

    // Weekend or weekday

    private const val WEEK_MIN_DAYS = 5
    private const val WEEKEND_FROM = 0.45f
    private const val WEEKDAY_BELOW = 0.12f

    fun week(data: StoryMonthData): StoryInsight.Week? {
        if (data.totalMs < HOUR_MS || data.rows.distinctBy { it.localDay }.size < WEEK_MIN_DAYS) return null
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
        val items = data.episodes.mapNotNull { data.history[it] }.filter { it.durationMs > 0L }.map { LengthEpisode(it.durationMs, played(it), InsightsLogic.finished(it)) }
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
            backSince = data.lastDayOf[show.podcastId]?.let { it > data.month.atEndOfMonth() } == true,
        )
    }

    /** How striking a pattern is: [most] at its clearest, half of it when it only just shows. */
    fun score(most: Float, clearness: Float): Float = most * (0.5f + 0.5f * clearness.coerceIn(0f, 1f))
}
