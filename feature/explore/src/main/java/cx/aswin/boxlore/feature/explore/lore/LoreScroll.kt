package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/** How far one question's text is scrolled, kept through window changes that don't need it to scroll. */
@Composable
internal fun rememberLoreScroll(key: String): ScrollState = rememberSaveable(key, saver = ScrollState.Saver) { ScrollState(0) }

/** One question's scroll position, and what keeps its scrolling apart from turning the page. */
@Immutable
internal class LoreScrolling(val state: ScrollState, val guard: NestedScrollConnection)

/** The [question]'s scrolling when it is set on the page, and that of the column [beside] its shape in wide windows. */
@Immutable
internal class LoreCardScrolling(val question: LoreScrolling, val beside: ScrollState)

/**
 * Keeps reading and turning apart where a question scrolls: a drag that scrolls the text stops at
 * its end, and only a new drag that starts there turns the page. Once the page is turning, the
 * whole drag belongs to it.
 */
internal class LoreScrollGuard(private val turning: () -> Boolean, private val turnBy: (Float) -> Float) : NestedScrollConnection {
    private var scrolled = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && !scrolled && turning()) Offset(0f, turnBy(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return available
        if (consumed.y != 0f) scrolled = true
        return if (scrolled) available else Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val stops = scrolled
        scrolled = false
        return if (stops) available else Velocity.Zero
    }
}

/** Fades scrolling text out at the ends that have more, so a line is never cut through the middle. */
internal fun Modifier.softEnds(scroll: ScrollState, ground: () -> Color): Modifier = drawWithContent {
    drawContent()
    val solid = ground()
    val clear = solid.copy(alpha = 0f)
    val soft = SOFT_END.dp.toPx()
    if (scroll.canScrollBackward) {
        drawRect(Brush.verticalGradient(listOf(solid, clear), startY = 0f, endY = soft), size = Size(size.width, soft))
    }
    if (scroll.canScrollForward) {
        drawRect(Brush.verticalGradient(listOf(clear, solid), startY = size.height - soft, endY = size.height), topLeft = Offset(0f, size.height - soft), size = Size(size.width, soft))
    }
}

private const val SOFT_END = 28
