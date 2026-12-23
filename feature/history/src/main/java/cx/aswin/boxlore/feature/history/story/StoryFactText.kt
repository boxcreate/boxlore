package cx.aswin.boxlore.feature.history.story

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsWording
import cx.aswin.boxlore.feature.history.insights.bigDayHeadline
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import cx.aswin.boxlore.feature.history.timeline.durationText
import java.time.format.TextStyle
import kotlin.math.roundToInt

// The words of the cards about the listener.

// A number beside most people's

@StringRes
internal fun ComparedKind.eyebrow(): Int = when (this) {
    ComparedKind.FINISH_RATE -> R.string.history_story_fin_eyebrow
    ComparedKind.GENRE -> R.string.history_story_genre_eyebrow
    ComparedKind.EPISODE_LENGTH -> R.string.history_story_length_eyebrow
    ComparedKind.FRESH -> R.string.history_story_fresh_eyebrow
    ComparedKind.SHOW_COUNT -> R.string.history_story_count_eyebrow
    ComparedKind.USUAL -> R.string.history_story_usual_eyebrow
}

@Composable
internal fun StoryInsight.Compared.sentences(): List<String> = when (kind) {
    ComparedKind.FINISH_RATE -> listOf(stringResource(if (more) R.string.history_story_rate_more else R.string.history_story_rate_less))
    ComparedKind.GENRE -> listOf(stringResource(R.string.history_story_genre_headline, markedGenre()))
    ComparedKind.EPISODE_LENGTH -> listOf(stringResource(if (more) R.string.history_story_minutes_long else R.string.history_story_minutes_short))
    ComparedKind.FRESH -> listOf(stringResource(if (more) R.string.history_story_fresh_more else R.string.history_story_fresh_less))
    ComparedKind.USUAL -> listOf(stringResource(if (more) R.string.history_story_usual_more else R.string.history_story_usual_less))
    ComparedKind.SHOW_COUNT -> {
        val (count, usual) = yours.roundToInt() to usual.roundToInt()
        listOf(pluralStringResource(if (more) R.plurals.history_story_count_many else R.plurals.history_story_count_few, count, count), pluralStringResource(R.plurals.history_story_count_most, usual, usual))
    }
}

@Composable
private fun StoryInsight.Compared.markedGenre(): String = StoryNames.mark(StoryText.genreInside(StoryText.genre(genre.orEmpty()), currentLocale()))

@StringRes
internal fun StoryInsight.Compared.teaserRes(): Int = when (kind) {
    ComparedKind.FINISH_RATE -> R.string.history_story_tease_rate
    ComparedKind.GENRE -> R.string.history_story_tease_genre
    ComparedKind.EPISODE_LENGTH -> R.string.history_story_tease_length
    ComparedKind.FRESH -> R.string.history_story_tease_fresh
    ComparedKind.SHOW_COUNT -> if (more) R.string.history_story_tease_count_many else R.string.history_story_tease_count_few
    ComparedKind.USUAL -> if (more) R.string.history_story_tease_usual_more else R.string.history_story_tease_usual_less
}

@Composable
internal fun StoryInsight.Compared.shared(): String {
    val count = yours.roundToInt()
    return when (kind) {
        ComparedKind.FINISH_RATE -> stringResource(if (more) R.string.history_story_share_finish else R.string.history_story_share_rate_less)
        ComparedKind.GENRE -> stringResource(R.string.history_story_share_genre_big, markedGenre())
        ComparedKind.EPISODE_LENGTH -> stringResource(if (more) R.string.history_story_share_long else R.string.history_story_share_short)
        ComparedKind.FRESH -> stringResource(if (more) R.string.history_story_share_fresh_more else R.string.history_story_share_fresh_less)
        ComparedKind.SHOW_COUNT -> pluralStringResource(if (more) R.plurals.history_story_share_count_many else R.plurals.history_story_share_count_few, count, count)
        ComparedKind.USUAL -> stringResource(if (more) R.string.history_story_share_more else R.string.history_story_share_less)
    }
}

