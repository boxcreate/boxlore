package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.model.ListeningPeriod
import cx.aswin.boxlore.feature.history.story.StoryPalette
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette
import cx.aswin.boxlore.feature.history.timeline.TimelineEpisodeActions
import java.time.LocalDate

/** The Insights tab's callbacks. */
internal class InsightsCallbacks(
    val onPeriodChange: (ListeningPeriod) -> Unit,
    val onOpenDay: (LocalDate) -> Unit,
    val onOpenShow: (podcastId: String) -> Unit,
    val onReviewInProgress: () -> Unit,
    val episode: TimelineEpisodeActions,
)

/** A card of the Insights list and its key. */
internal class InsightsItem(val key: String, val content: @Composable () -> Unit)

/** What the Insights list shows of the monthly stories: the latest one's card, and the earlier months below the cards. */
internal class InsightsStories(val latest: InsightsItem? = null, val earlier: List<InsightsItem> = emptyList())

/** The Insights list's test tag. */
const val INSIGHTS_LIST_TAG = "insights_list"

/** How the Insights cards are laid out: in one column, or two on large tablets, under the page's [header]. */
internal class InsightsLayout(val columns: Int, val header: HistoryHeader, val listState: LazyStaggeredGridState, val place: InsightsPlace) {
    companion object {
        /** Insights uses two columns from this content width. */
        const val TWO_COLUMN_WIDTH_DP = 1_000f

        fun columns(contentWidthDp: Float): Int = if (contentWidthDp >= TWO_COLUMN_WIDTH_DP) 2 else 1
    }
}

/**
 * The Insights tab: what the period's listening tells, one colourful card an insight; while boxlore has
 * timed fewer than five days of listening, what history alone can say. On two columns each card goes to
 * the shorter one, so the cards pack without gaps and keep their order from the top.
 */
@Composable
internal fun InsightsTab(content: InsightsContent, period: ListeningPeriod, today: LocalDate, callbacks: InsightsCallbacks, stories: InsightsStories, layout: InsightsLayout, bottomPadding: androidx.compose.ui.unit.Dp) {
    val palette = rememberStoryPalette()
    val items = if (content.hasEnoughTiming) insightItems(content, period, today, callbacks, stories, InsightsLook(palette, layout.header)) else earlyItems(content.early, InsightsLook(palette, layout.header))
    val immersive = layout.header.immersive
    // Under an immersive header the list runs behind the bar, so a card brought to the top has to clear it.
    KeepCardInView(layout, items.map { it.key }, under = if (immersive) with(LocalDensity.current) { layout.header.barHeight.roundToPx() } else 0)
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(layout.columns),
        state = layout.listState,
        contentPadding = PaddingValues(start = if (immersive) 0.dp else 16.dp, end = if (immersive) 0.dp else 16.dp, top = if (immersive) 0.dp else layout.header.barHeight + 8.dp, bottom = bottomPadding),
        verticalItemSpacing = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().testTag(INSIGHTS_LIST_TAG),
    ) {
        items.forEachIndexed { index, item ->
            // The immersive header runs edge to edge; the cards below it stand in from the window's edges.
            item(key = item.key) { Box(if (immersive && index > 0) Modifier.padding(horizontal = 12.dp) else Modifier) { item.content() } }
        }
    }
}

/** The header's list key, with little listening timed or all of it. */
internal const val HERO_KEY = "hero"

/** The colours of the cards and the header they stand under. */
internal class InsightsLook(val palette: StoryPalette, val header: HistoryHeader)

