package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val ListOuterCorner = 20.dp
private val ListInnerCorner = 6.dp

/** Connected list segments: round outer corners on the first and last rows, tight joins between. */
internal fun yourShowsListShape(index: Int, count: Int): Shape {
    val top = if (index == 0) ListOuterCorner else ListInnerCorner
    val bottom = if (index == count - 1) ListOuterCorner else ListInnerCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
