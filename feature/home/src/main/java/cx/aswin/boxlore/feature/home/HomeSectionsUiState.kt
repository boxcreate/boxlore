package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import cx.aswin.boxlore.feature.home.components.DailyBriefingCardState
import cx.aswin.boxlore.feature.home.components.HeroPages
import cx.aswin.boxlore.feature.home.components.HeroSlideMove

/**
 * Where the listener is inside Your shows and the Brief: the Daily and Offline mix rails' scroll, each
 * selected show's episode list scroll, the Brief's hide step and story list, and which menu is open.
 * Home's grid swaps its items when a window crosses the tablet size, a foldable opens or closes, or
 * the Brief appears beside Your shows on a tablet, which used to rebuild these sections from scratch.
 * Home holds this above the grid and saves it, so they stay put in both directions and after the
 * activity is recreated.
 */
@Stable
@Suppress("LongParameterList") // One saved value per section, restored together by [Saver].
internal class HomeSectionsUiState(
    val dailyRail: LazyListState,
    val offlineRail: LazyListState,
    showScroll: Map<String, Int>,
    briefKey: String?,
    briefStep: DailyBriefingCardState,
    briefExpanded: Boolean,
    mixMenuOpen: Boolean,
    pinMenuShowId: String?,
    heroIndex: Int = 0,
    heroPromoSlot: Int = UnknownPromoSlot,
    heroPromoAtEnd: Boolean = false,
) {
    /** Most recently used last; at most [MaxShowLists] shows, so unsubscribed shows don't pile up. */
    private val showLists = object : LinkedHashMap<String, ScrollState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ScrollState>?) = size > MaxShowLists
    }.apply { showScroll.forEach { (id, offset) -> put(id, ScrollState(offset)) } }

    private var briefFor by mutableStateOf(briefKey)
    private var step by mutableStateOf(briefStep)
    private var expanded by mutableStateOf(briefExpanded)

    /** Whether the Daily/Offline mix menu is open. */
    val mixMenu: MutableState<Boolean> = mutableStateOf(mixMenuOpen)

    /**
     * The hero card the listener is on. Marquee's pager (phones) and the carousel (tablets) are
     * different views of the same items, so both start from it and write back when they settle.
     */
    val heroIndex: MutableIntState = mutableIntStateOf(heroIndex)

    private val promoSlot = mutableIntStateOf(heroPromoSlot)
    private val promoAtEnd = mutableStateOf(heroPromoAtEnd)

    /** The slide's key, and the card a × or rules moved the listener to off it, until the slide next changes. Not saved: Undo is not. */
    private val promoKey = mutableStateOf<String?>(null)
    private val leftSlide = mutableStateOf<Pair<String?, Int>?>(null)

    /** The campaign slide's page when [heroIndex] was last set: [NoPromoSlot] without one, [UnknownPromoSlot] before the hero showed. */
    val heroPromoSlot: Int get() = promoSlot.intValue

    /**
     * Keeps [heroIndex] on the same card when the campaign slide ([key]) appears, moves or goes
     * ([HeroPages.shiftIndex]); a listener on the slide stays on it as the hero's items change round
     * it. When it leaves the listener's screen, sent to the hero's end ([atEnd] turning true) or
     * gone, they see the card after it; if it comes back (Undo) while they are still there, they are
     * back on it. The first hero Home shows takes the slide's slot as it is, so a new Home starts on
     * its first page. Called while the hero composes, before it reads [heroIndex]; all of it is
     * snapshot state, so a discarded composition discards the move too.
     */
    fun syncHeroPromo(promoAt: Int?, atEnd: Boolean = false, key: String? = null) {
        val slot = promoAt ?: NoPromoSlot
        val from = Snapshot.withoutReadObservation { promoSlot.intValue }
        val wasAtEnd = Snapshot.withoutReadObservation { promoAtEnd.value }
        val lastKey = Snapshot.withoutReadObservation { promoKey.value }
        if (key != null) promoKey.value = key
        if (slot == from && atEnd == wasAtEnd) return
        promoSlot.intValue = slot
        promoAtEnd.value = atEnd
        if (from == UnknownPromoSlot) return
        val index = Snapshot.withoutReadObservation { heroIndex.intValue }
        val left = Snapshot.withoutReadObservation { leftSlide.value }
        val move = HeroSlideMove(from.takeIf { it >= 0 }, wasAtEnd, promoAt, atEnd)
        val back = move.to?.takeIf { move.returns && left == (key to index) }
        val next = back ?: move.shift(index)
        leftSlide.value = if (back == null && move.sendsAway(index)) lastKey to next else null
        heroIndex.intValue = next
    }

    /**
     * The page of [pages] that shows [heroIndex]. While the slide's art is still decoding ([pending]) the
     * hero is drawn without it, but [heroIndex] keeps counting it at its page so the listener's place is
     * kept for when it shows: later pages are one back, and a listener on the slide sees the card after it.
     */
    fun heroPage(pages: HeroPages, pending: Boolean): Int {
        val index = Snapshot.withoutReadObservation { heroIndex.intValue }
        val held = heldPromoSlot(pages, pending)
        val page = if (held != null && index > held) index - 1 else index
        return page.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    }

    /**
     * Saves [page] of [pages] as the listener's card once the hero settles on it. While the slide is held
     * ([heroPage]), a page they have not moved from keeps their place as it is, the slide included. A
     * hero that settles on its last page because the listener's page went (the slide at the end hidden)
     * moves Undo's way back with them, so Undo still brings them back to the slide.
     */
    fun settleHeroPage(page: Int, pages: HeroPages, pending: Boolean) {
        val held = heldPromoSlot(pages, pending)
        when {
            held == null -> {
                val index = Snapshot.withoutReadObservation { heroIndex.intValue }
                val left = Snapshot.withoutReadObservation { leftSlide.value }
                val clamped = page != index && page == heroPage(pages, pending)
                if (clamped && left?.second == index) leftSlide.value = left.first to page
                heroIndex.intValue = page
            }
            page != heroPage(pages, pending) -> heroIndex.intValue = if (page >= held) page + 1 else page
        }
    }

    private fun heldPromoSlot(pages: HeroPages, pending: Boolean): Int? =
        Snapshot.withoutReadObservation { promoSlot.intValue }.takeIf { pending && pages.promoAt == null && it >= 0 }

    /** The show whose Pin/Unpin menu is open, or null. */
    val pinMenu: MutableState<String?> = mutableStateOf(pinMenuShowId)

    /** The scroll of [showId]'s episode list in Your shows. */
    fun showListScroll(showId: String): ScrollState = showLists.getOrPut(showId) { ScrollState(0) }

    /** The Brief's step for the edition [key]; a new edition starts on its normal card. */
    fun briefStep(key: String): DailyBriefingCardState = if (key == briefFor) step else DailyBriefingCardState.NORMAL

    fun setBriefStep(key: String, value: DailyBriefingCardState) {
        claimBrief(key)
        step = value
    }

    /** Whether the Brief's full story list is open for the edition [key]. */
    fun briefExpanded(key: String): Boolean = key == briefFor && expanded

    fun setBriefExpanded(key: String, value: Boolean) {
        claimBrief(key)
        expanded = value
    }

    private fun claimBrief(key: String) {
        if (key == briefFor) return
        briefFor = key
        step = DailyBriefingCardState.NORMAL
        expanded = false
    }

    companion object {
        private const val MaxShowLists = 20
        const val NoPromoSlot = -1
        const val UnknownPromoSlot = -2

        fun initial() = HomeSectionsUiState(LazyListState(), LazyListState(), emptyMap(), null, DailyBriefingCardState.NORMAL, false, false, null)

        /** The Brief's edition key: its region and date. */
        fun briefKey(region: String, date: String) = "$region|$date"

        val Saver: Saver<HomeSectionsUiState, Any> = Saver(
            save = { state ->
                arrayListOf<Any?>(
                    state.dailyRail.firstVisibleItemIndex, state.dailyRail.firstVisibleItemScrollOffset,
                    state.offlineRail.firstVisibleItemIndex, state.offlineRail.firstVisibleItemScrollOffset,
                    ArrayList(state.showLists.keys), ArrayList(state.showLists.values.map { it.value }),
                    state.briefFor, state.step.name, state.expanded, state.mixMenu.value, state.pinMenu.value, state.heroIndex.intValue, state.heroPromoSlot,
                    state.promoAtEnd.value,
                )
            },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val list = saved as List<Any?>
                val ids = (list[4] as List<*>).filterIsInstance<String>()
                val offsets = (list[5] as List<*>).filterIsInstance<Int>()
                HomeSectionsUiState(
                    dailyRail = LazyListState(list[0] as Int, list[1] as Int),
                    offlineRail = LazyListState(list[2] as Int, list[3] as Int),
                    showScroll = ids.zip(offsets).toMap(),
                    briefKey = list[6] as String?,
                    briefStep = DailyBriefingCardState.valueOf(list[7] as String),
                    briefExpanded = list[8] as Boolean,
                    mixMenuOpen = list[9] as Boolean,
                    pinMenuShowId = list[10] as String?,
                    heroIndex = list[11] as Int,
                    heroPromoSlot = list.getOrNull(12) as? Int ?: UnknownPromoSlot,
                    heroPromoAtEnd = list.getOrNull(13) as? Boolean ?: false,
                )
            },
        )
    }
}

/** Home's sections state, saved across recreation. */
@Composable
internal fun rememberHomeSectionsUiState(): HomeSectionsUiState = rememberSaveable(saver = HomeSectionsUiState.Saver) { HomeSectionsUiState.initial() }

/**
 * The sections state Home provides to Your shows and the Brief. Null outside Home (previews, tests of
 * a single section): each section then keeps its own state.
 */
internal val LocalHomeSectionsUiState = staticCompositionLocalOf<HomeSectionsUiState?> { null }
