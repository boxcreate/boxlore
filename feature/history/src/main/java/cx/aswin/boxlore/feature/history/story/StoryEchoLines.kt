package cx.aswin.boxlore.feature.history.story

import androidx.annotation.ArrayRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.AnnotatedString
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsWording
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText

/**
 * Echo's line on each story card. Each card has situations (`res/values/story_echo_lines.xml`, six to
 * twelve lines each): a special one (the first month on record, a late night…) speaks whenever it fits; otherwise the story's seed picks one of the situations that fit, and then one of its lines,
 * so the same month can sound different each time it's watched. Lines name facts with `{placeholders}`;
 * a line whose fact is missing gives way to the card's usual lines.
 */
internal object StoryEchoLines {
    private const val HOUR_MS = 3_600_000L
    private const val QUIET_MS = 5 * HOUR_MS
    private const val BIG_MS = 25 * HOUR_MS
    private const val DOMINANT_SHARE = 0.6f
    private const val FINISHER_RATE = 0.6f
    private const val WIDE_MIX_SHARE = 0.35f

    /** Spreads one seed across a story's cards, so each card lands on a different line. */
    private const val CARD_STEP = 7

    /** The most lines a situation has: the seed's next digits pick the situation, so line and situation vary apart. */
    private const val SITUATION_SPREAD = 12

    /** The longest a filled line may be: two or three lines of the bubble. */
    private const val LONGEST = 70

    /** The line array for [card] in [story]'s situation: a special one that fits, else one the [seed] picks. */
    @ArrayRes
    fun lines(card: StoryCard, story: MonthStory, seed: Int = 0): Int {
        val fitting = situations(card).filter { it.fits(story) }
        fitting.firstOrNull { it.special }?.let { return it.lines }
        return if (fitting.isEmpty()) usual(card, story) else fitting[(seed / SITUATION_SPREAD + card.ordinal).mod(fitting.size)].lines
    }

    /** The card's usual lines: they fit whatever else is true of the month. */
    @Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
    @ArrayRes
    fun usual(card: StoryCard, story: MonthStory): Int = when (val insight = story.insights.firstOrNull { it.card == card }) {
        null -> if (card == StoryCard.SHARE) R.array.history_echo_wrap_usual else R.array.history_echo_hello_usual
        is StoryInsight.ShowIs -> roleLines(insight)
        is StoryInsight.Compared -> comparedLines(insight)
        is StoryInsight.Changed -> changeLines(insight.kind)
        is StoryInsight.OneShow -> R.array.history_echo_top_first
        is StoryInsight.Binge -> R.array.history_echo_records_binge
        is StoryInsight.DayParts -> R.array.history_echo_parts_usual
        is StoryInsight.DayClock -> partLines(insight.part)
        is StoryInsight.Week -> when {
            insight.day != null -> R.array.history_echo_weekday
            insight.weekend -> R.array.history_echo_week_weekend
            else -> R.array.history_echo_week_weekday
        }
        is StoryInsight.Length -> if (insight.shortWins) R.array.history_echo_length_short else R.array.history_echo_length_long
        is StoryInsight.Holds -> R.array.history_echo_holds
        is StoryInsight.Tried -> R.array.history_echo_found
        is StoryInsight.BigDay -> R.array.history_echo_time_big_day
        is StoryInsight.Milestone -> R.array.history_echo_milestone
        is StoryInsight.WentQuiet -> R.array.history_echo_quiet_usual
        is StoryInsight.Nearly -> R.array.history_echo_top_resume
    }

    @ArrayRes
    private fun roleLines(insight: StoryInsight.ShowIs): Int = when (insight.role) {
        ShowRole.HABIT -> R.array.history_echo_habit
        ShowRole.ARCHIVE -> R.array.history_echo_how_catching_up
        ShowRole.DAY_ONE -> R.array.history_echo_how_new_lead
        ShowRole.CLOCK -> partLines(insight.month.part)
        ShowRole.TO_THE_END -> R.array.history_echo_finishes_usual
        ShowRole.DIP_IN -> R.array.history_echo_dip
        ShowRole.FOUND -> R.array.history_echo_found
        ShowRole.CAME_BACK -> R.array.history_echo_back
    }

