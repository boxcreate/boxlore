package cx.aswin.boxlore.feature.home.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.CarouselState
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.feature.home.HeroPromoUi
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.HomeSectionsUiState
import cx.aswin.boxlore.feature.home.SmartHeroItem
import kotlinx.coroutines.flow.drop

/**
 * The hero's pages: [itemCount] hero items with the campaign slide at [promoAt] (null without one).
 * Pages are what the carousel and Marquee's pager show and what `HomeSectionsUiState.heroIndex`
 * saves; item indices are what playback, details and swipe analytics report, so the slide never
 * shifts a show's carousel position.
 */
@Immutable
internal data class HeroPages(val itemCount: Int, val promoAt: Int?) {
    val size: Int get() = itemCount + if (promoAt != null) 1 else 0

    fun isPromo(page: Int): Boolean = page == promoAt

    /** The hero item on [page], which is not the slide: pages after the slide are one item back. */
    fun itemIndex(page: Int): Int = if (promoAt != null && page > promoAt) page - 1 else page

    /** The page that shows hero item [index]. */
    fun pageOf(index: Int): Int = if (promoAt != null && index >= promoAt) index + 1 else index

    /** Up to [count] hero item pages after [page], wrapping round, never the slide or [page] itself. */
    fun nextItemPages(page: Int, count: Int): List<Int> = (1 until size).map { (page + it) % size }.filterNot(::isPromo).take(count)

    companion object {
        fun of(items: List<SmartHeroItem>, promo: HeroPromoUi?): HeroPages = HeroPages(items.size, promo?.let { promoSlot(items, it.position, it.atEnd) })

        /**
         * Where the slide goes: first, or with [CampaignHeroPosition.AFTER_RESUME] right after a
         * leading Resume card (single or collection), so one-tap Resume stays first. Without one, first.
         * A slide the listener's rules moved to the end ([atEnd]) is the last page.
         */
        fun promoSlot(items: List<SmartHeroItem>, position: CampaignHeroPosition, atEnd: Boolean = false): Int {
            if (atEnd) return items.size
            val leadingResume = items.firstOrNull()?.type.let { it == HeroType.RESUME || it == HeroType.RESUME_GRID }
            return if (position == CampaignHeroPosition.AFTER_RESUME && leadingResume) 1 else 0
        }

        /**
         * The page [index] becomes when the slide moves from [from] to [to] (null: none), so the
         * listener stays on the same card: removing the slide moves every later page back one (the
         * slide's own page then shows the card after it), and adding it moves every page from its
         * slot on forward one. A listener on the slide when it moves stays on it, unless it was sent
         * away ([leaveSlide]: its × or rules sending it to the hero's end): then, as when it goes, its
         * page shows the card after it.
         */
        fun shiftIndex(index: Int, from: Int?, to: Int?, leaveSlide: Boolean = false): Int {
            if (from != null && to != null && index == from) return if (leaveSlide) from else to
            var page = index
            if (from != null && page > from) page -= 1
            if (to != null && page >= to) page += 1
            return page.coerceAtLeast(0)
        }
    }
}

/**
 * The campaign slide moving from page [from] (at the hero's end when [wasAtEnd]) to [to] (at its end when
 * [atEnd]); null is no slide.
 */
internal data class HeroSlideMove(val from: Int?, val wasAtEnd: Boolean, val to: Int?, val atEnd: Boolean) {
    /** The listener on page [index] is on the slide and it leaves them: it goes, or is sent to the hero's end. */
    fun sendsAway(index: Int): Boolean = index == from && (to == null || (atEnd && !wasAtEnd))

    /** It comes back where the listener had it: from nowhere, or from the end (Undo). */
    val returns: Boolean get() = to != null && (from == null || (wasAtEnd && !atEnd))

    /** The page [index] becomes ([HeroPages.shiftIndex]). */
    fun shift(index: Int): Int = HeroPages.shiftIndex(index, from, to, leaveSlide = sendsAway(index))
}

/**
 * The carousel's state, starting on the page the listener is on ([HomeSectionsUiState.heroIndex], shared
 * with Marquee's pager so folding or unfolding keeps it; [pending] while the slide's art decodes). Only a
 * scroll the listener makes moves it: a row that can't bring the card to its start (the last cards of a
 * wide row) still shows it, and keeps it for Marquee when the phone folds again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHeroCarouselState(pages: HeroPages, sections: HomeSectionsUiState?, pending: Boolean): CarouselState {
    val state = rememberCarouselState(initialItem = sections?.heroPage(pages, pending) ?: 0) { pages.size }
    if (sections != null) {
        val current by rememberUpdatedState(pages to pending)
        LaunchedEffect(state, sections) {
            snapshotFlow { state.isScrollInProgress }.drop(1).collect { scrolling ->
                if (!scrolling) sections.settleHeroPage(state.currentItem, current.first, current.second)
            }
        }
    }
    return state
}

/**
 * How long Marquee stays on [page]: the slide as long as a Spotlight card ([MarqueePromoMillis]) or its
 * animation's play ([promoPlayMillis]), whichever is longer; a hero item as [marqueeDwellMillis] says.
 */
internal fun marqueePageDwellMillis(items: List<SmartHeroItem>, pages: HeroPages, page: Int, promoPlayMillis: Long = 0L): Long =
    if (pages.isPromo(page)) maxOf(MarqueePromoMillis, promoPlayMillis) else marqueeDwellMillis(items[pages.itemIndex(page)])
