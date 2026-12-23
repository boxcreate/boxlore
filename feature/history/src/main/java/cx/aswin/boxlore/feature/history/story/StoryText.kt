package cx.aswin.boxlore.feature.history.story

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import cx.aswin.boxlore.core.catalog.genreLabelRes
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsWording
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HOUR_MS = 3_600_000L

/** From this much listening, hours are rounded to whole ones; less than that also shows minutes. */
private const val WHOLE_HOURS_FROM_MS = 5 * HOUR_MS

/** The story's words: month names, rounded hours, and each pattern's headline, teaser and share line. */
internal object StoryText {
    /** "October", inside a sentence. */
    fun monthName(month: YearMonth, locale: Locale): String = month.month.getDisplayName(TextStyle.FULL, locale)

    /** "October", on its own. */
    fun monthTitle(month: YearMonth, locale: Locale): String =
        month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

    /** "Oct", under a bar. */
    fun monthShort(month: YearMonth, locale: Locale): String =
        month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

    fun hours(ms: Long): Int = (ms.toDouble() / HOUR_MS).roundToInt()

    /**
     * The hours between two amounts, as a card showing both rounded would have them: 31 h and 17 h are
     * 14 apart. An amount under an hour shows in minutes, so the real difference is rounded then.
     */
    fun hoursApart(a: Long, b: Long): Int = if (minOf(a, b) < HOUR_MS) hours(abs(a - b)) else abs(hours(a) - hours(b))

    /** The whole hours a longer amount is told in; null for a shorter one, which is told with its minutes. */
    fun wholeHours(ms: Long): Int? = if (ms >= WHOLE_HOURS_FROM_MS) hours(ms) else null

    /** A genre inside a sentence: in lower case ("true crime"), except abbreviations and in German, whose nouns keep their capital. */
    fun genreInside(genre: String, locale: Locale): String =
        if (locale.language == "de") genre else genre.split(' ').joinToString(" ") { word -> if (word.length > 1 && word == word.uppercase(locale)) word else word.lowercase(locale) }

    /** [genre] as the app shows it in the listener's language; a genre without a translation keeps its own name. */
    @Composable
    fun genre(genre: String): String = genreLabelRes(genre)?.let { stringResource(it) } ?: genre

    /** "31 h", or "37 min" under an hour; none at all is "0 h". */
    @Composable
    fun hoursShort(ms: Long): String = if (ms in 1 until HOUR_MS) durationText(ms) else stringResource(R.string.history_story_hours, hours(ms))

    /** "14 of your 26 hours." for longer totals, "1 h 10 min of your 2 h 05 min" for shorter ones or when both would round to the same: the two amounts to fill in. */
    @Composable
    fun ofTotal(ms: Long, totalMs: Long): Pair<String, String> =
        if (totalMs >= WHOLE_HOURS_FROM_MS && hours(ms) < hours(totalMs)) hours(ms).toString() to hoursLong(totalMs) else durationText(ms) to durationText(totalMs)

    /** "47 hours" for longer amounts, "1 h 10 min" for shorter ones. */
    @Composable
    fun roughly(ms: Long): String = wholeHours(ms)?.let { hoursText(it) } ?: durationText(ms)

    /** The difference between two amounts, in the same hours as a headline naming it. */
    @Composable
    fun roughlyApart(a: Long, b: Long): String = if (wholeHours(abs(a - b)) != null) hoursText(hoursApart(a, b)) else durationText(abs(a - b))

    /** "47 hours", or "50 min" under an hour. */
    @Composable
    fun hoursLong(ms: Long): String = if (ms < HOUR_MS) durationText(ms) else hoursText(hours(ms))

    @Composable
    private fun hoursText(hours: Int): String = pluralStringResource(R.plurals.history_story_hours_long, hours, hours)
}

/** The group's name on a card: its genre, its show or "Everything else". */
@Composable
internal fun ChangeGroup.label(): String = when {
    name == null -> stringResource(R.string.history_story_changed_rest)
    isGenre -> StoryText.genre(name)
    else -> name
}

