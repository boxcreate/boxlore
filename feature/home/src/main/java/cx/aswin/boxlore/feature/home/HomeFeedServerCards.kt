package cx.aswin.boxlore.feature.home

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.servercards.KeepTopCardsInView
import cx.aswin.boxlore.core.designsystem.servercards.ServerCardSlot
import cx.aswin.boxlore.core.model.ServerCardPlace

/**
 * Home's server cards at [place], as their own full-width item keyed by the place, so the grid keeps
 * its place when they come and go and across the tablet size. Added only while [shown] (the place
 * has cards and its part of Home has revealed), so an empty place takes no room and no grid gap.
 */
internal fun LazyStaggeredGridScope.serverCardsItem(place: ServerCardPlace, shown: Boolean) {
    if (!shown) return
    item(span = StaggeredGridItemSpan.FullLine, key = serverCardsKey(place), contentType = "server_cards") {
        val phone = !LocalBoxloreWindowLayout.current.usesTabletLayout
        // On phones, a little room under the top bar above the hero, and Your shows' own gap below it after the shows.
        val spacing = when {
            !phone -> Modifier
            place == ServerCardPlace.HOME_TOP -> Modifier.padding(top = 8.dp)
            else -> Modifier.padding(bottom = 12.dp)
        }
        ServerCardSlot(place, spacing)
    }
}

/** Above the hero (every style but [marquee]'s), cards that arrive would otherwise open Home below them. */
@Composable
internal fun KeepHomeTopCardsInView(shown: Boolean, marquee: Boolean, state: LazyStaggeredGridState) =
    KeepTopCardsInView(added = shown && !marquee, state = state)

/** The grid key of [place]'s cards. */
internal fun serverCardsKey(place: ServerCardPlace): String = "server_cards_${place.wire}"