/** [value] as its card shows it: a share, a length, a number of shows or an amount of listening. */
@Composable
internal fun ComparedKind.amount(value: Float): String = when (this) {
    ComparedKind.FINISH_RATE, ComparedKind.GENRE, ComparedKind.FRESH -> stringResource(R.string.history_ins_percent, InsightsWording.percent(value))
    ComparedKind.EPISODE_LENGTH -> durationText((value * MINUTE_MS).toLong())
    ComparedKind.SHOW_COUNT -> value.roundToInt().toString()
    ComparedKind.USUAL -> StoryText.hoursShort(value.toLong())
}

private const val MINUTE_MS = 60_000L

/** Whose number the listener's stands beside. */
@StringRes
internal fun ComparedKind.against(): Int = when (this) {
    ComparedKind.GENRE -> R.string.history_story_average
    ComparedKind.USUAL -> R.string.history_story_your_usual
    else -> R.string.history_story_most_people
}

// The other facts

@Composable
internal fun StoryInsight.OneShow.sentence(): String {
    val name = StoryNames.mark(top.name)
    val before = tookOverFrom
    return when {
        otherCount == 0 -> stringResource(R.string.history_ins_shows_only, name)
        monthsLed > 1 -> pluralStringResource(R.plurals.history_story_one_led, monthsLed, name, monthsLed)
        overHalf -> stringResource(R.string.history_story_one_headline, name)
        before != null -> stringResource(R.string.history_story_one_took, name, StoryNames.mark(before.name))
        else -> stringResource(R.string.history_story_one_most, name)
    }
}

@StringRes
internal fun StoryInsight.OneShow.teaserRes(): Int = when {
    otherCount == 0 -> R.string.history_story_tease_one_most
    monthsLed > 1 -> R.string.history_story_tease_one_led
    overHalf -> R.string.history_story_tease_one_show
    tookOverFrom != null -> R.string.history_story_tease_one_took
    else -> R.string.history_story_tease_one_most
}

@Composable
internal fun StoryInsight.Tried.sentences(): List<String> {
    val count = kept.size + once.size
    val back = when {
        count == 1 && kept.isEmpty() -> stringResource(R.string.history_story_tried_one)
        kept.isEmpty() -> stringResource(R.string.history_story_tried_none)
        once.isEmpty() -> stringResource(R.string.history_story_tried_all)
        else -> pluralStringResource(R.plurals.history_story_tried_kept, kept.size, kept.size)
    }
    return listOf(pluralStringResource(R.plurals.history_story_tried_headline, count, count), back)
}

/** The listener's part of the day, its one word to colour in brackets. */
@StringRes
internal fun StoryInsight.DayClock.clockLine(): Int = when (part) {
    DayPart.MORNING -> R.string.history_ins_clock_morning
    DayPart.AFTERNOON -> R.string.history_ins_clock_afternoon
    DayPart.EVENING -> R.string.history_ins_clock_evening
    DayPart.NIGHT -> R.string.history_ins_clock_night
}

@Composable
internal fun StoryInsight.DayClock.shared(): String = stringResource(
    when (part) {
        DayPart.MORNING -> R.string.history_story_share_morning
        DayPart.AFTERNOON -> R.string.history_story_share_afternoon
        DayPart.EVENING -> R.string.history_story_share_evening
        DayPart.NIGHT -> R.string.history_story_share_night
    },
)

/** "The 20th was your big day": the day, then what it was made of. */
@Composable
internal fun StoryInsight.BigDay.sentences(): List<String> {
    val name = StoryNames.mark(show.name)
    val made = if (show.ms * 2 > ms) stringResource(R.string.history_ins_big_day_mostly, durationText(ms), name) else stringResource(R.string.history_story_day_led, durationText(ms), name)
    return listOf(bigDayHeadline(date) + ".", made)
}

@Composable
internal fun StoryInsight.Week.dayName(): String = day?.getDisplayName(TextStyle.FULL, currentLocale()).orEmpty()