/** A pattern in one line, for the opening card and the entry card. */
@Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
@Composable
internal fun StoryInsight.teaser(month: YearMonth, clock: @Composable (Long) -> String): String = when (this) {
    is StoryInsight.Changed -> changedTeaser(month)
    is StoryInsight.ShowIs -> stringResource(teaserRes())
    is StoryInsight.Compared -> stringResource(teaserRes())
    is StoryInsight.OneShow -> stringResource(teaserRes())
    is StoryInsight.Binge -> times?.takeIf { it.oneTap }?.let { stringResource(R.string.history_story_tease_one_tap, clock(it.endedAt)) }
        ?: pluralStringResource(R.plurals.history_story_tease_binge, episodes.size, episodes.size)
    is StoryInsight.DayParts -> stringResource(R.string.history_story_tease_parts)
    is StoryInsight.Week -> stringResource(teaserRes())
    is StoryInsight.Length -> stringResource(R.string.history_story_tease_length)
    is StoryInsight.WentQuiet -> stringResource(R.string.history_story_tease_quiet)
    is StoryInsight.Holds -> stringResource(R.string.history_story_tease_holds)
    is StoryInsight.Tried -> pluralStringResource(R.plurals.history_story_tease_tried, shows.size, shows.size)
    is StoryInsight.DayClock -> stringResource(R.string.history_story_tease_day_clock)
    is StoryInsight.BigDay -> stringResource(R.string.history_story_tease_day)
    is StoryInsight.Milestone -> stringResource(R.string.history_story_tease_milestone)
    is StoryInsight.Nearly -> stringResource(R.string.history_story_tease_nearly)
}

@Composable
private fun StoryInsight.Changed.changedTeaser(month: YearMonth): String {
    val before = StoryText.monthName(month.minusMonths(1), currentLocale())
    return when (kind) {
        ChangeKind.TOOK_OVER -> pluralStringResource(R.plurals.history_story_tease_took, lostHours(), lostHours(), StoryText.genreInside(lost?.label().orEmpty(), currentLocale())).replaceFirstChar { it.titlecase(java.util.Locale.ROOT) }
        ChangeKind.ADDED -> pluralStringResource(R.plurals.history_story_tease_added, gainedHours(), gainedHours())
        ChangeKind.MORE -> pluralStringResource(R.plurals.history_story_tease_more, totalHoursApart(), totalHoursApart(), before)
        ChangeKind.LESS -> pluralStringResource(R.plurals.history_story_tease_less, totalHoursApart(), totalHoursApart(), before)
    }
}

/** The hours the card's group gained, the hours the other lost, and the hours between the two months. */
internal fun StoryInsight.Changed.gainedHours(): Int = StoryText.hoursApart(main.ms, main.previousMs)

internal fun StoryInsight.Changed.lostHours(): Int = lost?.let { StoryText.hoursApart(it.ms, it.previousMs) } ?: 0

internal fun StoryInsight.Changed.totalHoursApart(): Int = StoryText.hoursApart(totalMs, previousMs)

/** A pattern's headline: one sentence, or two that come one after the other. */
@Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
@Composable
internal fun StoryInsight.headline(month: YearMonth): List<AnnotatedString> = when (this) {
    is StoryInsight.Changed -> changedHeadline(month)
    is StoryInsight.ShowIs -> listOf(sentence())
    is StoryInsight.Compared -> sentences()
    is StoryInsight.OneShow -> listOf(sentence())
    is StoryInsight.Binge -> bingeHeadline()
    is StoryInsight.DayParts -> listOf(first, second).map { stringResource(partLine(it.part), StoryNames.mark(it.show.name)) }
    is StoryInsight.Week -> listOf(sentence())
    is StoryInsight.Length -> listOf(stringResource(lengthHeadline()))
    is StoryInsight.WentQuiet -> listOf(stringResource(if (resume != null && !backSince) R.string.history_story_quiet_hanging else R.string.history_story_quiet_plain, StoryNames.mark(show.name)))
    is StoryInsight.Holds -> listOf(stringResource(R.string.history_story_holds_first, StoryNames.mark(held.show.name)), stringResource(R.string.history_story_holds_second, StoryNames.mark(lost.show.name)))
    is StoryInsight.Tried -> sentences()
    is StoryInsight.DayClock -> return listOf(StoryNames.readBrackets(stringResource(clockLine())))
    is StoryInsight.BigDay -> sentences()
    is StoryInsight.Milestone -> listOf(stringResource(R.string.history_story_milestone_headline, number))
    is StoryInsight.Nearly -> listOf(stringResource(R.string.history_story_nearly_headline, StoryNames.mark(show.name)))
}.map(StoryNames::read)

@StringRes
private fun StoryInsight.Week.teaserRes(): Int = when {
    day != null -> R.string.history_story_tease_week_day
    weekend -> R.string.history_story_tease_weekend
    else -> R.string.history_story_tease_weekday
}

@Composable
private fun StoryInsight.Week.sentence(): String = when {
    day != null -> stringResource(R.string.history_story_week_day, StoryNames.mark(dayName())).replaceFirstChar { it.titlecase(currentLocale()) }
    weekend -> stringResource(R.string.history_story_week_weekend)
    else -> stringResource(R.string.history_story_week_weekday)
}

@Composable
private fun StoryInsight.Binge.bingeHeadline(): List<String> {
    if (times?.oneTap == true) return listOf(stringResource(R.string.history_story_binge_once), stringResource(R.string.history_story_binge_rest, StoryNames.mark(show.name)))
    val count = if (times?.inOneGo == true) R.plurals.history_story_binge_row else R.plurals.history_story_binge_day
    return listOf(pluralStringResource(count, episodes.size, episodes.size), stringResource(R.string.history_story_binge_from, StoryNames.mark(show.name)))
}

