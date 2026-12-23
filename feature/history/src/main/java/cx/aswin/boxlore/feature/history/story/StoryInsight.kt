package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.insights.DayPart
import java.time.DayOfWeek
import java.time.LocalDate

/** A show on a story card, with its listening there. */
data class StoryShow(val podcastId: String, val name: String, val imageUrl: String?, val ms: Long)

/**
 * One thing a month's listening tells, and what its card says: what a show was to the listener
 * ([StoryShowRoles]) or something about the listener ([StoryFacts]). [strength], 0 to 1, is how far it is
 * from what is usual; [StoryPicks] makes the story from the strongest.
 */
sealed interface StoryInsight {
    val card: StoryCard
    val strength: Float

    /** The shows it is about, the main one first. */
    val shows: List<StoryShow>

    /** The shows beside its teaser: when a genre took over, the ones it took from, so they don't give it away. */
    val teaserShows: List<StoryShow> get() = (this as? Changed)?.lost?.shows ?: shows

    /** The month against the one before: a genre that took over, or clearly more or less listening. */
    data class Changed(
        override val strength: Float,
        val kind: ChangeKind,
        val previousMs: Long,
        val totalMs: Long,
        /** The listening of both months by genre (by show when genres aren't known), the rest last. */
        val groups: List<ChangeGroup>,
        /** The group the card is about: the one that grew, or for less listening the one that shrank most. */
        val main: ChangeGroup,
        /** The group that lost the most, when a genre took over. */
        val lost: ChangeGroup? = null,
        /** False when listening without a known genre moved more, so [main] can't be said to have moved the most. */
        val mainMovedMost: Boolean = true,
    ) : StoryInsight {
        override val card get() = StoryCard.CHANGED
        override val shows get() = main.shows
    }

    /** What one show was to the listener that month. */
    data class ShowIs(override val strength: Float, val role: ShowRole, val month: ShowMonth) : StoryInsight {
        override val card get() = role.card
        override val shows get() = listOf(month.show)
    }

    /** The month's most played show. */
    data class OneShow(
        override val strength: Float,
        val top: StoryShow,
        /** The next biggest shows. */
        val others: List<StoryShow>,
        val otherCount: Int,
        val totalMs: Long,
        /** How many months in a row it has led, this one included. */
        val monthsLed: Int = 1,
        /** The show that led the month before, when it was another one. */
        val tookOverFrom: StoryShow? = null,
    ) : StoryInsight {
        override val card get() = StoryCard.ONE_SHOW
        override val shows get() = listOf(top) + others
        val overHalf: Boolean get() = otherCount > 0 && top.ms * 2 > totalMs

        /** The top show's part of the listening; null when it is the only one, or when the month holds episodes instead of time. */
        fun partOfListening(timed: Boolean): Float? = if (timed && otherCount > 0) top.ms.toFloat() / totalMs else null
    }

    /** A number of the listener's beside most people's, or beside their own usual. */
    data class Compared(override val strength: Float, val kind: ComparedKind, val yours: Float, val usual: Float, override val shows: List<StoryShow>, val genre: String? = null) : StoryInsight {
        override val card get() = kind.card
        val more: Boolean get() = yours > usual
    }

    /** Two shows, one finished far more often than the other. */
    data class Holds(override val strength: Float, val held: FinishedShow, val lost: FinishedShow) : StoryInsight {
        override val card get() = StoryCard.HOLDS
        override val shows get() = listOf(held.show, lost.show)
    }

    /** The shows played for the first time, those played again since ([kept]) first. */
    data class Tried(override val strength: Float, val kept: List<StoryShow>, val once: List<StoryShow>) : StoryInsight {
        override val card get() = StoryCard.TRIED
        override val shows get() = kept + once
    }

    /** The part of the day with far more of the listening than most people's. */
    data class DayClock(
        override val strength: Float,
        val part: DayPart,
        /** The share of the listening in each part of the day, morning first. */
        val parts: List<Float>,
        val partMs: Long,
        val totalMs: Long,
        /** The show that leads that part. */
        val show: StoryShow,
    ) : StoryInsight {
        override val card get() = StoryCard.DAY_CLOCK
        override val shows get() = listOf(show)
    }

