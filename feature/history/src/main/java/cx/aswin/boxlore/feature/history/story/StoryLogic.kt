package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import cx.aswin.boxlore.core.model.PodcastGenres
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsParts
import cx.aswin.boxlore.feature.history.timeline.HistoryTimelineLogic
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Echo's outfit for a story card: one per genre and part of the day, plus the story's own. */
enum class EchoOutfit(val asset: String) {
    HELLO("story-hello"),
    HOURGLASS("story-hourglass"),
    TROPHY("story-trophy"),
    CELEBRATE("story-celebrate"),
    MORNING("story-morning"),
    DAYTIME("story-daytime"),
    NIGHT("story-night"),
    TRUE_CRIME("story-detective"),
    TECH("story-tech"),
    NEWS("story-news"),
    HISTORY("story-history"),
    FICTION("story-fiction"),
    COMEDY("story-comedy"),
    SCIENCE("story-science"),
    BUSINESS("story-business"),
    HEALTH("story-health"),
}

/** The story's cards, in the order it shows them: the opening, the patterns it found, the share card. */
enum class StoryCard { OPENING, CHANGED, ONE_SHOW, FINISHES, BINGE, DAY_PARTS, WEEK, LENGTH, WENT_QUIET, SHARE }

/** One month's story: its totals and the patterns it tells, in card order. */
data class MonthStory(
    val month: YearMonth,
    val totalMs: Long,
    val listenedDays: Int,
    val episodes: Int,
    val shows: Int,
    /** The month before's listening; null when listening wasn't timed yet then. */
    val previousMonthMs: Long?,
    val insights: List<StoryInsight>,
    val echo: StoryEchoFacts = StoryEchoFacts(),
) {
    /** The strongest pattern: the share card's and the entry card's. */
    val lead: StoryInsight get() = StoryLogic.lead(insights)

    /** No listening was timed before this month: the first story. */
    val isFirst: Boolean get() = previousMonthMs == null

    inline fun <reified T : StoryInsight> insight(): T? = insights.firstNotNullOfOrNull { it as? T }
}

/** A month with a story, for its entry card and Earlier stories: its time, Echo's outfit and its strongest pattern. */
data class StoryMonth(val month: YearMonth, val totalMs: Long, val outfit: EchoOutfit, val lead: StoryInsight)

/** Everything a story is made from. */
data class StoryInput(
    val history: List<ListeningHistoryItem>,
    val listening: List<ListeningDayEpisode>,
    val played: List<ListeningPlayedShow>,
)

/**
 * The monthly story: from the 1st of a month, the month before gets one when its listening has at
 * least two clear patterns ([StoryPatterns]). A month without them has no story.
 */
object StoryLogic {
    /** The fewest patterns that make a story, and the most it tells. */
    private const val FEWEST = 2
    private const val MOST = 5

    /** Fewer episodes than this say too little about a month. */
    private const val MIN_EPISODES = 5
    private const val COUNTS_FROM_MS = 60_000L

    /** Every month before [today]'s that has a story, newest first. */
    fun months(input: StoryInput, today: LocalDate): List<StoryMonth> {
        val listening = Listening(input)
        val current = YearMonth.from(today)
        return listening.byMonth.keys.filter { it < current }.sortedDescending().mapNotNull { month ->
            val data = listening.month(month) ?: return@mapNotNull null
            val insights = strongest(StoryPatterns.all(data))
            if (insights.isEmpty()) return@mapNotNull null
            StoryMonth(month, listening.totalMs(month), genreOutfit(topGenre(data)), lead(insights))
        }
    }

    /** [month]'s story, or null when it has none. The binge's clock times come from [withPlays]. */
    fun build(month: YearMonth, input: StoryInput): MonthStory? {
        val listening = Listening(input)
        val data = listening.month(month) ?: return null
        val insights = strongest(StoryPatterns.all(data))
        if (insights.isEmpty()) return null
        return MonthStory(
            month = month,
            totalMs = listening.totalMs(month),
            listenedDays = data.rows.distinctBy { it.localDay }.size,
            episodes = data.episodes.size,
            shows = data.shows.size,
            previousMonthMs = if (data.firstTimed < month.atDay(1)) listening.totalMs(month.minusMonths(1)) else null,
            insights = insights,
            echo = StoryEchoFacts.of(data),
        )
    }

    /** What the patterns read about [month], or null when it holds too little listening. */
    internal fun monthData(month: YearMonth, input: StoryInput): StoryMonthData? = Listening(input).month(month)

    /** What the patterns read about the days in [range], against the days in [before]; null when nothing was timed yet. */
    internal fun periodData(range: ClosedRange<LocalDate>, before: ClosedRange<LocalDate>?, input: StoryInput): StoryMonthData? = Listening(input).days(range, before)

    /** The day whose plays, one by one, tell when [story]'s binge began and ended. */
    fun bingeDay(story: MonthStory): Long? = story.insight<StoryInsight.Binge>()?.date?.toEpochDay()

    /** [story] with its binge timed by that day's [plays]. */
    fun withPlays(story: MonthStory, plays: List<ListeningPlay>, zoneId: ZoneId): MonthStory =
        story.copy(insights = story.insights.map { if (it is StoryInsight.Binge) StoryPatterns.withPlays(it, plays, zoneId) else it })

