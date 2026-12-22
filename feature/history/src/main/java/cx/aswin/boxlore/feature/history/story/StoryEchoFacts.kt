package cx.aswin.boxlore.feature.history.story

import cx.aswin.boxlore.core.model.ListeningDayEpisode
import cx.aswin.boxlore.feature.history.insights.InsightsLogic

/** What Echo's lines check beyond what the cards show ([StoryEchoLines]): the month's genres, against the month before's. */
data class StoryEchoFacts(
    /** The genre with the most listening, this month and the month before; null when unknown or tied. */
    val leadingGenre: String? = null,
    val previousLeadingGenre: String? = null,
    /** Each played show's genre, by show, as the catalog names it. */
    val genreOf: Map<String, String> = emptyMap(),
    /** The share of the month's episodes that were finished. */
    val finishRate: Float = 0f,
) {
    internal companion object {
        fun of(data: StoryMonthData): StoryEchoFacts {
            val items = data.episodes.mapNotNull { data.history[it] }
            return StoryEchoFacts(
                leadingGenre = leading(data, data.rows),
                previousLeadingGenre = leading(data, data.previous),
                genreOf = (data.shows + data.shows(data.previous)).mapNotNull { show -> data.genre(show.podcastId)?.let { show.podcastId to it } }.toMap(),
                finishRate = if (items.isEmpty()) 0f else items.count { InsightsLogic.finished(it) }.toFloat() / items.size,
            )
        }

        private fun leading(data: StoryMonthData, rows: List<ListeningDayEpisode>): String? {
            val byGenre = rows.mapNotNull { row -> data.genre(row.podcastId)?.let { it to row.consumedMs } }.groupBy({ it.first }, { it.second }).mapValues { (_, ms) -> ms.sum() }
            val top = byGenre.maxByOrNull { it.value } ?: return null
            return top.key.takeIf { byGenre.count { it.value == top.value } == 1 }
        }
    }
}
