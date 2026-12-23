package cx.aswin.boxlore.feature.player.v2

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.feature.player.v2.logic.TabletPlayerRegions
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun TabletPlayerRegionLayout(
    regions: TabletPlayerRegions,
    origin: BoxloreLayoutBounds,
    scrollStack: Boolean,
    header: @Composable () -> Unit,
    artwork: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    support: @Composable () -> Unit,
) {
    val empty = BoxloreLayoutBounds(origin.left, origin.top, origin.left, origin.top)
    val body = regions.stack
    // Held above the arrangement switch, so the stack's place survives a stretch in two columns.
    val stackScroll = rememberScrollState()
    val bounds = if (scrollStack) listOf(regions.header, regions.artwork ?: empty, body) else listOf(regions.header, regions.artwork ?: empty, regions.controls, regions.support)
    Layout(content = {
        Box(Modifier.clipToBounds()) { header() }
        Box(Modifier.clipToBounds().testTag("tablet_player_artwork_region"), contentAlignment = Alignment.Center) {
            if (regions.artwork != null) artwork()
        }
        if (scrollStack) {
            TabletPlayerScrollStack(body.height, stackScroll, controls, support)
        } else {
            Box(Modifier.clipToBounds().testTag("tablet_player_controls_region")) { controls() }
            Box(Modifier.clipToBounds().testTag("tablet_player_support_region")) { support() }
        }
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val children = measurables.mapIndexed { index, measurable ->
            val area = bounds[index]
            measurable.measure(Constraints.fixed((area.width * density).roundToInt(), (area.height * density).roundToInt()))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            children.forEachIndexed { index, child ->
                val area = bounds[index]
                child.place(((area.left - origin.left) * density).roundToInt(), ((area.top - origin.top) * density).roundToInt())
            }
        }
    }
}

/**
 * Controls first, then the supporting panel in exactly the height left under them (at least
 * [SUPPORT_MIN_HEIGHT]), so the page scrolls only when even that does not fit.
 */
@Composable
private fun TabletPlayerScrollStack(viewportHeightDp: Float, scroll: ScrollState, controls: @Composable () -> Unit, support: @Composable () -> Unit) {
    Layout(
        content = {
            Box(Modifier.fillMaxWidth().testTag("tablet_player_controls_region")) { controls() }
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("tablet_player_support_region")) { support() }
        },
        modifier = Modifier.fillMaxSize().clipToBounds().verticalScroll(scroll).testTag("tablet_player_scroll"),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val top = measurables[0].measure(Constraints(minWidth = width, maxWidth = width))
        val gap = SUPPORT_GAP.roundToPx()
        val supportHeight = max(SUPPORT_MIN_HEIGHT.roundToPx(), (viewportHeightDp * density).roundToInt() - top.height - gap - SUPPORT_BOTTOM_MARGIN.roundToPx())
        val panel = measurables[1].measure(Constraints.fixed(width, supportHeight))
        layout(width, top.height + gap + supportHeight + SUPPORT_BOTTOM_MARGIN.roundToPx()) {
            top.place(0, 0)
            panel.place(0, top.height + gap)
        }
    }
}

internal val SUPPORT_GAP = 12.dp
internal val SUPPORT_BOTTOM_MARGIN = 16.dp
internal val SUPPORT_MIN_HEIGHT = 200.dp