    @ArrayRes
    private fun comparedLines(insight: StoryInsight.Compared): Int = when (insight.kind) {
        ComparedKind.FINISH_RATE -> if (insight.more) R.array.history_echo_type_finisher else R.array.history_echo_type_sampler
        ComparedKind.GENRE -> R.array.history_echo_genre
        ComparedKind.EPISODE_LENGTH -> if (insight.more) R.array.history_echo_length_long else R.array.history_echo_length_short
        ComparedKind.FRESH -> if (insight.more) R.array.history_echo_how_new_lead else R.array.history_echo_how_catching_up
        ComparedKind.SHOW_COUNT -> if (insight.more) R.array.history_echo_many else R.array.history_echo_few
        ComparedKind.USUAL -> if (insight.more) R.array.history_echo_change_more else R.array.history_echo_change_less
    }

    @ArrayRes
    private fun partLines(part: DayPart?): Int = when (part) {
        DayPart.MORNING -> R.array.history_echo_type_morning
        DayPart.AFTERNOON -> R.array.history_echo_type_daytime
        DayPart.EVENING -> R.array.history_echo_type_evening
        else -> R.array.history_echo_type_late_night
    }

    @ArrayRes
    private fun changeLines(kind: ChangeKind): Int = when (kind) {
        ChangeKind.MORE -> R.array.history_echo_change_more
        ChangeKind.LESS -> R.array.history_echo_change_less
        else -> R.array.history_echo_change_usual
    }

    /** Which of [count] lines [card] says for [seed]. */
    fun index(count: Int, seed: Int, card: StoryCard): Int = (seed + card.ordinal * CARD_STEP).mod(count.coerceAtLeast(1))

    /**
     * The line to say: [lines] from [start] on, then the card's [usual] ones, the first whose facts are all
     * in [values] and that still fits once filled (a long show or genre name can push it over).
     */
    fun choose(lines: List<String>, usual: List<String>, start: Int, values: Map<String, String>): String {
        val filled = (lines.indices.map { lines[(start + it).mod(lines.size)] } + usual.indices.map { usual[(start + it).mod(usual.size)] }).map { fill(it, values) }.filter { '{' !in it }
        return filled.firstOrNull { StoryNames.length(it) <= LONGEST } ?: filled.minByOrNull { StoryNames.length(it) }.orEmpty()
    }

    /** [line] with each `{name}` replaced from [values]; a name without a value stays as it is. A month that opens the line gets a capital, which many languages don't write otherwise. */
    fun fill(line: String, values: Map<String, String>): String = PLACEHOLDER.replace(line) { match ->
        val value = values[match.groupValues[1]] ?: match.value
        if (match.range.first == 0 && match.groupValues[1] in MONTHS) value.replaceFirstChar { it.titlecase() } else value
    }

    private val MONTHS = setOf("month", "previous")

    /**
     * `{name}`, both braces escaped: Android's regex engine (ICU) rejects a bare `}` that closes no
     * repeat count, though the JVM's accepts it, and that stopped the story opening at all.
     */
    internal val PLACEHOLDER = Regex("""\{(\w+)\}""")

    /** A situation: its lines, whether it speaks over the others, and when it fits. */
    private class Situation(@ArrayRes val lines: Int, val special: Boolean, val fits: (MonthStory) -> Boolean)

    private fun special(@ArrayRes lines: Int, fits: (MonthStory) -> Boolean) = Situation(lines, special = true, fits)

    private fun regular(@ArrayRes lines: Int, fits: (MonthStory) -> Boolean) = Situation(lines, special = false, fits)

    private fun situations(card: StoryCard): List<Situation> = when (card) {
        StoryCard.OPENING -> HELLO
        StoryCard.CHANGED -> CHANGED
        StoryCard.ONE_SHOW -> ONE_SHOW
        StoryCard.BINGE -> BINGE
        StoryCard.WENT_QUIET -> WENT_QUIET
        StoryCard.SHARE -> WRAP
        StoryCard.TO_THE_END -> FINISHES
        StoryCard.GENRE -> GENRE
        StoryCard.SHOW_COUNT -> SHOW_COUNT
        else -> emptyList()
    }

    private val MonthStory.quiet get() = timed && totalMs < QUIET_MS
    private val MonthStory.big get() = totalMs >= BIG_MS

    private val HELLO = listOf(
        special(R.array.history_echo_hello_first_quiet) { it.isFirst && it.quiet },
        special(R.array.history_echo_hello_first_big) { it.isFirst && it.big },
        special(R.array.history_echo_hello_first_regular) { it.isFirst },
        special(R.array.history_echo_hello_gap) { it.previousMonthMs == 0L },
        regular(R.array.history_echo_hello_days_sparse) { it.listenedDays > 1 && it.listenedDays * 4 <= it.month.lengthOfMonth() },
        regular(R.array.history_echo_hello_days_frequent) { it.listenedDays * 4 >= it.month.lengthOfMonth() * 3 },
        regular(R.array.history_echo_hello_quiet_month) { it.quiet },
        regular(R.array.history_echo_hello_big_month) { it.big },
    )