    /** The day with the most listening. */
    data class BigDay(
        override val strength: Float,
        val date: LocalDate,
        /** The month's listening day by day, from the 1st. */
        val perDay: List<Long>,
        /** The show played most that day, with its listening there. */
        val show: StoryShow,
        val episodes: Int,
    ) : StoryInsight {
        override val card get() = StoryCard.BIG_DAY
        override val shows get() = listOf(show)
        val ms: Long get() = perDay[date.dayOfMonth - 1]
    }

    /** The month one of the listener's finished episodes was number 10, 25, 50, 100… */
    data class Milestone(override val strength: Float, val number: Int, val title: String, val show: StoryShow) : StoryInsight {
        override val card get() = StoryCard.MILESTONE
        override val shows get() = listOf(show)
    }

    /** The episode left closest to its end. */
    data class Nearly(override val strength: Float, val show: StoryShow, val episode: ListeningHistoryItem) : StoryInsight {
        override val card get() = StoryCard.NEARLY
        override val shows get() = listOf(show)
        val remainingMs: Long get() = (episode.durationMs - episode.progressMs).coerceAtLeast(0L)
    }

    /** Three or more episodes of one show in a day. */
    data class Binge(
        override val strength: Float,
        val show: StoryShow,
        val date: LocalDate,
        /** In the order they were played. */
        val episodes: List<BingeEpisode>,
        /** How many of its episodes the whole month holds. */
        val inMonth: Int = episodes.size,
        /** When it ran from and to; null when the day's plays aren't known one by one. */
        val times: BingeTimes? = null,
    ) : StoryInsight {
        override val card get() = StoryCard.BINGE
        override val shows get() = listOf(show)
    }

    /** Different shows lead different parts of the day. */
    data class DayParts(override val strength: Float, val first: PartLead, val second: PartLead) : StoryInsight {
        override val card get() = StoryCard.DAY_PARTS
        override val shows get() = listOf(first.show, second.show)
    }

    /** Most of the listening on weekends, nearly none of it, or far more on one weekday ([day]). */
    data class Week(
        override val strength: Float,
        val weekend: Boolean,
        /** Listening per weekday, Monday first. */
        val perDay: List<Long>,
        override val shows: List<StoryShow>,
        val day: DayOfWeek? = null,
    ) : StoryInsight {
        override val card get() = StoryCard.WEEK
        val totalMs: Long get() = perDay.sum()

        /** Whether the card is about the weekday at [index], Monday 0. */
        fun isAbout(index: Int): Boolean = if (day != null) index == day.value - 1 else (index >= WEEKDAYS) == weekend

        /** The listening on the days the card is about. */
        val onThoseDaysMs: Long get() = perDay.filterIndexed { index, _ -> isAbout(index) }.sum()
    }

    /** Short episodes finished far more often than long ones, or the reverse. */
    data class Length(
        override val strength: Float,
        val short: List<LengthEpisode>,
        val long: List<LengthEpisode>,
        override val shows: List<StoryShow>,
    ) : StoryInsight {
        override val card get() = StoryCard.LENGTH
        val shortWins: Boolean get() = rate(short) > rate(long)
        val winners: List<LengthEpisode> get() = if (shortWins) short else long
    }

    /** A show played the month before and not at all in this one. */
    data class WentQuiet(
        override val strength: Float,
        val show: StoryShow,
        val lastPlayed: LocalDate,
        /** The episode it was left in, when there is one to go back to. */
        val resume: ListeningHistoryItem?,
        /** Played again since the month ended. */
        val backSince: Boolean,
    ) : StoryInsight {
        override val card get() = StoryCard.WENT_QUIET
        override val shows get() = listOf(show)
        val remainingMs: Long get() = resume?.let { (it.durationMs - it.progressMs).coerceAtLeast(0L) } ?: 0L
    }

    companion object {
        /** Monday to Friday. */
        internal const val WEEKDAYS = 5

        /** The share of [episodes] that were finished. */
        internal fun rate(episodes: List<LengthEpisode>): Float = if (episodes.isEmpty()) 0f else episodes.count { it.finished }.toFloat() / episodes.size
    }
}

enum class ChangeKind {
    /** A genre grew as another shrank. */
    TOOK_OVER,

    /** A genre grew without another shrinking. */
    ADDED,

