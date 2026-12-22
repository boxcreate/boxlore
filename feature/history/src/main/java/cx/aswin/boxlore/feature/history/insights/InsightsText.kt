package cx.aswin.boxlore.feature.history.insights

import android.icu.text.DateFormat as IcuDateFormat
import android.icu.util.TimeZone as IcuTimeZone
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.story.StoryNames
import cx.aswin.boxlore.feature.history.story.StoryShow
import cx.aswin.boxlore.feature.history.story.StoryText
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val CLOSE_MS = 10 * MINUTE_MS

/** Rounding a share or an amount to words. */
object InsightsWording {
    private const val HALF_HOURS_FROM_MS = 90 * MINUTE_MS

    fun percent(share: Float): Int = (share * 100).roundToInt()

    /** [ms] in half hours from an hour and a half ("2½", "2,5"), in [locale]'s way of writing halves; null for less. */
    fun halfHours(ms: Long, locale: Locale): String? {
        if (ms < HALF_HOURS_FROM_MS) return null
        val halves = (ms.toDouble() * 2 / HOUR_MS).roundToInt()
        return when {
            halves % 2 == 0 -> (halves / 2).toString()
            locale.language in HALF_SIGN -> "${halves / 2}½"
            else -> NumberFormat.getInstance(locale).format(halves / 2.0)
        }
    }

    private val HALF_SIGN = setOf("en", "de")

    /** A day of the month as a sentence names it: "4th" in English, "1er" for the first in French, else the number. */
    fun dayOfMonth(day: Int, locale: Locale): String = when {
        locale.language == "en" -> "$day${englishEnding(day)}"
        locale.language == "fr" && day == 1 -> "1er"
        else -> day.toString()
    }

    private fun englishEnding(day: Int): String = when {
        day in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }

    /** "2 am", or "02:00" on a 24-hour clock. */
    fun hour(hour: Int, is24Hour: Boolean, locale: Locale): String {
        val format = IcuDateFormat.getInstanceForSkeleton(if (is24Hour) "Hm" else "ha", locale)
        format.timeZone = IcuTimeZone.getTimeZone("UTC")
        return format.format(Date(hour * HOUR_MS)).lowercase(locale)
    }
}

/** "You’re a midnight listener", its one word to colour marked. */
@Composable
internal fun ListeningClock.headline(): AnnotatedString = StoryNames.readBrackets(
    stringResource(
        when (kind) {
            ClockKind.MIDNIGHT -> R.string.history_ins_clock_midnight
            ClockKind.MORNING -> R.string.history_ins_clock_morning
            ClockKind.AFTERNOON -> R.string.history_ins_clock_afternoon
            ClockKind.EVENING -> R.string.history_ins_clock_evening
            ClockKind.NIGHT -> R.string.history_ins_clock_night
            ClockKind.ALL_DAY -> R.string.history_ins_clock_all_day
        },
    ),
)

/** "66 of your 78 hours came after midnight". */
@Composable
internal fun ListeningClock.fact(totalMs: Long): String {
    @StringRes val line = when (kind) {
        ClockKind.MIDNIGHT -> R.string.history_ins_clock_midnight_fact
        ClockKind.MORNING -> R.string.history_ins_clock_morning_fact
        ClockKind.AFTERNOON -> R.string.history_ins_clock_afternoon_fact
        ClockKind.EVENING -> R.string.history_ins_clock_evening_fact
        ClockKind.NIGHT -> R.string.history_ins_clock_night_fact
        ClockKind.ALL_DAY -> return stringResource(R.string.history_ins_clock_all_day_fact)
    }
    val (ms, total) = StoryText.ofTotal(kindMs, totalMs)
    return stringResource(line, ms, total)
}

/** The busiest hour ("2 am"), or the part of the day when only that is known. */
@Composable
internal fun ListeningClock.peakText(): String = peakHour?.let { hourText(it) } ?: partName(
    when (centerHour) {
        in 5..10 -> DayPart.MORNING
        in 11..16 -> DayPart.AFTERNOON
        in 17..21 -> DayPart.EVENING
        else -> DayPart.NIGHT
    },
)

@Composable
internal fun hourText(hour: Int): String = InsightsWording.hour(hour, DateFormat.is24HourFormat(LocalContext.current), currentLocale())

@Composable
internal fun partName(part: DayPart): String = stringResource(
    when (part) {
        DayPart.MORNING -> R.string.history_bucket_morning
        DayPart.AFTERNOON -> R.string.history_bucket_afternoon
        DayPart.EVENING -> R.string.history_bucket_evening
        DayPart.NIGHT -> R.string.history_bucket_night
    },
)

