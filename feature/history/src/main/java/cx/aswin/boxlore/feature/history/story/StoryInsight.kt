package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.feature.history.insights.DayPart
import java.time.LocalDate

/** A show on a story card, with its listening there. */
data class StoryShow(val podcastId: String, val name: String, val imageUrl: String?, val ms: Long)

/**
 * One clear pattern in a month's listening, and what its card says ([StoryPatterns] finds them). The
 * strongest ones make the story, so [strength] compares patterns of different kinds, 0 to 1.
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

    /** One show with at least half of the month. */
    data class OneShow(
        override val strength: Float,
        val top: StoryShow,
        /** The next biggest shows. */
        val others: List<StoryShow>,
        val otherCount: Int,
        val totalMs: Long,
    ) : StoryInsight {
        override val card get() = StoryCard.ONE_SHOW
        override val shows get() = listOf(top) + others
    }

    /** Shows whose episodes are nearly always finished. */
    data class Finishes(override val strength: Float, val finishers: List<FinishedShow>, val gotAway: GotAway?) : StoryInsight {
        override val card get() = StoryCard.FINISHES
        override val shows get() = finishers.map { it.show }

        /** The shows with every episode finished. */
        val perfect: List<FinishedShow> get() = finishers.filter { it.finished == it.episodes.size }
    }

    /** Three or more episodes of one show in a day. */
    data class Binge(
        override val strength: Float,
        val show: StoryShow,
        val date: LocalDate,
        /** In the order they were played. */
        val episodes: List<BingeEpisode>,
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

    /** Most of the listening on weekends, or nearly none of it. */
    data class Week(
        override val strength: Float,
        val weekend: Boolean,
        /** Listening per weekday, Monday first. */
        val perDay: List<Long>,
        override val shows: List<StoryShow>,
    ) : StoryInsight {
        override val card get() = StoryCard.WEEK
        val totalMs: Long get() = perDay.sum()

        /** The listening on the days the card is about. */
        val onThoseDaysMs: Long get() = if (weekend) perDay.drop(WEEKDAYS).sum() else perDay.take(WEEKDAYS).sum()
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

/** A show's episodes in the month, each as the share played (1 when finished), in the order they were first played. */
data class FinishedShow(val show: StoryShow, val episodes: List<Float>, val finished: Int)

/** An unfinished episode of a show that is nearly always finished. */
data class GotAway(val title: String, val leftAtMs: Long)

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
