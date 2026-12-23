package cx.aswin.boxlore.feature.history.timeline

import cx.aswin.boxlore.core.designsystem.list.LazyListKeyPolicy
import java.time.LocalDate
import java.time.YearMonth

/** What the Timeline tab shows and how: built content, the chosen filter and grouping, the search text, today and the runs opened. */
data class TimelineTabState(
    val content: TimelineContent,
    val filter: TimelineFilter,
    val grouping: TimelineGrouping,
    val query: String,
    val today: LocalDate,
    val openRuns: Set<String> = emptySet(),
)

/** How a day stands out in its month. */
enum class DayLook {
    /** The newest day of the list. */
    LATEST,

    /** Its month's biggest. */
    BIGGEST,
    PLAIN,
}

/**
 * Where a row stands in its day's connected rows; the first one carries the day itself ([day]) at its
 * side, and the others take the whole width, the next one ([underDay]) reaching out below the day.
 */
data class RowPlace(val first: Boolean, val last: Boolean, val day: TimelineDay? = null, val look: DayLook = DayLook.PLAIN, val underDay: Boolean = false)

/** Episodes of one show played one after another in a day, newest first, told as one block. */
data class TimelineRun(val episodes: List<TimelineEpisode>) {
    /** From the episode it began with, so it stays the same run while more are played. */
    val key: String get() = "run_${episodes.last().item.episodeId}"

    /** When it began and ended; null when the first episode was begun on another day. */
    val startedAt: Long? get() = episodes.last().item.firstPlayedAt?.takeIf { it > 0L && endedAt - it in 0 until DAY_MS }
    val endedAt: Long get() = episodes.first().item.lastPlayedAt

    private companion object {
        const val DAY_MS = 24 * 3_600_000L
    }
}

/** One item of the Timeline list, with the day it belongs to (for the fast scroller and Jump to a day). */
sealed interface TimelineEntry {
    val key: String
    val date: LocalDate?

    data object Search : TimelineEntry {
        override val key = "search"
        override val date: LocalDate? = null
    }

    data object JumpBackIn : TimelineEntry {
        override val key = "jump_back_in"
        override val date: LocalDate? = null
    }

    data object Chips : TimelineEntry {
        override val key = "chips"
        override val date: LocalDate? = null
    }

    data class Month(val month: TimelineMonth, val isFirst: Boolean) : TimelineEntry {
        override val key = "month_${month.month}"
        override val date: LocalDate = month.days.firstOrNull()?.date ?: month.month.atEndOfMonth()
    }

    /** The space a day starts with; the day itself is drawn beside its first row, so it leaves with it. */
    data class Day(val day: TimelineDay) : TimelineEntry {
        override val key = "day_${day.date}"
        override val date: LocalDate = day.date
    }

    data class Episode(val episode: TimelineEpisode, override val date: LocalDate, val place: RowPlace) : TimelineEntry {
        override val key = "episode_${episode.item.episodeId}"
    }

    data class Run(val run: TimelineRun, override val date: LocalDate, val place: RowPlace, val open: Boolean) : TimelineEntry {
        override val key = run.key
    }

    data class Show(val show: TimelineShow, val month: YearMonth) : TimelineEntry {
        override val key = "show_${month}_${show.podcastId}"
        override val date: LocalDate = month.atEndOfMonth()
    }

    data object NoResults : TimelineEntry {
        override val key = "no_results"
        override val date: LocalDate? = null
    }
}

/** Jump back in shows by day with no search; by show or while searching it folds away. */
internal fun timelineShowsJumpBackIn(state: TimelineTabState): Boolean =
    state.grouping == TimelineGrouping.DAYS && state.query.isBlank() && state.content.jumpBackIn.isNotEmpty()

/**
 * The list's entries for [state], top to bottom. Jump back in stays listed while it has episodes, even
 * when [timelineShowsJumpBackIn] is false, so switching Days|Shows folds it smoothly instead of
 * moving everything below, the toggle included, by its full height in one frame.
 */
