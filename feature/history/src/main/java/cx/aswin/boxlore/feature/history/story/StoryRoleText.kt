package cx.aswin.boxlore.feature.history.story

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import cx.aswin.boxlore.feature.history.R
import cx.aswin.boxlore.feature.history.insights.DayPart
import cx.aswin.boxlore.feature.history.insights.InsightsWording
import cx.aswin.boxlore.feature.history.timeline.TimelineTime
import cx.aswin.boxlore.feature.history.timeline.currentLocale
import java.time.temporal.ChronoUnit

/** The words of a card about what one show was to the listener. */
@StringRes
internal fun StoryInsight.ShowIs.eyebrow(): Int = when (role) {
    ShowRole.HABIT -> R.string.history_story_habit_eyebrow
    ShowRole.ARCHIVE -> R.string.history_story_archive_eyebrow
    ShowRole.DAY_ONE -> R.string.history_story_dayone_eyebrow
    ShowRole.CLOCK -> when (month.part) {
        DayPart.MORNING -> R.string.history_story_clock_morning
        DayPart.AFTERNOON -> R.string.history_story_clock_afternoon
        DayPart.EVENING -> R.string.history_story_clock_evening
        else -> R.string.history_story_clock_night
    }
    ShowRole.TO_THE_END -> R.string.history_story_fin_eyebrow
    ShowRole.DIP_IN -> R.string.history_story_dip_eyebrow
    ShowRole.FOUND -> R.string.history_story_found_eyebrow
    ShowRole.CAME_BACK -> R.string.history_story_back_eyebrow
}

/** A role's headline, with the show's name marked. */
@Composable
internal fun StoryInsight.ShowIs.sentence(): String {
    val name = StoryNames.mark(month.show.name)
    return when (role) {
        ShowRole.HABIT -> stringResource(R.string.history_story_habit_headline, name, month.days.size, month.listenedDays)
        ShowRole.ARCHIVE -> stringResource(R.string.history_story_archive_headline, name)
        ShowRole.DAY_ONE -> stringResource(R.string.history_story_dayone_headline, name)
        ShowRole.CLOCK -> stringResource(partLine(month.part ?: DayPart.NIGHT), name)
        ShowRole.TO_THE_END -> stringResource(R.string.history_story_fin_one, name)
        ShowRole.DIP_IN -> stringResource(R.string.history_story_dip_headline, name)
        ShowRole.FOUND -> stringResource(R.string.history_story_found_headline, name, TimelineTime.shortDate(month.days.first(), currentLocale()))
        ShowRole.CAME_BACK -> stringResource(R.string.history_story_back_headline, name)
    }
}

@StringRes
internal fun StoryInsight.ShowIs.teaserRes(): Int = when (role) {
    ShowRole.HABIT -> R.string.history_story_tease_habit
    ShowRole.ARCHIVE -> R.string.history_story_tease_archive
    ShowRole.DAY_ONE -> R.string.history_story_tease_dayone
    ShowRole.CLOCK -> when (month.part) {
        DayPart.MORNING -> R.string.history_story_tease_clock_morning
        DayPart.AFTERNOON -> R.string.history_story_tease_clock_afternoon
        DayPart.EVENING -> R.string.history_story_tease_clock_evening
        else -> R.string.history_story_tease_clock_night
    }
    ShowRole.TO_THE_END -> R.string.history_story_tease_finish_one
    ShowRole.DIP_IN -> R.string.history_story_tease_dip
    ShowRole.FOUND -> R.string.history_story_tease_found
    ShowRole.CAME_BACK -> R.string.history_story_tease_back
}

/** What the month did, after "My December" on the share card. */
@Composable
internal fun StoryInsight.ShowIs.shared(): String {
    val name = StoryNames.mark(month.show.name)
    return when (role) {
        ShowRole.HABIT -> stringResource(R.string.history_story_share_habit, name)
        ShowRole.ARCHIVE -> stringResource(R.string.history_story_share_archive, name)
        ShowRole.DAY_ONE -> stringResource(R.string.history_story_share_dayone, name)
        ShowRole.CLOCK -> stringResource(
            when (month.part) {
                DayPart.MORNING -> R.string.history_story_share_clock_morning
                DayPart.AFTERNOON -> R.string.history_story_share_clock_afternoon
                DayPart.EVENING -> R.string.history_story_share_clock_evening
                else -> R.string.history_story_share_clock_night
            },
            name,
        )
        ShowRole.TO_THE_END -> stringResource(R.string.history_story_share_finish)
        ShowRole.DIP_IN -> stringResource(R.string.history_story_share_dip, name)
        ShowRole.FOUND -> stringResource(R.string.history_story_share_found, name)
        ShowRole.CAME_BACK -> stringResource(R.string.history_story_share_back, name)
    }
}

/** A card's big number and what it counts. */
internal data class StoryStat(val number: String, val label: String)

@Composable
internal fun StoryInsight.ShowIs.stat(): StoryStat = when (role) {
    ShowRole.HABIT -> StoryStat(month.days.size.toString(), stringResource(R.string.history_story_habit_stat, month.listenedDays))
    ShowRole.ARCHIVE -> StoryStat(month.fresh.count { !it }.toString(), stringResource(R.string.history_story_archive_stat, month.fresh.size))
    ShowRole.DAY_ONE -> StoryStat(month.fresh.count { it }.toString(), stringResource(R.string.history_story_dayone_stat, month.fresh.size))
    ShowRole.CLOCK -> StoryStat(stringResource(R.string.history_ins_percent, InsightsWording.percent(month.parts.max())), stringResource(partStat(month.part ?: DayPart.NIGHT)))
    ShowRole.TO_THE_END, ShowRole.DIP_IN -> StoryStat(month.finished.toString(), stringResource(R.string.history_story_fin_stat, month.episodes.size))
    ShowRole.FOUND -> StoryStat(month.count.toString(), pluralStringResource(R.plurals.history_story_found_stat, month.count))
    ShowRole.CAME_BACK -> {
        val days = month.away?.let { ChronoUnit.DAYS.between(it, month.days.first()).toInt() } ?: 0
        StoryStat(days.toString(), pluralStringResource(R.plurals.history_story_back_stat, days))
    }
}

/** "at night": which part of the day a share is of. */
@StringRes
internal fun partStat(part: DayPart): Int = when (part) {
    DayPart.MORNING -> R.string.history_story_stat_morning
    DayPart.AFTERNOON -> R.string.history_story_stat_afternoon
    DayPart.EVENING -> R.string.history_story_stat_evening
    DayPart.NIGHT -> R.string.history_story_stat_night
}