/** The cards in order, each with its list key; an insight the listening can't tell isn't there. */
private fun insightItems(content: InsightsContent, period: ListeningPeriod, today: LocalDate, callbacks: InsightsCallbacks, stories: InsightsStories, look: InsightsLook): List<InsightsItem> = buildList {
    val palette = look.palette
    add(InsightsItem(HERO_KEY) { InsightsHero(content.clock, content.time.totalMs, period, callbacks.onPeriodChange, look.header, palette) })
    add(InsightsItem("totals") { TotalsCard(content.time, content.streak, period, palette) })
    stories.latest?.let(::add)
    content.genres?.let { add(InsightsItem("genres") { GenresCard(it, period, palette) }) }
    if (content.topShows.isNotEmpty()) add(InsightsItem("top_shows") { TopShowsCard(content.topShows, palette, callbacks.onOpenShow) })
    add(InsightsItem("month") { MonthCard(content.month, today, palette, callbacks.onOpenDay) })
    add(InsightsItem("records") { RecordsCard(content.records, palette) })
    content.finishes?.let { add(InsightsItem("finishes") { FinishersCard(it, content.month.month, palette) }) }
    if (content.leftHanging.latest.isNotEmpty()) add(InsightsItem("left_hanging") { LeftHangingCard(content.leftHanging, callbacks.episode, callbacks.onReviewInProgress) })
    addAll(stories.earlier)
}

/**
 * Where the listener is among the Insights cards: the card at the top of the list ([anchor]), how far
 * into it, the columns it was laid out in and how much of it the bar covered. Held by the screen and saved, so a window change while
 * Timeline is open, or the activity being recreated, still brings the listener back to the same card.
 */
internal class InsightsPlace(var anchor: String? = null, var columns: Int = 0, var offset: Int = 0, var under: Int = 0) {
    companion object {
        val Saver: Saver<InsightsPlace, Any> = listSaver(
            save = { listOf(it.anchor.orEmpty(), it.columns, it.offset, it.under) },
            restore = { InsightsPlace((it[0] as String).ifEmpty { null }, it[1] as Int, it[2] as Int, it[3] as Int) },
        )
    }
}

/** The header starts under the bar, which covers nothing of it; every other card starts at the bar's edge. */
private fun coveredBy(isHeader: Boolean, under: Int): Int = if (isHeader) under else 0

/** A card's place in the list, and how far into it the list starts. */
private class CardPlace(val index: Int, val offset: Int)

/**
 * Keeps the listener on their card when the number of columns or the part of the list under the bar
 * ([under]) changes: the card at the top (kept while it is still in the upper half beside another, so
 * going back to one column returns to it) is brought back to the top in the new layout, as far into it
 * as the listener had scrolled.
 */
@Composable
private fun KeepCardInView(layout: InsightsLayout, keys: List<String>, under: Int) {
    val place = layout.place
    val state = layout.listState
    val covered by rememberUpdatedState(under)
    LaunchedEffect(state, place) {
        snapshotFlow {
            val lowest = covered + state.layoutInfo.viewportSize.height / 2
            state.layoutInfo.visibleItemsInfo.filter { it.offset.y <= lowest && it.offset.y + it.size.height > covered }.sortedBy { it.index }.map { it.key as? String to covered - it.offset.y }
        }.collect { near ->
            val card = near.firstOrNull { it.first == place.anchor } ?: near.firstOrNull { it.second >= 0 } ?: return@collect
            place.anchor = card.first
            place.offset = card.second - coveredBy(card.first == HERO_KEY, covered)
        }
    }
    val back = remember(layout.columns, under) {
        val changed = place.columns != 0 && (place.columns != layout.columns || place.under != under)
        place.columns = layout.columns
        place.under = under
        val index = keys.indexOf(place.anchor)
        // The first card stays where it is: at the very top there is nothing to bring back.
        val moves = changed && (index > 0 || place.offset > 0)
        if (moves) CardPlace(maxOf(index, 0), maxOf(place.offset, 0) - under + coveredBy(index <= 0, under)) else null
    } ?: return
    // While composing the new layout, before the list measures it: ask it to open at the card.
    remember(back) { back.also { state.requestScrollToItem(it.index, it.offset) } }
    LaunchedEffect(back) {
        // Going to fewer columns the grid opens at whichever old column started higher: with its new columns laid out, go to the card.
        withFrameNanos { }
        state.scrollToItem(back.index, back.offset)
        place.anchor = keys.getOrNull(back.index)
    }
}