    fun cards(story: MonthStory): List<StoryCard> = listOf(StoryCard.OPENING) + story.insights.map { it.card } + StoryCard.SHARE

    /** The strongest [MOST] of [found], in card order; none when there are fewer than [FEWEST]. */
    internal fun strongest(found: List<StoryInsight>): List<StoryInsight> =
        if (found.size < FEWEST) emptyList() else found.sortedByDescending { it.strength }.take(MOST).sortedBy { it.card }

    /** The strongest of [insights]; a show left behind isn't what a month was about, so it never leads. */
    fun lead(insights: List<StoryInsight>): StoryInsight = insights.filter { it !is StoryInsight.WentQuiet }.maxBy { it.strength }

    /** Echo's still for a story month's tile: its outfit at rest. */
    fun tileSequence(outfit: EchoOutfit): String = outfit.asset + "-still"

    /** Podcast Index genre names to Echo's genre outfits; anything else wears the hello outfit. */
    fun genreOutfit(genre: String?): EchoOutfit {
        val name = genre?.lowercase().orEmpty()
        return GENRE_OUTFITS.firstOrNull { (words, _) -> words.any { it in name } }?.second ?: EchoOutfit.HELLO
    }

    /** Words in a genre's name, first match wins. */
    private val GENRE_OUTFITS = listOf(
        listOf("crime") to EchoOutfit.TRUE_CRIME,
        listOf("tech") to EchoOutfit.TECH,
        listOf("news", "politic") to EchoOutfit.NEWS,
        listOf("history") to EchoOutfit.HISTORY,
        listOf("fiction", "drama", "book") to EchoOutfit.FICTION,
        listOf("comedy") to EchoOutfit.COMEDY,
        listOf("science", "education") to EchoOutfit.SCIENCE,
        listOf("business", "invest", "career") to EchoOutfit.BUSINESS,
        listOf("health", "fitness", "wellness") to EchoOutfit.HEALTH,
    )

    /** Echo's outfit for a part of the day. */
    internal fun partOutfit(part: DayPart): EchoOutfit = when (part) {
        DayPart.MORNING -> EchoOutfit.MORNING
        DayPart.AFTERNOON -> EchoOutfit.DAYTIME
        DayPart.EVENING, DayPart.NIGHT -> EchoOutfit.NIGHT
    }

    internal fun topGenre(data: StoryMonthData): String? =
        data.rows.groupBy { data.genre(it.podcastId) }.filterKeys { it != null }.maxByOrNull { (_, rows) -> rows.sumOf { it.consumedMs } }?.key

    private fun genreName(filed: String?): String? {
        val first = filed?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() && !PodcastGenres.isPlaceholder(it) } ?: return null
        return PodcastGenres.canonicalize(first) ?: first
    }

    /** The listening of every month, split once for all of them. */
    private class Listening(input: StoryInput) {
        private val timed = input.listening.filter { it.consumedMs > 0L }
        val byMonth: Map<YearMonth, List<ListeningDayEpisode>> = timed.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.localDay)) }
        private val firstTimed: LocalDate? = timed.minOfOrNull { it.localDay }?.let(LocalDate::ofEpochDay)
        private val lastDayOf = timed.groupBy { it.podcastId }.mapValues { (_, rows) -> LocalDate.ofEpochDay(rows.maxOf { it.localDay }) }
        private val history = input.history.associateBy { it.episodeId }
        private val names = InsightsParts.showInfo(input.history, input.played).mapValues { (id, meta) -> StoryShow(id, meta.name, meta.imageUrl, 0L) }

        // A show can be filed under several genres: the first is its main one. Genres that mean the same share a name.
        private val genres = input.played.mapNotNull { show -> genreName(show.genre)?.let { show.podcastId to it } }.toMap()

        fun totalMs(month: YearMonth): Long = byMonth[month].orEmpty().sumOf { it.consumedMs }

        fun month(month: YearMonth): StoryMonthData? {
            val rows = counted(month)
            val since = firstTimed ?: return null
            if (rows.distinctBy { it.episodeId }.size < MIN_EPISODES) return null
            return StoryMonthData(month, rows, counted(month.minusMonths(1)), since, lastDayOf, history, names, genres)
        }

        fun days(range: ClosedRange<LocalDate>, before: ClosedRange<LocalDate>?): StoryMonthData? {
            val since = firstTimed ?: return null
            val within = { days: ClosedRange<LocalDate> -> counted(timed.filter { LocalDate.ofEpochDay(it.localDay) in days }) }
            return StoryMonthData(YearMonth.from(range.endInclusive), within(range), before?.let(within).orEmpty(), since, lastDayOf, history, names, genres)
        }

        private fun counted(month: YearMonth): List<ListeningDayEpisode> = counted(byMonth[month].orEmpty())

        /** Episodes played for at least a minute in those days; boxlore's own briefs say nothing about taste, and a show without a name can't be told about. */
        private fun counted(rows: List<ListeningDayEpisode>): List<ListeningDayEpisode> =
            rows.filterNot { HistoryTimelineLogic.isBrief(it.episodeId, it.podcastId) || names[it.podcastId]?.name.isNullOrBlank() }
                .groupBy { it.episodeId }.values.filter { rows -> rows.sumOf { it.consumedMs } >= COUNTS_FROM_MS }.flatten()
    }
}
