package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.feature.history.story.StoryInsight
import cx.aswin.boxlore.feature.history.story.StoryShow
import cx.aswin.boxlore.feature.history.timeline.TimelineEpisode
import java.time.LocalDate
import java.time.YearMonth

/** The four parts of the day boxlore times listening in. */
enum class DayPart {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT,
}

/** The kind of listener the page's headline names: by the part of the day most listening falls in. */
enum class ClockKind {
    /** Most of the night's listening is after midnight. */
    MIDNIGHT,
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT,
    ALL_DAY,
}

/**
 * When in the day the period's listening falls.
 *
 * @property curve listening through the day as shares of its busiest hour, midnight first
 * @property kindMs the listening known to fall in [kind], never an estimate
 * @property peakHour the busiest hour; null when only the parts of the day are known
 * @property top the show most played around then
 */
data class ListeningClock(val curve: List<Float>, val kind: ClockKind, val kindMs: Long, val peakHour: Int?, val centerHour: Int, val top: StoryShow?)

/**
 * Time listened in the period and on an average day of it.
 *
 * @property previousMs the period before's, when all of it was timed; else null
 */
data class TimeListened(val totalMs: Long, val perDayMs: Long, val previousMs: Long?)

/** A day in the streak's chain. */
data class StreakDay(val date: LocalDate, val listened: Boolean)

/** How the streak stands. */
enum class StreakState {
    /** Nothing played today or yesterday. */
    BROKEN,

    /** Running up to yesterday: a play today keeps it. */
    WAITING,

    /** Shorter than the best one before it. */
    BEHIND,

    /** As long as the best one before it. */
    LEVEL,

    /** The longest yet. */
    LONGEST,
}

/**
 * Days in a row with listening, over everything timed.
 *
 * @property best the longest run apart from this one
 * @property week the last seven days, today last
 */
data class Streak(val days: Int, val best: Int, val state: StreakState, val week: List<StreakDay>)

/** What happened to a genre against the period before. */
enum class GenreMove {
    /** Hardly played before. */
    NEW,
    GREW,
    SHRANK,

    /** No clear change, or nothing to compare with: the genre played most. */
    LEADS,
}

/** A genre's listening in the period, in the period before ([previousMs], null when it can't be compared), and its shows. */
data class GenreTime(val genre: String, val ms: Long, val previousMs: Long?, val shows: List<StoryShow>)

/** The genre the page tells about, and the two biggest others. */
data class GenreStory(val move: GenreMove, val main: GenreTime, val others: List<GenreTime>, val totalMs: Long)

/** The month's biggest day: the show most of it went to, or how many shows shared it. */
data class BigDay(val date: LocalDate, val ms: Long, val mostly: String?, val shows: Int)

/** The current month: Monday-first cells (null before the 1st), listening per day, and its biggest day. */
data class MonthDays(val month: YearMonth, val cells: List<LocalDate?>, val listened: Map<LocalDate, Long>, val big: BigDay?)

/** Finished all time and the next milestone. */
data class FinishedMilestone(val finished: Int, val next: Int)

/** The most episodes played in a day of the period (0 when never more than one), and the finished milestone. */
data class Records(val mostInOneDay: Int, val milestone: FinishedMilestone)

/** The episodes left unfinished most recently, and how many there are in all. */
data class LeftHanging(val latest: List<TimelineEpisode>, val count: Int)

/** A show played most, by episodes (the little-data state). */
data class ShowByEpisodes(val podcastId: String, val name: String, val imageUrl: String?, val episodes: Int, val finished: Int, val isBrief: Boolean)

/** The little-data state: what history alone can say while timing fills in. */
data class EarlyInsights(
    val finished: Int,
    val inProgress: Int,
    val playedDaysThisMonth: Int,
    val timingSince: LocalDate?,
    val showsByEpisodes: List<ShowByEpisodes>,
    val timedDays: Int,
    val timedDaysNeeded: Int,
    /** Episodes were played before boxlore had listening time for them (a long history, little timing): Insights are limited for now. */
    val historyBeforeTiming: Boolean,
)

/** Everything the Insights tab shows for a period ([InsightsLogic.build]); what the listening can't tell is null or empty, and its card isn't made. */
data class InsightsContent(
    val early: EarlyInsights,
    val hasEnoughTiming: Boolean,
    val clock: ListeningClock?,
    val time: TimeListened,
    val streak: Streak,
    val genres: GenreStory?,
    val topShows: List<StoryShow>,
    val month: MonthDays,
    val records: Records,
    val finishes: StoryInsight.Finishes?,
    val leftHanging: LeftHanging,
) {
    /** Nothing played yet: no timing, nothing finished or in progress, no shows. Insights then shows History's empty page. */
    val isEmptyHistory: Boolean
        get() = !hasEnoughTiming && early.finished == 0 && early.inProgress == 0 && early.showsByEpisodes.isEmpty()
}
