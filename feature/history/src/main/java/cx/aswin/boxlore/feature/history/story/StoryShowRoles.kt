package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.feature.history.insights.DayPart
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What each show was to the listener that month: the one they never skipped, their night show, the one
 * they are catching up on. A show can be several things; [StoryPicks] tells its strongest. Bigger shows
 * weigh more, so the story is about the shows the month was made of.
 */
internal object StoryShowRoles {
    private const val MINUTE_MS = 60_000L

    /** A show needs this much listening to be told about, or this many episodes in a month that wasn't timed. */
    private const val SHOW_MIN_MS = 20 * MINUTE_MS
    private const val SHOW_MIN_EPISODES = 2

    /** Enough episodes to say how a show is usually played. */
    private const val USUAL_EPISODES = 4

    private const val HABIT_DAYS = 5
    private const val HABIT_SHARE = 0.5f
    private const val ARCHIVE_FRESH = 0.34f
    private const val DAY_ONE_FRESH = 0.9f
    private const val CLOCK_SHARE = 0.6f
    private const val CLOCK_DAYS = 3
    private const val CLOCK_APART = 0.2f
    private const val OTHERS_KNOWN = 0.2f
    private const val DIP_IN_SHARE = 0.34f
    private const val AWAY_DAYS = 31L

    /** A show with [WEIGHT_ALL_FROM] of the listening counts in full, a small one for about half. */
    private const val WEIGHT_LEAST = 0.45f

    fun all(data: StoryMonthData): List<StoryInsight> = data.shows.filter { bigEnough(it, data) }.flatMap { of(it, data) }

    private fun bigEnough(show: StoryShow, data: StoryMonthData): Boolean =
        if (data.timed) show.ms >= SHOW_MIN_MS else show.ms >= SHOW_MIN_EPISODES * StoryListening.EPISODE_MS

    private fun of(show: StoryShow, data: StoryMonthData): List<StoryInsight> {
        val rows = data.rows.filter { it.podcastId == show.podcastId }
        val month = month(show, rows, data)
        val weight = (WEIGHT_LEAST + show.ms.toFloat() / data.totalMs).coerceAtMost(1f)
        val roles = listOf(
            ShowRole.HABIT to habit(month, data),
            ShowRole.ARCHIVE to archive(month, rows),
            ShowRole.DAY_ONE to dayOne(month, rows),
            ShowRole.CLOCK to clock(month),
            ShowRole.TO_THE_END to toTheEnd(month).takeIf { data.timed },
            ShowRole.DIP_IN to dipIn(month).takeIf { data.timed },
            ShowRole.FOUND to found(month, data),
            ShowRole.CAME_BACK to cameBack(month, data),
        ).mapNotNull { (role, score) -> score?.let { StoryInsight.ShowIs(it * weight, role, month) } }
        return roles + listOfNotNull(StoryPatterns.binge(data, show.podcastId)?.let { it.copy(strength = it.strength * weight) })
    }

    private fun month(show: StoryShow, rows: List<ListeningDayEpisode>, data: StoryMonthData): ShowMonth {
        val episodes = rows.groupBy { it.episodeId }.toList().sortedBy { (_, played) -> played.minOf { it.lastListenedAt } }
        val known = episodes.filter { (id, _) -> id in data.history }
        val parts = parts(rows)
        val others = parts(data.rows.filterNot { it.podcastId == show.podcastId })
        val dated = episodes.filter { (_, played) -> played.sumOf { it.releaseKnownMs } > 0L }
        return ShowMonth(
            show = show,
            count = episodes.size,
            episodes = known.map { (id, _) -> data.played(data.history.getValue(id)) },
            days = rows.map { it.localDay }.distinct().sorted().map(LocalDate::ofEpochDay),
            listenedDays = data.listenedDays.size,
            parts = if (parts.sum() * 2 >= show.ms) parts.shares() else emptyList(),
            // A few minutes of other shows say nothing about when they are usually played.
            otherParts = if (others.sum() > (others.sum() + parts.sum()) * OTHERS_KNOWN) others.shares() else emptyList(),
            fresh = if (dated.size == episodes.size) dated.map { (_, played) -> played.sumOf { it.newOfReleaseKnownMs } * 2 >= played.sumOf { it.releaseKnownMs } } else emptyList(),
            away = data.lastTimedBefore[show.podcastId],
        )
    }

