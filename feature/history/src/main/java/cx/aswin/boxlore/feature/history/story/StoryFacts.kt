package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningCompletionLogic
import cx.aswin.boxlore.core.model.ListeningHistoryItem

/**
 * What a month tells about the listener: against most people ([StoryTypical]), against their own usual
 * month, or its biggest day. Each is worked out for every month it can be, however plain; [StoryPicks]
 * tells the ones furthest from what is usual. A few episodes weigh less than many.
 */
internal object StoryFacts {
    private const val MINUTE_MS = 60_000L

    /** Enough episodes to say how someone listens. */
    private const val SOME_EPISODES = 4
    private const val MANY_EPISODES = 5

    fun all(data: StoryMonthData): List<StoryInsight> {
        val change = StoryChangePattern.find(data)?.let { it.copy(strength = it.strength * StoryTypical.confidence(data.episodes.size)) }
        return listOfNotNull(
            change, StoryTimeFacts.usual(data).takeIf { change == null }, mostPlayed(data), showCount(data), tried(data), genre(data),
            finishRate(data), holds(data), StoryPatterns.length(data), episodeLength(data),
            StoryPatterns.dayParts(data), StoryTimeFacts.dayClock(data), StoryPatterns.week(data) ?: StoryTimeFacts.weekday(data), StoryTimeFacts.bigDay(data), fresh(data),
            milestone(data), StoryPatterns.wentQuiet(data), nearly(data),
        )
    }

    // Shows

    private const val OTHERS = 4

    /** The show that led the month: how much of it, and for how long. */
    fun mostPlayed(data: StoryMonthData): StoryInsight.OneShow {
        val top = data.shows.first()
        // Months that weren't timed from their start can't say who led them.
        val before = if (data.timed) data.timedMonthsBefore else emptyList()
        val leaders = before.map { (month, rows) -> month to data.shows(rows).firstOrNull() }
        val led = leaders.withIndex().takeWhile { (index, leader) -> leader.first == data.month.minusMonths(index + 1L) && leader.second?.podcastId == top.podcastId }.size
        val last = leaders.firstOrNull()?.takeIf { it.first == data.month.minusMonths(1) }?.second
        val share = top.ms.toFloat() / data.totalMs
        return StoryInsight.OneShow(
            strength = if (clearlyAhead(data)) maxOf(StoryTypical.TOP_SHOW.above(share), 0.5f) * StoryTypical.confidence(data.episodes.size) else 0f,
            top = top,
            others = data.shows.drop(1).take(OTHERS),
            otherCount = data.shows.size - 1,
            totalMs = data.totalMs,
            monthsLed = led + 1,
            tookOverFrom = last?.takeIf { it.podcastId != top.podcastId && it.name.isNotBlank() },
        )
    }

    private const val AHEAD = 1.2f

    /** Two shows neck and neck have no leader. */
    private fun clearlyAhead(data: StoryMonthData): Boolean = data.shows.size == 1 || data.shows[0].ms >= data.shows[1].ms * AHEAD

    private const val SHOWN_SHOWS = 12

    private fun showCount(data: StoryMonthData): StoryInsight? {
        val count = data.shows.size.toFloat()
        if (data.episodes.size < MANY_EPISODES || count == StoryTypical.SHOWS.median) return null
        // A month that wasn't timed may have had more shows than its history kept.
        if (!data.timed && count < StoryTypical.SHOWS.median) return null
        return compared(ComparedKind.SHOW_COUNT, count, StoryTypical.SHOWS, data.episodes.size, data.shows.take(SHOWN_SHOWS))
    }

    /** The shows played for the first time, and which of them were played again. */
    private fun tried(data: StoryMonthData): StoryInsight? {
        val new = data.shows.filter { it.podcastId in data.newShows }
        if (new.isEmpty()) return null
        val episodes = data.rows.groupBy { it.podcastId }.mapValues { (_, rows) -> rows.distinctBy { it.episodeId }.size }
        val (kept, once) = new.partition { (episodes[it.podcastId] ?: 0) >= 2 }
        val share = new.sumOf { it.ms }.toFloat() / data.totalMs
        return StoryInsight.Tried((0.35f + share).coerceAtMost(1f) * StoryTypical.confidence(data.episodes.size), kept, once)
    }

    private fun genre(data: StoryMonthData): StoryInsight? {
        val shares = data.rows.groupBy { data.genre(it.podcastId) }.mapValues { (_, rows) -> rows.sumOf { it.consumedMs }.toFloat() / data.totalMs }
        val (genre, share, usual) = shares.mapNotNull { (genre, share) -> genre?.let(StoryTypical::genre)?.let { Triple(genre, share, it) } }.maxByOrNull { it.second - it.third } ?: return null
        if (share <= usual) return null
        return StoryInsight.Compared((share - usual) * StoryTypical.confidence(data.episodes.size), ComparedKind.GENRE, share, usual, data.shows.filter { data.genre(it.podcastId) == genre }.take(GENRE_SHOWS), genre)
    }

