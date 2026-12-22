package cx.aswin.boxlore.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.R as DesignR
import cx.aswin.boxlore.core.designsystem.theme.ShimmerScope
import cx.aswin.boxlore.core.designsystem.theme.SkeletonBlock
import cx.aswin.boxlore.core.designsystem.theme.SkeletonTextLines
import cx.aswin.boxlore.feature.history.insights.CardCorner
import cx.aswin.boxlore.feature.history.insights.HeaderBlock
import cx.aswin.boxlore.feature.history.insights.HeaderTitle
import cx.aswin.boxlore.feature.history.insights.HistoryHeader
import cx.aswin.boxlore.feature.history.story.rememberStoryPalette
import cx.aswin.boxlore.feature.history.timeline.TimelineType

/** Test tags of the two tabs' loading placeholders. */
const val HISTORY_INSIGHTS_LOADING_TAG = "history_insights_loading"
const val HISTORY_TIMELINE_LOADING_TAG = "history_timeline_loading"

/** Insights while it loads: its header in place, and the cards under it as soft placeholders. */
@Composable
internal fun HistoryInsightsLoading(header: HistoryHeader, bottomPadding: Dp) {
    val palette = rememberStoryPalette()
    HistoryLoadingColumn(HISTORY_INSIGHTS_LOADING_TAG, header, bottomPadding) {
        HeaderBlock(header, palette.dusk) {
            if (header.immersive) HeaderTitle(palette.onContainer)
            // As tall as the headline and the wave under it.
            Spacer(Modifier.height(480.dp))
        }
        repeat(2) { SkeletonBlock(Modifier.padding(horizontal = if (header.immersive) 12.dp else 0.dp).fillMaxWidth().height(200.dp), RoundedCornerShape(CardCorner)) }
    }
}

/** The Timeline while it loads: its header with the search box, the filter chips and four rows of cover and two lines. */
@Composable
internal fun HistoryTimelineLoading(header: HistoryHeader, bottomPadding: Dp) {
    val colors = MaterialTheme.colorScheme
    HistoryLoadingColumn(HISTORY_TIMELINE_LOADING_TAG, header, bottomPadding) {
        if (header.immersive) {
            HeaderBlock(header, colors.primaryContainer) {
                HeaderTitle(colors.onPrimaryContainer)
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp).fillMaxWidth().height(56.dp).background(colors.surfaceContainerHigh, CircleShape))
            }
        } else {
            SkeletonBlock(Modifier.fillMaxWidth().height(56.dp), CircleShape)
        }
        Column(Modifier.padding(horizontal = if (header.immersive) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SkeletonBlock(Modifier.padding(vertical = 16.dp).fillMaxWidth().height(48.dp), RoundedCornerShape(14.dp))
            repeat(4) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBlock(Modifier.size(64.dp), RoundedCornerShape(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SkeletonTextLines(TimelineType.title, lines = 1, widths = listOf(0.85f))
                        SkeletonTextLines(TimelineType.meta, lines = 1, widths = listOf(0.5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryLoadingColumn(tag: String, header: HistoryHeader, bottomPadding: Dp, content: @Composable () -> Unit) {
    val loading = stringResource(DesignR.string.play_button_loading)
    ShimmerScope(active = true) {
        Column(
            Modifier
                .fillMaxSize()
                .testTag(tag)
                .clearAndSetSemantics {
                    contentDescription = loading
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(if (header.immersive) PaddingValues(bottom = bottomPadding) else PaddingValues(start = 16.dp, end = 16.dp, top = header.barHeight + 8.dp, bottom = bottomPadding)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}