@StringRes
private fun StoryInsight.Length.lengthHeadline(): Int {
    val toTheEnd = StoryInsight.rate(winners) >= TO_THE_END
    return when {
        shortWins && toTheEnd -> R.string.history_story_length_short_end
        shortWins -> R.string.history_story_length_short_more
        toTheEnd -> R.string.history_story_length_long_end
        else -> R.string.history_story_length_long_more
    }
}

/** From this share finished, a listener stays to the end. */
private const val TO_THE_END = 0.8f

/** A group has to move by this much to be named as what moved the month. */
private const val NAMED_FROM_MS = 30 * 60_000L

@Composable
private fun StoryInsight.Changed.changedHeadline(month: YearMonth): List<String> {
    val name = main.nameInSentence()
    return when (kind) {
        ChangeKind.TOOK_OVER -> listOf(
            pluralStringResource(R.plurals.history_story_changed_lost, lostHours(), lostHours(), lost?.nameInSentence().orEmpty()),
            pluralStringResource(R.plurals.history_story_changed_found, gainedHours(), gainedHours(), name),
        )
        ChangeKind.ADDED -> listOf(
            pluralStringResource(R.plurals.history_story_changed_added, gainedHours(), gainedHours(), name),
            stringResource(R.string.history_story_changed_share, InsightsWording.percent(main.ms.toFloat() / totalMs)),
        )
        ChangeKind.MORE, ChangeKind.LESS -> {
            val difference = changedTeaser(month)
            when {
                !mainMovedMost -> listOf(difference)
                kind == ChangeKind.MORE && main.gainedMs >= NAMED_FROM_MS -> listOf("$difference.", stringResource(R.string.history_story_changed_most, name))
                kind == ChangeKind.LESS && main.gainedMs <= -NAMED_FROM_MS -> listOf("$difference.", stringResource(R.string.history_story_changed_least, name))
                else -> listOf(difference)
            }
        }
    }
}

@StringRes
internal fun partLine(part: DayPart): Int = when (part) {
    DayPart.MORNING -> R.string.history_story_parts_morning
    DayPart.AFTERNOON -> R.string.history_story_parts_afternoon
    DayPart.EVENING -> R.string.history_story_parts_evening
    DayPart.NIGHT -> R.string.history_story_parts_night
}

/** "turned to fiction": what the month did, after "My December" on the share card. */
@Suppress("CyclomaticComplexMethod") // One line for each kind of insight.
@Composable
internal fun StoryInsight.shareLine(): AnnotatedString = when (this) {
    is StoryInsight.Changed -> when (kind) {
        ChangeKind.TOOK_OVER, ChangeKind.ADDED -> stringResource(R.string.history_story_share_genre, StoryNames.mark(StoryText.genreInside(main.label(), currentLocale())))
        ChangeKind.MORE -> stringResource(R.string.history_story_share_more)
        ChangeKind.LESS -> stringResource(R.string.history_story_share_less)
    }
    is StoryInsight.ShowIs -> shared()
    is StoryInsight.Compared -> shared()
    is StoryInsight.OneShow -> stringResource(R.string.history_story_share_one, StoryNames.mark(top.name))
    is StoryInsight.Binge -> pluralStringResource(R.plurals.history_story_share_binge, episodes.size, episodes.size)
    is StoryInsight.DayParts -> stringResource(R.string.history_story_share_parts)
    is StoryInsight.Week -> if (day != null) stringResource(R.string.history_story_share_week_day, dayName()) else stringResource(if (weekend) R.string.history_story_share_weekend else R.string.history_story_share_weekday)
    is StoryInsight.Length -> stringResource(if (shortWins) R.string.history_story_share_short else R.string.history_story_share_long)
    is StoryInsight.WentQuiet -> stringResource(R.string.history_story_quiet_plain, StoryNames.mark(show.name))
    is StoryInsight.Holds -> stringResource(R.string.history_story_share_holds, StoryNames.mark(held.show.name))
    is StoryInsight.Tried -> pluralStringResource(R.plurals.history_story_share_tried, shows.size, shows.size)
    is StoryInsight.DayClock -> shared()
    is StoryInsight.BigDay -> stringResource(R.string.history_story_share_day, InsightsWording.dayOfMonth(date.dayOfMonth, currentLocale()))
    is StoryInsight.Milestone -> stringResource(R.string.history_story_share_milestone, number)
    is StoryInsight.Nearly -> stringResource(R.string.history_story_share_nearly, StoryNames.mark(show.name))
}.let(StoryNames::read)