internal fun timelineEntries(state: TimelineTabState): List<TimelineEntry> {
    val entries = mutableListOf<TimelineEntry>(TimelineEntry.Search)
    if (state.content.jumpBackIn.isNotEmpty()) entries += TimelineEntry.JumpBackIn
    entries += TimelineEntry.Chips
    state.content.months.forEachIndexed { index, month ->
        entries += TimelineEntry.Month(month, isFirst = index == 0)
        when (state.grouping) {
            TimelineGrouping.DAYS -> month.days.forEachIndexed { place, day -> entries += TimelineDays.entries(day, TimelineDays.look(month, place, newest = index == 0 && place == 0), state) }
            TimelineGrouping.SHOWS -> month.shows.forEach { entries += TimelineEntry.Show(it, month.month) }
        }
    }
    if (state.content.months.isEmpty()) entries += TimelineEntry.NoResults
    // An episode is listed under one day only; drop any repeat key so the list never sees one twice.
    return LazyListKeyPolicy.deduplicateById(entries) { it.key }
}

/** A day of the list: its episodes, with long runs of one show folded into a block. */
internal object TimelineDays {
    /** This many episodes of one show in a row fold into one block. */
    const val RUN_FROM = 4

    /** A month's biggest day stands out once there are a few to compare. */
    private const val BIGGEST_FROM_DAYS = 3

    fun look(month: TimelineMonth, index: Int, newest: Boolean): DayLook {
        val timed = month.days.filter { it.listenedMs > 0L }
        return when {
            timed.size >= BIGGEST_FROM_DAYS && month.days[index].date == timed.maxBy { it.listenedMs }.date -> DayLook.BIGGEST
            newest -> DayLook.LATEST
            else -> DayLook.PLAIN
        }
    }

    fun entries(day: TimelineDay, look: DayLook, state: TimelineTabState): List<TimelineEntry> {
        val episodes = LazyListKeyPolicy.deduplicateById(day.episodes) { it.item.episodeId }
        // A filter or search is after episodes: they are all shown.
        val folds = state.filter == TimelineFilter.ALL && state.query.isBlank()
        val rows = mutableListOf<(RowPlace) -> TimelineEntry>()
        runs(episodes).forEach { run ->
            val block = TimelineRun(run).takeIf { folds && run.size >= RUN_FROM }
            if (block != null) rows += { place -> TimelineEntry.Run(block, day.date, place, open = block.key in state.openRuns) }
            if (block == null || block.key in state.openRuns) run.forEach { episode -> rows += { place -> TimelineEntry.Episode(episode, day.date, place) } }
        }
        return listOf(TimelineEntry.Day(day)) + rows.mapIndexed { index, row -> row(RowPlace(index == 0, index == rows.lastIndex, day.takeIf { index == 0 }, look, underDay = index == 1)) }
    }

    /** [episodes] split wherever the show changes. */
    private fun runs(episodes: List<TimelineEpisode>): List<List<TimelineEpisode>> {
        val runs = mutableListOf<MutableList<TimelineEpisode>>()
        episodes.forEach { episode ->
            val current = runs.lastOrNull()
            if (current != null && current.last().item.podcastId == episode.item.podcastId) current += episode else runs += mutableListOf(episode)
        }
        return runs
    }
}

/**
 * The index to scroll to for [target]: its day; else the nearest later day, since an episode heard
 * on [target] shows on the day it was last played (a calendar day can be listened on without being
 * any row's last play); else the first day before it, else the oldest day.
 */
internal fun timelineIndexFor(entries: List<TimelineEntry>, target: LocalDate): Int? {
    val dayIndexes = entries.withIndex().filter { (_, entry) -> entry is TimelineEntry.Day || entry is TimelineEntry.Month }
    if (dayIndexes.isEmpty()) return null
    val days = dayIndexes.filter { (_, entry) -> entry is TimelineEntry.Day }
    days.firstOrNull { (_, entry) -> entry.date == target }?.let { return it.index }
    // Newest first: the last day after the target is the nearest one.
    days.lastOrNull { (_, entry) -> entry.date?.let { it > target } == true }?.let { return it.index }
    days.firstOrNull { (_, entry) -> entry.date?.let { it <= target } == true }?.let { return it.index }
    return dayIndexes.firstOrNull { (_, entry) -> entry.date?.let { it <= target } == true }?.index ?: dayIndexes.last().index
}