    /** More listening overall. */
    MORE,

    /** Less listening overall. */
    LESS,
}

/** Part of two months' listening: a genre, a show ([isGenre] false), or everything else ([name] null). */
data class ChangeGroup(val name: String?, val previousMs: Long, val ms: Long, val shows: List<StoryShow>, val isGenre: Boolean = true) {
    val gainedMs: Long get() = ms - previousMs
}

/** What a show can be to a listener in a month. */
enum class ShowRole(val card: StoryCard) {
    /** Played on most of the days they listened. */
    HABIT(StoryCard.HABIT),

    /** Mostly older episodes: catching up. */
    ARCHIVE(StoryCard.ARCHIVE),

    /** Nearly always within a week of release. */
    DAY_ONE(StoryCard.DAY_ONE),

    /** Kept for one part of the day, unlike their other shows. */
    CLOCK(StoryCard.SHOW_CLOCK),

    /** Every episode finished. */
    TO_THE_END(StoryCard.TO_THE_END),

    /** Played again and again, rarely to the end. */
    DIP_IN(StoryCard.DIP_IN),

    /** Never played before that month. */
    FOUND(StoryCard.FOUND),

    /** Played again after at least a month without. */
    CAME_BACK(StoryCard.CAME_BACK),
}

/** One show's month, with all a card about it draws. */
data class ShowMonth(
    val show: StoryShow,
    /** How many of its episodes were played. */
    val count: Int,
    /** The share played of each that the history knows (1 when finished), in the order they were first played. */
    val episodes: List<Float>,
    /** The days it was played, in order, and on how many days anything was. */
    val days: List<LocalDate>,
    val listenedDays: Int,
    /** The share of its listening in each part of the day, morning first, and of all other shows'; empty when not known. */
    val parts: List<Float> = emptyList(),
    val otherParts: List<Float> = emptyList(),
    /** Whether each of its episodes was played within a week of release, in the same order; empty when not known. */
    val fresh: List<Boolean> = emptyList(),
    /** The last day it was played before the month. */
    val away: LocalDate? = null,
) {
    val finished: Int get() = episodes.count { it >= 1f }

    /** The part of the day it is played in most. */
    val part: DayPart? get() = parts.indices.maxByOrNull { parts[it] }?.let(DayPart.entries::get)
}

/** What a [StoryInsight.Compared] card compares; [isShare] when it is a share of everything. */
enum class ComparedKind(val card: StoryCard, val isShare: Boolean = false) {
    /** The share of the episodes finished. */
    FINISH_RATE(StoryCard.FINISH_RATE, isShare = true),

    /** The share of one genre. */
    GENRE(StoryCard.GENRE, isShare = true),

    /** The length of the episode in the middle, in minutes. */
    EPISODE_LENGTH(StoryCard.EPISODE_LENGTH),

    /** The share of the listening within a week of release. */
    FRESH(StoryCard.FRESH, isShare = true),

    /** How many shows. */
    SHOW_COUNT(StoryCard.SHOW_COUNT),

    /** The month's listening against their own usual month, in milliseconds. */
    USUAL(StoryCard.USUAL),
}

/** The shows whose episodes are nearly always finished, for Insights. */
data class ShowFinishes(val finishers: List<FinishedShow>) {
    /** The shows with every episode finished. */
    val perfect: List<FinishedShow> get() = finishers.filter { it.finished == it.episodes.size }
}

/** A show's episodes in the month, each as the share played (1 when finished), in the order they were first played. */
data class FinishedShow(val show: StoryShow, val episodes: List<Float>, val finished: Int)

data class BingeEpisode(val episodeId: String, val title: String, val ms: Long)

/**
 * @property inOneGo no longer break than a few minutes between episodes
 * @property oneTap also, every episode after the first started by itself
 */
data class BingeTimes(val startedAt: Long, val endedAt: Long, val inOneGo: Boolean, val oneTap: Boolean, val lateNight: Boolean)

/** The show leading a part of the day: its listening there ([StoryShow.ms]) out of all of [totalMs]. */
data class PartLead(val part: DayPart, val show: StoryShow, val totalMs: Long)

/** An episode's length and the share played (1 when finished). */
data class LengthEpisode(val durationMs: Long, val played: Float, val finished: Boolean)