    /** A new leading genre, only when it is the one the card shows growing. */
    private val CHANGED = listOf(
        special(R.array.history_echo_top_genre_changed) { story ->
            val grew = story.insight<StoryInsight.Changed>()?.takeIf { it.kind == ChangeKind.TOOK_OVER || it.kind == ChangeKind.ADDED }?.main?.name
            grew != null && grew == story.echo.leadingGenre && story.echo.previousLeadingGenre.let { it != null && it != grew }
        },
    )

    private val GENRES = listOf(
        EchoOutfit.TRUE_CRIME to R.array.history_echo_top_genre_true_crime,
        EchoOutfit.TECH to R.array.history_echo_top_genre_tech,
        EchoOutfit.NEWS to R.array.history_echo_top_genre_news,
        EchoOutfit.HISTORY to R.array.history_echo_top_genre_history,
        EchoOutfit.FICTION to R.array.history_echo_top_genre_fiction,
        EchoOutfit.COMEDY to R.array.history_echo_top_genre_comedy,
        EchoOutfit.SCIENCE to R.array.history_echo_top_genre_science,
        EchoOutfit.BUSINESS to R.array.history_echo_top_genre_business,
        EchoOutfit.HEALTH to R.array.history_echo_top_genre_health,
    )

    /**
     * The genres the genre lines name, by words in the genre's name: stricter than Echo's outfits
     * ([StoryLogic.genreOutfit]), which dress an education show for science and a books show for fiction.
     */
    private val LINE_GENRES = listOf(
        listOf("crime") to EchoOutfit.TRUE_CRIME,
        listOf("tech") to EchoOutfit.TECH,
        listOf("news", "politic") to EchoOutfit.NEWS,
        listOf("history") to EchoOutfit.HISTORY,
        listOf("fiction", "drama") to EchoOutfit.FICTION,
        listOf("comedy") to EchoOutfit.COMEDY,
        listOf("science") to EchoOutfit.SCIENCE,
        listOf("business", "invest", "career") to EchoOutfit.BUSINESS,
        listOf("health", "fitness", "wellness") to EchoOutfit.HEALTH,
    )

    /** The genre [genre] is, for the genre lines; null for one they don't name. */
    fun lineGenre(genre: String?): EchoOutfit? {
        val name = genre?.lowercase() ?: return null
        return LINE_GENRES.firstOrNull { (words, _) -> words.any { it in name } }?.second
    }

    private val ONE_SHOW = GENRES.map { (outfit, lines) -> regular(lines) { story -> story.leads(story.topShowGenre, outfit) } } +
        regular(R.array.history_echo_top_dominant) { story -> story.insight<StoryInsight.OneShow>()?.let { it.top.ms >= it.totalMs * DOMINANT_SHARE } == true }

    /** The genre's own lines, when it has some, and the ones for any. */
    private val GENRE = GENRES.map { (outfit, lines) -> regular(lines) { story -> story.leads(story.compared(ComparedKind.GENRE)?.genre, outfit) } } +
        regular(R.array.history_echo_genre) { true }

    /** Many shows with none far ahead. */
    private val SHOW_COUNT = listOf(
        regular(R.array.history_echo_top_wide_mix) { story ->
            story.timed && story.compared(ComparedKind.SHOW_COUNT)?.let { it.more && it.shows.first().ms < story.totalMs * WIDE_MIX_SHARE } == true
        },
        regular(R.array.history_echo_many) { it.compared(ComparedKind.SHOW_COUNT)?.more == true },
    )

    private fun MonthStory.compared(kind: ComparedKind) = insights.filterIsInstance<StoryInsight.Compared>().firstOrNull { it.kind == kind }

    private val MonthStory.topShowGenre get() = insight<StoryInsight.OneShow>()?.let { echo.genreOf[it.top.podcastId] }

    private val FINISHES = listOf(
        regular(R.array.history_echo_finishes_usual) { true },
        regular(R.array.history_echo_top_finishes) { true },
        regular(R.array.history_echo_type_finisher) { it.echo.finishRate >= FINISHER_RATE },
    )

