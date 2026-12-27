package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * One spacing grid for the joined blocks under the show covers: Daily Mix or a picked show on top, its
 * episodes locked on underneath. Loaded content and its skeleton share it. Every block lines up with
 * [ContentInset], the same inset as the covers' edges above.
 */
internal object HomeMixLayout {
    val ContentInset = 16.dp
    val BottomPadding = 16.dp

    /** Between two joined blocks. */
    val BlockGap = 3.dp

    /** Between the joined blocks and a card of its own under them. */
    val CardGap = 12.dp
    val OuterCorner = 24.dp
    val InnerCorner = 8.dp
    val HeaderHeight = 60.dp

    /** The mix that isn't open, as a small block beside the open one. */
    val OtherMixWidth = 62.dp
    val ClearWidth = 60.dp
    val SeeAllHeight = 52.dp

    /** The next card shows at least this much past the first one. */
    val MinPeek = 17.dp
    val CardWidth = 310.dp

    /** How far the cards narrow to let another one peek where it would sit exactly at the edge. */
    private val TightCardWidth = 280.dp
    val CardHeight = 138.dp
    val DownloadsCardWidth = 148.dp

    /**
     * A rail card's width: the next card peeks past the edge, and when all [count] cards (and
     * [trailing], what follows them) fit the row, they share it, so the blocks end where the header does.
     */
    fun railCardWidth(maxWidth: Dp, count: Int, trailing: Dp = 0.dp): Dp {
        val room = maxWidth - ContentInset * 2 - if (trailing > 0.dp) trailing + BlockGap else 0.dp
        val even = (room - BlockGap * (count - 1)) / count.coerceAtLeast(1)
        val beforePeek = maxWidth - ContentInset - MinPeek
        val tight = beforePeek / ceil(beforePeek / (CardWidth + BlockGap)).coerceAtLeast(1f) - BlockGap
        val peeking = if (tight >= TightCardWidth) tight else (beforePeek - BlockGap).coerceAtMost(CardWidth)
        return maxOf(even, peeking)
    }
}

/** Large text grows the blocks; small text never shrinks them. */
@Composable
internal fun homeMixTextScale(): Float = LocalDensity.current.fontScale.coerceAtLeast(1f)

@Composable
internal fun homeMixHeaderHeight(): Dp = HomeMixLayout.HeaderHeight * homeMixTextScale()

/** The card's padding stays; the words beside the cover are what large text grows. */
@Composable
internal fun homeMixCardHeight(): Dp = 32.dp + (HomeMixLayout.CardHeight - 32.dp) * homeMixTextScale()

/** The joined blocks' corners: large on the outside of the group, small where two blocks meet. */
internal fun joinedShape(topStart: Boolean = false, topEnd: Boolean = false, bottomStart: Boolean = false, bottomEnd: Boolean = false): Shape {
    fun corner(outer: Boolean) = if (outer) HomeMixLayout.OuterCorner else HomeMixLayout.InnerCorner
    return RoundedCornerShape(topStart = corner(topStart), topEnd = corner(topEnd), bottomEnd = corner(bottomEnd), bottomStart = corner(bottomStart))
}
