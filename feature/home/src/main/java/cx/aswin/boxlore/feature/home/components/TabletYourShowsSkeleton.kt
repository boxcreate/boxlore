package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.boxloreContentWidthDp
import cx.aswin.boxlore.core.designsystem.theme.m3Shimmer

@Composable
internal fun TabletYourShowsSkeleton(subscribedCount: Int, modifier: Modifier) {
    val count = if (subscribedCount == 0) 10 else subscribedCount + if (subscribedCount > 1) 1 else 0
    val background = Modifier.clip(RoundedCornerShape(30.dp)).background(homeMixModuleColor())
    Column(modifier.widthIn(max = 1200.dp).fillMaxWidth().padding(bottom = 16.dp)) {
        YourShowsHeaderSkeleton(tabletPlaceholderBase(), tabletPlaceholderHighlight())
        YourShowsModuleFrame(
            sidebar = boxloreContentWidthDp() >= 672f,
            selectorCount = count,
            background = background,
            selectors = { TabletSelectorSkeletons(subscribedCount, count) },
            content = { HomeMixSkeleton { placeholder, shape -> TabletShowPlaceholder(placeholder, shape) } },
        )
    }
}

@Composable
private fun TabletSelectorSkeletons(subscribedCount: Int, count: Int) {
    // Above the episodes (no sidebar) the loaded picker lays out its covers as on phones.
    if (LocalYourShowsPickerColumns.current == 0) {
        YourShowsSelectorSkeletons(subscribedCount, tabletPlaceholderBase(), tabletPlaceholderHighlight())
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(YourShowsLayout.Padding)) {
        val columns = LocalYourShowsPickerColumns.current.takeIf { it > 0 } ?: ((maxWidth + 8.dp) / (YourShowsLayout.TileWidth + 8.dp)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (0 until count).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { index ->
                        Box(Modifier.size(YourShowsLayout.TileWidth).testTag("home_show_skeleton_$index").padding(YourShowsLayout.TilePadding)) {
                            TabletShowPlaceholder(Modifier.size(YourShowsLayout.CoverSize))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletShowPlaceholder(modifier: Modifier, shape: Shape = RoundedCornerShape(20.dp)) {
    Box(modifier.m3Shimmer(tabletPlaceholderBase(), tabletPlaceholderHighlight(), shape))
}

@Composable
private fun tabletPlaceholderBase() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

@Composable
private fun tabletPlaceholderHighlight() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