    private val BINGE = listOf(special(R.array.history_echo_binge_night) { it.insight<StoryInsight.Binge>()?.times?.lateNight == true })

    private val WENT_QUIET = listOf(
        regular(R.array.history_echo_quiet_usual) { true },
        regular(R.array.history_echo_top_resume) { story -> story.insight<StoryInsight.WentQuiet>()?.let { it.resume != null && !it.backSince } == true },
    )

    private val WRAP = listOf(
        special(R.array.history_echo_wrap_december) { it.month.monthValue == 12 },
        special(R.array.history_echo_wrap_january) { it.month.monthValue == 1 },
        special(R.array.history_echo_wrap_first) { it.isFirst },
    )
}

/** Whether [genre] is [outfit]'s and led the month, as its lines say: the genre a listener plays far more than most may still come second. */
private fun MonthStory.leads(genre: String?, outfit: EchoOutfit) = genre != null && genre == echo.leadingGenre && StoryEchoLines.lineGenre(genre) == outfit

/** What Echo says on [card]: a line of its situation's array, picked by [seed], with the month's facts filled in. */
@Composable
internal fun storyEchoLine(card: StoryCard, story: MonthStory, seed: Int): AnnotatedString {
    val lines = stringArrayResource(StoryEchoLines.lines(card, story, seed)).toList()
    val usual = stringArrayResource(StoryEchoLines.usual(card, story)).toList()
    return StoryNames.read(StoryEchoLines.choose(lines, usual, StoryEchoLines.index(lines.size, seed, card), storyEchoValues(card, story)))
}

/**
 * The facts Echo's lines on [card] can name, by placeholder. A fact the month doesn't have is left out, and
 * so are counts under two (lines say "days", not "day"), so a line naming one gives way to another.
 */
@Composable
private fun storyEchoValues(card: StoryCard, story: MonthStory): Map<String, String> {
    val locale = currentLocale()
    val previous = story.previousMonthMs
    val shown = story.insights.firstOrNull { it.card == card }
    return buildMap {
        put("month", StoryText.monthName(story.month, locale))
        putCount("days", story.listenedDays)
        StoryText.wholeHours(story.totalMs)?.let { putCount("hours", it) }
        if (story.timed) put("time", StoryText.roughly(story.totalMs))
        // Beside the listener's usual month, the month before may well say the opposite.
        if (card != StoryCard.USUAL) put("previous", StoryText.monthName(story.month.minusMonths(1), locale))
        if (card != StoryCard.USUAL && previous != null && previous > 0L) put("diff", StoryText.roughlyApart(story.totalMs, previous))
        putCount("episodes", story.episodes)
        // A line naming a show has only one to mean.
        shown?.shows?.let { shows -> if (shows.size == 1 || shown is StoryInsight.OneShow || card == StoryCard.SHOW_COUNT) put("show", StoryNames.mark(shows.first().name)) }
        putAll(insightValues(shown, story))
        story.echo.leadingGenre?.let { put("genre", StoryText.genre(it)) }
        story.echo.previousLeadingGenre?.let { put("previousGenre", StoryText.genre(it)) }
    }
}

private fun MutableMap<String, String>.putCount(name: String, count: Int) {
    if (count >= 2) put(name, count.toString())
}

/** The facts of the one insight a card tells. */
@Composable
private fun insightValues(insight: StoryInsight?, story: MonthStory): Map<String, String> = when (insight) {
    is StoryInsight.OneShow -> mapOf("share" to InsightsWording.percent(insight.top.ms.toFloat() / insight.totalMs).toString())
    is StoryInsight.Binge -> buildMap { putCount("count", insight.episodes.size) }
    is StoryInsight.ShowIs -> buildMap { if (insight.role == ShowRole.TO_THE_END) putCount("finished", insight.month.finished) }
    is StoryInsight.BigDay -> mapOf("bigDay" to TimelineTime.shortWeekdayDate(insight.date, currentLocale()), "bigDayTime" to durationText(insight.ms))
    is StoryInsight.Compared -> when (insight.kind) {
        ComparedKind.SHOW_COUNT -> buildMap {
            putCount("shows", story.shows)
            if (story.timed) put("share", InsightsWording.percent(insight.shows.first().ms.toFloat() / story.totalMs).toString())
        }
        ComparedKind.FRESH -> mapOf("newShare" to InsightsWording.percent(insight.yours).toString())
        else -> emptyMap()
    }
    else -> emptyMap()
}
