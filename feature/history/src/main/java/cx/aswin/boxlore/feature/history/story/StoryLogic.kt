package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.core.model.ListeningHistoryItem
import cx.aswin.boxlore.core.model.ListeningPlay
import cx.aswin.boxlore.core.model.ListeningPlayedShow
import cx.aswin.boxlore.feature.history.insights.DayPart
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

/** Every card a story can have: the opening, what a show was to the listener, what the month says about them, the share card. */
enum class StoryCard {
    OPENING,
    HABIT,
    ARCHIVE,
    DAY_ONE,
    SHOW_CLOCK,
    BINGE,
    TO_THE_END,
    DIP_IN,
    FOUND,
    CAME_BACK,
    CHANGED,
    USUAL,
    ONE_SHOW,
    SHOW_COUNT,
    TRIED,
    GENRE,
    FINISH_RATE,
    HOLDS,
    LENGTH,
    EPISODE_LENGTH,
    DAY_PARTS,
    DAY_CLOCK,
    WEEK,
    BIG_DAY,
    FRESH,
    MILESTONE,
    WENT_QUIET,
    NEARLY,
    SHARE,
}

/** One month's story: its totals and what it tells, in card order. */
data class MonthStory(
    val month: YearMonth,
    /** The month's listening, and on how many days; 0 when it wasn't [timed]. */
    val totalMs: Long,
    val listenedDays: Int,
    val episodes: Int,
    val shows: Int,
    /** The month before's listening; null when it wasn't timed from its start. */
    val previousMonthMs: Long?,
    val insights: List<StoryInsight>,
    val echo: StoryEchoFacts = StoryEchoFacts(),
    /** Nothing was played before this month: the first story. */
    val isFirst: Boolean = false,
    /** False for a month from before listening was timed, which counts episodes instead of hours. */
    val timed: Boolean = true,
) {
    /** The strongest thing it tells: the share card's and the entry card's. */
    val lead: StoryInsight get() = StoryLogic.lead(insights)

    inline fun <reified T : StoryInsight> insight(): T? = insights.firstNotNullOfOrNull { it as? T }
}

/** A month with a story, for its entry card and Earlier stories: Echo's outfit and the strongest thing it tells. */
data class StoryMonth(val month: YearMonth, val outfit: EchoOutfit, val lead: StoryInsight)

/** Everything a story is made from. */
data class StoryInput(
    val history: List<ListeningHistoryItem>,
    val listening: List<ListeningDayEpisode>,
    val played: List<ListeningPlayedShow>,
    val zoneId: ZoneId,
)

/**
 * The monthly story: from the 1st of a month, the month before has one, and so does every month before
 * it with anything played. A month from before listening was timed counts episodes instead of hours.
 */
object StoryLogic {
    /** Every month before [today]'s with something played, newest first. */
    fun months(input: StoryInput, today: LocalDate): List<StoryMonth> {
        val listening = StoryListening(input)
        val current = YearMonth.from(today)
        return listening.months.filter { it < current }.sortedDescending().mapNotNull { month ->
            val data = listening.month(month) ?: return@mapNotNull null
            StoryMonth(month, genreOutfit(topGenre(data)), lead(StoryPicks.of(data)))
        }
    }

    /** [month]'s story, or null when nothing was played in it. The binge's clock times come from [withPlays]. */
    fun build(month: YearMonth, input: StoryInput): MonthStory? {
        val listening = StoryListening(input)
        val data = listening.month(month) ?: return null
        val before = month.minusMonths(1)
        return MonthStory(
            month = month,
            totalMs = if (data.timed) data.totalMs else 0L,
            listenedDays = if (data.timed) data.listenedDays.size else 0,
            episodes = data.episodes.size,
            shows = data.shows.size,
            previousMonthMs = if (data.timed && data.timedFromStart(before)) data.previousMs else null,
            insights = StoryPicks.of(data),
            echo = StoryEchoFacts.of(data),
            isFirst = listening.months.none { it < month },
            timed = data.timed,
        )
    }

    /** What [month] holds, or null when nothing was played in it. */
    internal fun monthData(month: YearMonth, input: StoryInput): StoryMonthData? = StoryListening(input).month(month)

    /** The days in [range], against the days in [before]; null when nothing was timed yet. */
    internal fun periodData(range: ClosedRange<LocalDate>, before: ClosedRange<LocalDate>?, input: StoryInput): StoryMonthData? = StoryListening(input).days(range, before)

    /** The day whose plays, one by one, tell when [story]'s binge began and ended. */
    fun bingeDay(story: MonthStory): Long? = story.insight<StoryInsight.Binge>()?.date?.toEpochDay()

    /** [story] with its binge timed by that day's [plays]. */
    fun withPlays(story: MonthStory, plays: List<ListeningPlay>, zoneId: ZoneId): MonthStory =
        story.copy(insights = story.insights.map { if (it is StoryInsight.Binge) StoryPatterns.withPlays(it, plays, zoneId) else it })

    fun cards(story: MonthStory): List<StoryCard> = listOf(StoryCard.OPENING) + story.insights.map { it.card } + StoryCard.SHARE

    /** The strongest of [insights]; something left behind isn't what a month was about, so it leads only when it is all there is. */
    fun lead(insights: List<StoryInsight>): StoryInsight =
        (insights.filterNot { it is StoryInsight.WentQuiet || it is StoryInsight.Nearly }.ifEmpty { insights }).maxBy { it.strength }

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
}