    private const val GENRE_SHOWS = 3

    // Finishing: only in timed months, as the history of the others holds hardly any episode that wasn't finished

    private fun finishRate(data: StoryMonthData): StoryInsight? {
        val items = data.known(data.episodes) ?: return null
        if (!data.timed || items.size < SOME_EPISODES) return null
        return compared(ComparedKind.FINISH_RATE, items.count(data::finished).toFloat() / items.size, StoryTypical.FINISHED, items.size, data.shows.take(1))
    }

    private const val HOLDS_EPISODES = 3
    private const val HOLDS_APART = 0.4f

    /** The show finished most often beside the one finished least, when they are far apart. */
    private fun holds(data: StoryMonthData): StoryInsight? {
        if (!data.timed) return null
        val shows = data.rows.groupBy { it.podcastId }.mapNotNull { (id, rows) -> StoryPatterns.finishedShow(id, rows, data)?.takeIf { it.episodes.size >= HOLDS_EPISODES } }
        val held = shows.maxByOrNull { it.rate } ?: return null
        val lost = shows.minBy { it.rate }
        val apart = held.rate - lost.rate
        return if (apart >= HOLDS_APART) StoryInsight.Holds(apart * StoryTypical.confidence(data.episodes.size), held, lost) else null
    }

    private val FinishedShow.rate: Float get() = finished.toFloat() / episodes.size

    // Kinds of episode

    private fun episodeLength(data: StoryMonthData): StoryInsight? {
        val minutes = data.items().filter { it.durationMs > 0L }.map { it.durationMs.toFloat() / MINUTE_MS }.sorted()
        if (minutes.size < MANY_EPISODES) return null
        val typical = compared(ComparedKind.EPISODE_LENGTH, minutes[minutes.size / 2], StoryTypical.MINUTES, minutes.size, data.shows.take(1))
        return typical.copy(strength = typical.strength * 0.8f)
    }

    private fun fresh(data: StoryMonthData): StoryInsight? {
        val known = data.rows.sumOf { it.releaseKnownMs }
        if (known * 2 < data.totalMs || known <= 0L || data.episodes.size < MANY_EPISODES) return null
        val share = data.rows.sumOf { it.newOfReleaseKnownMs }.toFloat() / known
        // Less new than most, but still mostly new: neither "new episodes led" nor "older ones did" is worth saying.
        if (share in 0.5f..StoryTypical.FRESH.median) return null
        return compared(ComparedKind.FRESH, share, StoryTypical.FRESH, data.episodes.size, data.shows.take(1))
    }

    private fun compared(kind: ComparedKind, yours: Float, typical: StoryTypical, count: Int, shows: List<StoryShow>) =
        StoryInsight.Compared(typical.unusual(yours) * StoryTypical.confidence(count), kind, yours, typical.median, shows)

    // Episodes to go back to, and round numbers

    private val ROUND_NUMBERS = listOf(1_000, 500, 250, 100, 50, 25, 10)

    /** The round number the listener's finished episodes reached that month; none while some finishes have no known date. */
    private fun milestone(data: StoryMonthData): StoryInsight? {
        val finished = data.history.values.filter(data::finished)
        if (finished.any { it.finishedAt == null }) return null
        val (early, dated) = finished.partition { it.finishedAt == 0L }
        val order = dated.sortedBy { it.finishedAt }
        return ROUND_NUMBERS.firstNotNullOfOrNull { number ->
            val item = order.getOrNull(number - early.size - 1)?.takeIf { it.episodeId in data.episodes && data.isInMonth(it.finishedAt ?: 0L) } ?: return@firstNotNullOfOrNull null
            val strength = 0.45f + (if (number >= 100) 0.1f else 0f) + if (number >= 500) 0.15f else 0f
            StoryInsight.Milestone(strength, number, item.episodeTitle, data.show(item.podcastId, 0L))
        }
    }

    private const val NEARLY_SHARE = 0.6f
    private const val NEARLY_LEFT_MS = 45 * MINUTE_MS

    /** An episode left close to its end. */
    private fun nearly(data: StoryMonthData): StoryInsight? {
        val left = data.items().filter { ListeningCompletionLogic.isInProgress(it.isCompleted, it.progressMs, it.durationMs) && it.durationMs > 0L && it.progressMs >= it.durationMs * NEARLY_SHARE && it.durationMs - it.progressMs in MINUTE_MS..NEARLY_LEFT_MS }
            .maxByOrNull { it.progressMs.toFloat() / it.durationMs } ?: return null
        return StoryInsight.Nearly(0.35f, data.show(left.podcastId, 0L), left)
    }

    private fun StoryMonthData.items(): List<ListeningHistoryItem> = episodes.mapNotNull { history[it] }
}
