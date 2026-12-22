package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.feature.home.components.HomeFeedSpacing
import cx.aswin.boxlore.feature.home.components.bleed

/**
 * The [pills] Home shows together, so that several never make a phone's Home longer: they share one row
 * that swipes sideways, the next one peeking in from the screen's edge. A tablet or unfolded phone puts
 * them side by side where they fit, and stacks them in a narrower column ([CampaignPillFit.row]). One
 * pill fills the slot, and one this window has no look for is left out. In the swiping row, whose page
 * count goes to [onPages], only the pill the row rests on ([state]) plays and counts as shown.
 */
@Composable
internal fun HomePillRow(pills: List<HomePill>, state: PagerState, onPages: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val slot = maxWidth.value
        val fitting = remember(pills, slot) { pills.filter { CampaignPillFit.fits(slot, it.content()) } }
        if (fitting.size <= 1) {
            fitting.forEach { CampaignPill(it) }
            return@BoxWithConstraints
        }
        SideEffect { onPages(fitting.size) }
        val tablet = LocalBoxloreWindowLayout.current.usesTabletLayout
        val row = remember(fitting, slot, tablet) { CampaignPillFit.row(slot, fitting.map { it.content() }, tablet) }
        val spacing = Arrangement.spacedBy(CampaignPillFit.ROW_SPACING.dp)
        when (row.look) {
            PillRowLook.SIDE_BY_SIDE -> Row(horizontalArrangement = spacing) {
                fitting.forEach { pill -> key(pill.key) { CampaignPill(pill, Modifier.weight(1f)) } }
            }
            PillRowLook.STACKED -> Column(verticalArrangement = spacing) {
                fitting.forEach { pill -> key(pill.key) { CampaignPill(pill) } }
            }
            PillRowLook.SWIPED -> HorizontalPager(
                state = state,
                modifier = Modifier.fillMaxWidth().bleed(HomeFeedSpacing.GridSide).testTag(PillTags.ROW),
                contentPadding = PaddingValues(horizontal = HomeFeedSpacing.GridSide),
                pageSize = PageSize.Fixed(row.width.dp),
                pageSpacing = CampaignPillFit.ROW_SPACING.dp,
                key = { page -> fitting.getOrNull(page)?.key ?: page },
            ) { page ->
                // A × can take a pill away a frame before the row counts its pages again.
                fitting.getOrNull(page)?.let { pill -> CampaignPill(pill, inFront = { state.settledPage == page }) }
            }
        }
    }
}