    /** On most of the days they listened; when it is all they played, that goes without saying. */
    private fun habit(show: ShowMonth, data: StoryMonthData): Float? =
        (show.days.size.toFloat() / show.listenedDays).takeIf { data.timed && data.shows.size > 1 && show.days.size >= HABIT_DAYS && it >= HABIT_SHARE }

    private fun archive(show: ShowMonth, rows: List<ListeningDayEpisode>): Float? {
        val fresh = freshShare(show, rows) ?: return null
        if (fresh > ARCHIVE_FRESH || show.fresh.size < USUAL_EPISODES) return null
        return (1f - fresh) * (0.4f + show.fresh.size / 20f).coerceAtMost(1f)
    }

    private fun dayOne(show: ShowMonth, rows: List<ListeningDayEpisode>): Float? =
        if (show.fresh.size >= USUAL_EPISODES && (freshShare(show, rows) ?: 0f) >= DAY_ONE_FRESH) 0.55f else null

    /** The share of the show's listening within a week of release; null when most of it isn't known. */
    private fun freshShare(show: ShowMonth, rows: List<ListeningDayEpisode>): Float? {
        val known = rows.sumOf { it.releaseKnownMs }
        if (known <= 0L || known * 2 < show.show.ms) return null
        return (rows.sumOf { it.newOfReleaseKnownMs }.toFloat() / known).coerceAtMost(1f)
    }

    /** Kept for one part of the day, and clearly more than the other shows are. */
    private fun clock(show: ShowMonth): Float? {
        val part = show.part?.ordinal ?: return null
        val share = show.parts[part]
        if (share < CLOCK_SHARE || show.days.size < CLOCK_DAYS) return null
        val others = show.otherParts.getOrNull(part) ?: return share * 0.8f
        return share.takeIf { it - others >= CLOCK_APART }
    }

    private fun toTheEnd(show: ShowMonth): Float? =
        if (show.count >= USUAL_EPISODES && show.finished == show.count) (0.4f + show.finished / 25f).coerceAtMost(0.8f) else null

    private fun dipIn(show: ShowMonth): Float? {
        if (show.episodes.size < USUAL_EPISODES || show.episodes.size < show.count) return null
        val share = show.finished.toFloat() / show.episodes.size
        return (0.7f - share).takeIf { share <= DIP_IN_SHARE }
    }

    /** New that month, for a listener who had played other shows before it. */
    private fun found(show: ShowMonth, data: StoryMonthData): Float? {
        if (show.show.podcastId !in data.newShows || show.count < 2) return null
        return (0.5f + show.show.ms.toFloat() / data.totalMs).coerceAtMost(1f)
    }

    private fun cameBack(show: ShowMonth, data: StoryMonthData): Float? {
        val last = show.away ?: return null
        return if (data.timed && show.count >= 2 && ChronoUnit.DAYS.between(last, data.month.atDay(1)) >= AWAY_DAYS) 0.6f else null
    }
}

/** The listening in each part of the day, morning first. */
internal fun parts(rows: List<ListeningDayEpisode>): List<Long> = DayPart.entries.map { part -> rows.sumOf { it.inPart(part) } }

internal fun List<Long>.shares(): List<Float> = sum().let { total -> if (total <= 0L) emptyList() else map { it.toFloat() / total } }

internal fun ListeningDayEpisode.inPart(part: DayPart): Long = when (part) {
    DayPart.MORNING -> morningMs
    DayPart.AFTERNOON -> afternoonMs
    DayPart.EVENING -> eveningMs
    DayPart.NIGHT -> nightMs
}