/** "About 2½ hours a day", or in minutes for less. */
@Composable
internal fun perDayText(perDayMs: Long): String {
    InsightsWording.halfHours(perDayMs, currentLocale())?.let { return stringResource(R.string.history_ins_per_day_hours, it) }
    val minutes = (perDayMs / MINUTE_MS).toInt()
    return if (minutes <= 0) stringResource(R.string.history_ins_per_day_under_minute) else pluralStringResource(R.plurals.history_ins_per_day_minutes, minutes, minutes)
}

/** "9 hours more than the 30 days before"; null when there is nothing fair to compare with or hardly any difference. */
@Composable
internal fun comparisonText(time: TimeListened, period: ListeningPeriod): String? {
    val previous = time.previousMs?.takeIf { it > 0L && abs(time.totalMs - it) >= MINUTE_MS } ?: return null
    val more = time.totalMs > previous
    val line = when (period) {
        ListeningPeriod.DAYS_7 -> if (more) R.string.history_ins_more_than_7 else R.string.history_ins_less_than_7
        ListeningPeriod.DAYS_30 -> if (more) R.string.history_ins_more_than_30 else R.string.history_ins_less_than_30
        ListeningPeriod.DAYS_180 -> if (more) R.string.history_ins_more_than_180 else R.string.history_ins_less_than_180
        ListeningPeriod.ALL -> return null
    }
    return stringResource(line, StoryText.roughlyApart(time.totalMs, previous))
}

/** The line under the streak: what it takes to keep or beat it. */
@Composable
internal fun Streak.line(): String = when (state) {
    StreakState.BROKEN, StreakState.BEHIND -> pluralStringResource(R.plurals.history_ins_best_run, best, best)
    StreakState.WAITING -> stringResource(R.string.history_ins_streak_waiting)
    StreakState.LEVEL -> stringResource(R.string.history_ins_streak_level)
    StreakState.LONGEST -> stringResource(R.string.history_ins_streak_longest)
}

/** "Fiction came out of nowhere", the genre marked to be coloured. */
@Composable
internal fun GenreStory.headline(): AnnotatedString {
    val line = when (move) {
        GenreMove.NEW -> R.string.history_ins_genre_new
        GenreMove.GREW -> R.string.history_ins_genre_grew
        GenreMove.SHRANK -> R.string.history_ins_genre_shrank
        GenreMove.LEADS -> R.string.history_ins_genre_leads
    }
    val name = StoryText.genre(main.genre)
    return StoryNames.read(stringResource(line, StoryNames.mark(if (move == GenreMove.LEADS) StoryText.genreInside(name, currentLocale()) else name)))
}

/** "the 30 days before", the period a genre is held against. */
@Composable
internal fun beforeText(period: ListeningPeriod): String = stringResource(
    when (period) {
        ListeningPeriod.DAYS_7 -> R.string.history_ins_before_7
        ListeningPeriod.DAYS_30 -> R.string.history_ins_before_30
        else -> R.string.history_ins_before_180
    },
)

/** "up from 8 h", "about the same" or "new"; its share of the listening when there is nothing to compare with. */
@Composable
internal fun GenreTime.changeText(totalMs: Long): String {
    val previous = previousMs ?: return stringResource(R.string.history_ins_share, InsightsWording.percent(ms.toFloat() / totalMs))
    val same = maxOf(previous / SAME_WITHIN, HOUR_MS / 2)
    return when {
        previous < MINUTE_MS -> stringResource(R.string.history_ins_genre_is_new)
        abs(ms - previous) <= same || StoryText.hoursShort(ms) == StoryText.hoursShort(previous) -> stringResource(R.string.history_ins_genre_same)
        ms > previous -> stringResource(R.string.history_ins_genre_up, StoryText.hoursShort(previous))
        else -> stringResource(R.string.history_ins_genre_down, StoryText.hoursShort(previous))
    }
}

private const val SAME_WITHIN = 8

/** "The Vergecast leads by 5 hours", the show's name marked to be coloured. */
@Composable
internal fun topShowsHeadline(shows: List<StoryShow>): AnnotatedString {
    val first = StoryNames.mark(shows.first().name)
    val second = shows.getOrNull(1) ?: return StoryNames.read(stringResource(R.string.history_ins_shows_only, first))
    val apart = StoryText.hoursApart(shows.first().ms, second.ms)
    return StoryNames.read(
        when {
            apart >= 1 -> pluralStringResource(R.plurals.history_ins_shows_lead, apart, first, apart)
            shows.first().ms - second.ms >= CLOSE_MS -> stringResource(R.string.history_ins_shows_ahead, first)
            else -> stringResource(R.string.history_ins_shows_close)
        },
    )
}

@Composable
internal fun leftHangingHeadline(shown: Int): String = stringResource(
    when (shown) {
        1 -> R.string.history_ins_left_one
        2 -> R.string.history_ins_left_two
        else -> R.string.history_ins_left_three
    },
)
