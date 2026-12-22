package cx.aswin.boxlore.feature.history.insights

import cx.aswin.boxlore.feature.history.story.StoryMonthData

/** The genre a period is told by ([GenreStory]). */
internal object InsightsGenres {
    private const val HOUR_MS = 3_600_000L

    /** Genres have to be known for this much of the listening. */
    private const val KNOWN = 0.7f

    /** A change of an hour or more, to at least half as much again, or down to half. */
    private const val CHANGE_MIN_MS = HOUR_MS
    private const val GREW_TO = 1.5f
    private const val SHRANK_TO = 0.5f

    /** Hardly played before: a tenth of what it is now. */
    private const val NEW_BELOW = 0.1f

    private const val OTHERS = 2
    private const val OTHER_MIN_MS = 10 * 60_000L
    private const val SHOWS = 2

    /** From [data]'s listening; [comparable] when the period before was timed as fully as this one. */
    fun of(data: StoryMonthData, comparable: Boolean): GenreStory? {
        val now = data.rows.groupBy { data.genre(it.podcastId) }
        val before = if (comparable) data.previous.groupBy { data.genre(it.podcastId) } else emptyMap()
        val genres = (now.keys + before.keys).filterNotNull().map { genre ->
            val rows = now[genre].orEmpty()
            GenreTime(
                genre = genre,
                ms = rows.sumOf { it.consumedMs },
                previousMs = if (comparable) before[genre].orEmpty().sumOf { it.consumedMs } else null,
                // A genre that is gone shows what it used to be.
                shows = data.shows(rows.ifEmpty { before[genre].orEmpty() }).take(SHOWS),
            )
        }
        if (data.totalMs <= 0L || genres.sumOf { it.ms } < data.totalMs * KNOWN) return null
        val riser = genres.filter { grew(it) }.maxByOrNull { gained(it) }
        val faller = genres.filter { shrank(it) }.minByOrNull { gained(it) }
        val main = riser ?: faller ?: genres.maxBy { it.ms }
        val move = when {
            riser != null -> if ((riser.previousMs ?: 0L) < riser.ms * NEW_BELOW) GenreMove.NEW else GenreMove.GREW
            faller != null -> GenreMove.SHRANK
            else -> GenreMove.LEADS
        }
        val others = genres.filter { it != main && it.ms >= OTHER_MIN_MS }.sortedByDescending { it.ms }.take(OTHERS)
        return GenreStory(move, main, others, data.totalMs)
    }

    /** What [genre] gained on the period before, 0 when there is nothing to compare with. */
    fun gained(genre: GenreTime): Long = genre.previousMs?.let { genre.ms - it } ?: 0L

    private fun grew(genre: GenreTime): Boolean = gained(genre) >= CHANGE_MIN_MS && genre.ms >= (genre.previousMs ?: 0L) * GREW_TO

    private fun shrank(genre: GenreTime): Boolean = gained(genre) <= -CHANGE_MIN_MS && genre.ms <= (genre.previousMs ?: 0L) * SHRANK_TO
}
