package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import kotlin.math.abs

/** What changed since the month before: a genre that took over, or clearly more or less listening. */
internal object StoryChangePattern {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val PREVIOUS_MIN_MS = HOUR_MS
    private const val MONTH_MIN_MS = 30 * MINUTE_MS
    private const val TOTAL_CHANGE = 0.25f
    private const val SHARE_RISE = 0.2f

    /** Below this, two months differ by too little to be worth a headline. */
    private const val CHANGE_MIN_MS = HOUR_MS
    private const val GENRES_KNOWN = 0.7f
    private const val GROUPS = 3
    private const val GROUP_SHOWS = 2

    /** Timing has to have started by this day of the month before, or it holds only part of that month. */
    private const val PREVIOUS_FROM_DAY = 7

    fun find(data: StoryMonthData): StoryInsight.Changed? {
        if (!comparable(data)) return null
        val byGenre = genresKnown(data, data.rows) && genresKnown(data, data.previous)
        val all = groups(data, byGenre)
        val riser = if (byGenre) riser(all, data) else null
        val delta = data.totalMs - data.previousMs
        val change = abs(delta).toFloat() / maxOf(data.totalMs, data.previousMs)
        val clear = abs(delta) >= CHANGE_MIN_MS && abs(delta) >= data.previousMs * TOTAL_CHANGE
        val named = all.filter { it.name != null }
        val shrank = named.minByOrNull { it.gainedMs } ?: return null
        val lost = shrank.takeIf { it.gainedMs <= -CHANGE_MIN_MS }
        val (kind, main) = when {
            riser != null -> (if (lost != null) ChangeKind.TOOK_OVER else ChangeKind.ADDED) to riser
            !clear -> return null
            delta > 0 -> ChangeKind.MORE to named.maxBy { it.gainedMs }
            else -> ChangeKind.LESS to shrank
        }
        return StoryInsight.Changed(
            strength = StoryPatterns.score(1f, maxOf(riser?.let { shareRise(it, data) / 0.5f } ?: 0f, if (clear) change / 0.6f else 0f)),
            kind = kind,
            previousMs = data.previousMs,
            totalMs = data.totalMs,
            groups = shown(all, main, lost),
            main = main,
            mainMovedMost = movedMost(main, all),
            lost = lost.takeIf { kind == ChangeKind.TOOK_OVER },
        )
    }

    /** Whether [main] moved at least as much as the listening whose genre or show isn't known. */
    private fun movedMost(main: ChangeGroup, all: List<ChangeGroup>): Boolean {
        val unnamed = all.firstOrNull { it.name == null } ?: return true
        return if (main.gainedMs < 0L) main.gainedMs <= unnamed.gainedMs else main.gainedMs >= unnamed.gainedMs
    }

    /** Both months hold enough listening, and the one before was timed nearly from its start. */
    private fun comparable(data: StoryMonthData): Boolean =
        data.previousMs >= PREVIOUS_MIN_MS && data.totalMs >= MONTH_MIN_MS && data.firstTimed <= data.month.minusMonths(1).atDay(PREVIOUS_FROM_DAY)

    private fun genresKnown(data: StoryMonthData, rows: List<ListeningDayEpisode>): Boolean =
        rows.filter { data.genre(it.podcastId) != null }.sumOf { it.consumedMs } >= rows.sumOf { it.consumedMs } * GENRES_KNOWN

    /** The genre whose part of the listening grew most, when it grew clearly. */
    private fun riser(all: List<ChangeGroup>, data: StoryMonthData): ChangeGroup? =
        all.filter { it.name != null }.maxByOrNull { shareRise(it, data) }?.takeIf { shareRise(it, data) >= SHARE_RISE && it.gainedMs >= CHANGE_MIN_MS }

    private fun shareRise(group: ChangeGroup, data: StoryMonthData): Float = group.ms.toFloat() / data.totalMs - group.previousMs.toFloat() / data.previousMs

    private fun groups(data: StoryMonthData, byGenre: Boolean): List<ChangeGroup> {
        val showName = { podcastId: String -> data.show(podcastId, 0L).name.ifEmpty { null } }
        // Shows by their id: two may share a name.
        val key = { row: ListeningDayEpisode -> if (byGenre) data.genre(row.podcastId) else row.podcastId.takeIf { showName(it) != null } }
        val now = data.rows.groupBy(key)
        val before = data.previous.groupBy(key)
        return (now.keys + before.keys).map { group ->
            val rows = now[group].orEmpty()
            val name = if (byGenre) group else group?.let(showName)
            // A group that is gone shows what it used to be.
            ChangeGroup(name, before[group].orEmpty().sumOf { it.consumedMs }, rows.sumOf { it.consumedMs }, data.shows(rows.ifEmpty { before[group].orEmpty() }).take(GROUP_SHOWS), byGenre)
        }
    }

    /**
     * [lost] and the biggest others by name, then the rest together, and [main] last: a month's end of its
     * band can be too thin for its label, which then has the open space under the chart.
     */
    private fun shown(all: List<ChangeGroup>, main: ChangeGroup, lost: ChangeGroup?): List<ChangeGroup> {
        val named = all.filter { it.name != null }.sortedByDescending { it.previousMs + it.ms }
        val picked = (listOfNotNull(main, lost) + named).distinct().take(GROUPS).sortedByDescending { it.previousMs }
        val rest = all - picked.toSet()
        val other = ChangeGroup(null, rest.sumOf { it.previousMs }, rest.sumOf { it.ms }, emptyList()).takeIf { it.previousMs + it.ms > 0L }
        return (picked - main) + listOfNotNull(other, main)
    }
}
