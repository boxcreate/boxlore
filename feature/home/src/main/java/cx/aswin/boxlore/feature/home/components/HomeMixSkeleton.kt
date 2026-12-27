package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Daily Mix's joined blocks while Home loads, in the loaded blocks' places; [placeholder] draws one block. */
@Composable
internal fun HomeMixSkeleton(placeholder: @Composable (Modifier, Shape) -> Unit) {
    val layout = LocalYourShowsRailLayout.current
    Column(
        Modifier.padding(top = layout.topPadding, bottom = HomeMixLayout.BottomPadding),
        verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = HomeMixLayout.ContentInset).height(homeMixHeaderHeight()),
            horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
        ) {
            placeholder(Modifier.weight(1f).fillMaxHeight().testTag("home_mix_skeleton_header"), joinedShape(topStart = true))
            placeholder(Modifier.width(PlayPlaceholderWidth).fillMaxHeight(), joinedShape(topEnd = true))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (layout.stacked) {
                Column(
                    Modifier.fillMaxWidth().height(layout.height).padding(horizontal = HomeMixLayout.ContentInset).clip(joinedShape(bottomStart = true, bottomEnd = true)),
                    verticalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
                ) { repeat(SkeletonCards) { placeholder(Modifier.fillMaxWidth().height(homeMixCardHeight()).testTag("home_mix_skeleton_$it"), joinedShape()) } }
            } else {
                val cardWidth = HomeMixLayout.railCardWidth(maxWidth, SkeletonCards)
                // A plain row, clipped at the edge like the real rail, avoids a lazy layout on cold start.
                Row(
                    Modifier.fillMaxWidth().clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true).padding(horizontal = HomeMixLayout.ContentInset),
                    horizontalArrangement = Arrangement.spacedBy(HomeMixLayout.BlockGap),
                ) {
                    repeat(SkeletonCards) {
                        placeholder(
                            Modifier.width(cardWidth).height(homeMixCardHeight()).testTag("home_mix_skeleton_$it"),
                            joinedShape(bottomStart = it == 0, bottomEnd = it == SkeletonCards - 1),
                        )
                    }
                }
            }
        }
    }
}

private const val SkeletonCards = 3
private val PlayPlaceholderWidth = 100.dp
