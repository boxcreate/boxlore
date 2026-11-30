package cx.aswin.boxlore.feature.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The tidy-up's two buttons: side by side while both labels fit on one line in the row (each as wide
 * as its label, the spare width shared evenly), otherwise stacked at full width with [primary] on top,
 * so a small phone, large text or a long translation never cuts a label. [secondary] sits at the start
 * when they are side by side.
 */
@Composable
internal fun TidyUpButtonPair(
    secondary: @Composable () -> Unit,
    primary: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
) {
    Layout(contents = listOf(secondary, primary), modifier = modifier) { (secondaryParts, primaryParts), constraints ->
        val start = secondaryParts.single()
        val end = primaryParts.single()
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val startWidth = start.maxIntrinsicWidth(constraints.maxHeight)
        val endWidth = end.maxIntrinsicWidth(constraints.maxHeight)
        if (TidyUpButtonLayout.fitsSideBySide(startWidth, endWidth, width, gapPx)) {
            val startShare = TidyUpButtonLayout.secondaryShare(startWidth, endWidth, width, gapPx)
            val startPlaced = start.measure(Constraints.fixedWidth(startShare))
            val endPlaced = end.measure(Constraints.fixedWidth(width - gapPx - startShare))
            val height = maxOf(startPlaced.height, endPlaced.height)
            layout(width, height) {
                startPlaced.placeRelative(0, (height - startPlaced.height) / 2)
                endPlaced.placeRelative(startShare + gapPx, (height - endPlaced.height) / 2)
            }
        } else {
            val top = end.measure(Constraints.fixedWidth(width))
            val bottom = start.measure(Constraints.fixedWidth(width))
            layout(width, top.height + gapPx + bottom.height) {
                top.placeRelative(0, 0)
                bottom.placeRelative(0, top.height + gapPx)
            }
        }
    }
}

/** How [TidyUpButtonPair] shares its row. */
internal object TidyUpButtonLayout {
    /** Both buttons fit in [width], with the [gap] between them, at their natural one-line widths. */
    fun fitsSideBySide(secondaryWidth: Int, primaryWidth: Int, width: Int, gap: Int): Boolean = secondaryWidth + gap + primaryWidth <= width

    /** The secondary button's width side by side: its own width plus half of what's left over. */
    fun secondaryShare(secondaryWidth: Int, primaryWidth: Int, width: Int, gap: Int): Int = secondaryWidth + (width - gap - secondaryWidth - primaryWidth) / 2
}
