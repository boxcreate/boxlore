package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.PodcastGenres
import kotlin.math.abs

/**
 * What a month of listening is like for most people: the 10th, 25th, 50th, 75th and 90th percentile
 * over boxlore's listeners with at least five episodes in a month. A story leads with what is furthest
 * from these, so every listener has something to read, whatever their month was like.
 */
internal enum class StoryTypical(vararg points: Float) {
    /** Shows played. */
    SHOWS(2f, 3f, 5f, 9f, 18f),

    /** The share of the episodes finished. */
    FINISHED(0.38f, 0.5f, 0.65f, 0.86f, 0.96f),

    /** The length of the episode in the middle, in minutes. */
    MINUTES(19f, 32f, 46f, 64f, 88f),

    /** The most played show's share of the listening. */
    TOP_SHOW(0.15f, 0.36f, 0.5f, 0.66f, 0.93f),

    /** The share of the listening within a week of an episode's release. */
    FRESH(0f, 0.34f, 0.78f, 0.94f, 1f),

    /** The busiest weekday's share of the listening. */
    WEEKDAY(0.22f, 0.26f, 0.35f, 0.47f, 0.75f),

    /** How many average days the biggest day holds. */
    PEAK(1.52f, 1.95f, 2.6f, 3.26f, 4.75f),

    /** The biggest day, in hours. */
    BIG_DAY(1.36f, 1.98f, 3.66f, 5.17f, 6.67f),
    ;

    private val curve = points.toList()

    /** The middle listener's. */
    val median: Float get() = curve[curve.size / 2]

    /** The share of listeners below [value], 0 to 1. */
    fun rank(value: Float): Float {
        if (value <= curve.first()) return if (curve.first() > 0f) RANKS.first() * value / curve.first() else RANKS.first()
        if (value >= curve.last()) return 1f - (1f - RANKS.last()) * curve.last() / value
        val above = curve.indexOfFirst { it > value }
        val (low, high) = curve[above - 1] to curve[above]
        return RANKS[above - 1] + (RANKS[above] - RANKS[above - 1]) * (value - low) / (high - low)
    }

    /** How far [value] is from the middle listener's, 0 to 1. */
    fun unusual(value: Float): Float = abs(2f * rank(value) - 1f)

    /** How far [value] is above the middle listener's, 0 to 1; 0 when it isn't. */
    fun above(value: Float): Float = (2f * rank(value) - 1f).coerceAtLeast(0f)

    companion object {
        /** How much [count] things say, 0 to 1: four of them half as much as very many. */
        fun confidence(count: Int): Float = count / (count + 4f)

        private val RANKS = listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)

        /** The average listener's share of listening in each part of the day, morning first. */
        val PARTS = listOf(0.27f, 0.30f, 0.22f, 0.21f)

        /** The average listener's share of [genre] (as [PodcastGenres] names it); null when it isn't known. */
        fun genre(genre: String): Float? = GENRES[genre]

        private val GENRES = mapOf(
            PodcastGenres.COMEDY to 0.12f,
            PodcastGenres.TECHNOLOGY to 0.09f,
            PodcastGenres.TRUE_CRIME to 0.09f,
            PodcastGenres.NEWS to 0.09f,
            PodcastGenres.FICTION to 0.07f,
            PodcastGenres.HISTORY to 0.06f,
            PodcastGenres.SOCIETY_AND_CULTURE to 0.06f,
            PodcastGenres.EDUCATION to 0.06f,
            PodcastGenres.SCIENCE to 0.04f,
            PodcastGenres.HEALTH to 0.03f,
            PodcastGenres.SPORTS to 0.03f,
            PodcastGenres.LEISURE to 0.03f,
            PodcastGenres.ARTS to 0.03f,
            PodcastGenres.RELIGION_AND_SPIRITUALITY to 0.02f,
            PodcastGenres.MUSIC to 0.02f,
            PodcastGenres.BUSINESS to 0.02f,
            PodcastGenres.TV_AND_FILM to 0.01f,
            PodcastGenres.KIDS_AND_FAMILY to 0.01f,
        )
    }
}
