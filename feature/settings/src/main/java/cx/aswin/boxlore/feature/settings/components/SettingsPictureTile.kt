package cx.aswin.boxlore.feature.settings.components

import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.snapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt

private val TileShape = RoundedCornerShape(20.dp)
private val PictureShape = RoundedCornerShape(14.dp)

/**
 * One visual choice: a picture of the option, its name, and a check when it is picked. Every
 * visual Appearance choice (hero cards, colors, navigation bar, player, letters) uses this tile, so
 * they all read and select the same way. Picked tiles sit on the primary container with a primary
 * outline; the whole tile is one radio button.
 */
@Composable
internal fun SettingsPictureTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    picture: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.clip(TileShape).tapWhileSettling(onClick).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = TileShape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth().clip(PictureShape), contentAlignment = Alignment.Center, content = picture)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selected) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                // Narrow tiles keep the whole name: two lines, stepping down in size before it would cut.
                val labelStyle = MaterialTheme.typography.titleSmall
                Text(
                    label,
                    style = labelStyle,
                    fontWeight = GoogleSansWeight.bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = TileLabelMinSize, maxFontSize = labelStyle.fontSize),
                )
            }
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A titled block of picture tiles, styled like [SettingsGroup]'s title and footer but without its
 * card: the tiles are solid surfaces themselves.
 */
@Composable
internal fun SettingsTileSection(
    title: String,
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            modifier = Modifier.padding(start = 16.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = GoogleSansWeight.bold,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
        if (footer != null) {
            Text(
                text = footer,
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Shows [content] as a picture: an overlay listens to touches without consuming them, so controls
 * drawn inside (a preview's buttons) never react, while the surrounding tile still receives the tap.
 * The content is hidden from accessibility services; the tile or stage describes it instead.
 */
@Composable
internal fun SettingsPicture(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clearAndSetSemantics {}) {
        content()
        Box(
            Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            },
        )
    }
}

/**
 * [items] as one horizontally scrolling row of wide tiles that share the tallest one's height,
 * opening scrolled to [selectedIndex] so the current choice is in view. Tiles are sized to the row
 * ([settingsPictureRowTileWidth]): one whole tile and a clear part of the next on phones, more on
 * wide windows, but never a whole number of tiles, so the cut-off tile always says the row scrolls.
 * A fling settles on a tile's start edge. [tile] gets the width so a picture can keep its shape.
 */
@Composable
internal fun <T> SettingsPictureRow(
    items: List<T>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    tile: @Composable (item: T, modifier: Modifier, width: Dp) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = settingsPictureRowTileWidth(maxWidth)
        val scroll = rememberScrollState()
        val step = with(LocalDensity.current) { (width + TileGap).toPx() }
        // The step the row was last laid out with, so a resize keeps the same tile at the row's start.
        val laidOutStep = remember { floatArrayOf(0f) }
        LaunchedEffect(step) {
            val previous = laidOutStep[0]
            laidOutStep[0] = step
            val target = if (previous > 0f) {
                settingsPictureRowRescroll(scroll.value.toFloat(), previous, step)
            } else if (selectedIndex > 0) {
                (selectedIndex * step).roundToInt()
            } else {
                // The first tile is picked: stay where the row is (a restored scroll after recreation).
                scroll.value
            }
            if (target != scroll.value) scroll.scrollTo(target)
        }
        val decay = rememberSplineBasedDecay<Float>()
        val snap = remember(scroll, step, decay) { TileSnap(scroll, step, decay) }
        val fling = remember(snap, decay) { RowFling(snapFlingBehavior(snap, decay, TileSettle)) }
        val nearRest = with(LocalDensity.current) { NearRest.toPx() }
        val settling = remember(snap, fling, nearRest) { { abs(fling.left) <= nearRest && abs(snap.calculateSnapOffset(0f)) <= nearRest } }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll, flingBehavior = fling)
                .height(IntrinsicSize.Min)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            CompositionLocalProvider(LocalRowSettling provides settling) {
                items.forEach { item -> tile(item, Modifier.width(width).fillMaxHeight(), width) }
            }
        }
    }
}

/**
 * Settles a fling on the tile it was heading for (the row's end stays reachable). It goes straight
 * there: coasting first would creep along for most of a second, looking still but taking no taps.
 */
private class TileSnap(private val scroll: ScrollState, private val step: Float, private val decay: DecayAnimationSpec<Float>) : SnapLayoutInfoProvider {
    override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float = 0f

    override fun calculateSnapOffset(velocity: Float): Float =
        settingsPictureRowSnapOffset(scroll.value.toFloat(), scroll.maxValue.toFloat(), step, velocity, decay.calculateTargetValue(0f, velocity))
}

/** Flings like [snap] and knows how far the row has [left] to go. */
private class RowFling(private val snap: TargetedFlingBehavior) : FlingBehavior {
    var left = 0f
        private set

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
        with(snap) { performFling(initialVelocity) { left = it } }
}

/** Ends once the row is on its place to the pixel, instead of holding on to touches for the last hundredth of one. */
private val TileSettle = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f)

/** With only a fingertip left to glide, each tile is as good as in its place, so a tap is meant for the one under it. */
private val NearRest = 48.dp

/** Whether the row a tile stands in is on the last bit of its way to rest. */
private val LocalRowSettling = staticCompositionLocalOf { { false } }

/** A moving row takes the first touch to stop itself. Once it has nearly arrived, that touch was a tap on the tile. */
@Composable
private fun Modifier.tapWhileSettling(onTap: () -> Unit): Modifier {
    val settling by rememberUpdatedState(LocalRowSettling.current)
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) {
        awaitEachGesture {
            // The row takes a touch before its tiles see it; later the tile's own tap has taken it too.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!down.isConsumed || !settling()) return@awaitEachGesture
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                // Added up, since a tile that goes along with the finger stays under the same spot of it.
                var moved = Offset.Zero
                do {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull
                    moved += change.positionChangeIgnoreConsumed()
                    if (moved.getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull
                } while (change.pressed)
                tap()
            }
        }
    }
}

/** Where a row scrolled to [position] with tiles [oldStep] apart sits once they are [newStep] apart: the same tile first. */
internal fun settingsPictureRowRescroll(position: Float, oldStep: Float, newStep: Float): Int =
    if (oldStep <= 0f) 0 else (round(position / oldStep) * newStep).roundToInt()

/** How far a row at [position] should move to settle on a tile start, given the fling [velocity] and how far that would [coast]. */
internal fun settingsPictureRowSnapOffset(position: Float, max: Float, step: Float, velocity: Float, coast: Float = 0f): Float {
    if (step <= 0f) return 0f
    val tiles = position / step
    val landing = round((position + coast) / step)
    val target = when {
        velocity > 0f -> maxOf(ceil(tiles), landing)
        velocity < 0f -> minOf(floor(tiles), landing)
        else -> round(tiles)
    } * step
    // Past the last whole tile start the row simply ends; do not pull it back from its end.
    return target.coerceAtMost(max).coerceAtLeast(0f) - position
}

/**
 * A tile width for a [rowWidth] row: the fewest whole tiles (at least one) that keep each tile
 * within [RowTileMax], plus a clear share of the next ([RowPeek]), so a whole number never fits exactly and the cut-off
 * tile reads as more to scroll. Phones show one wide tile and about half the next.
 */
internal fun settingsPictureRowTileWidth(rowWidth: Dp): Dp {
    var whole = 1
    while ((rowWidth - TileGap * whole) / (whole + RowPeek) > RowTileMax) whole++
    return ((rowWidth - TileGap * whole) / (whole + RowPeek)).coerceAtLeast(RowTileMin)
}

private val TileGap = 8.dp
private val TileLabelMinSize = 12.sp
private const val RowPeek = 0.45f
private val RowTileMin = 160.dp
private val RowTileMax = 320.dp

/** [items] as equal-width tiles in rows of [columns]; tiles in a row share the tallest one's height. */
@Composable
internal fun <T> SettingsPictureGrid(
    items: List<T>,
    columns: Int,
    modifier: Modifier = Modifier,
    tile: @Composable (item: T, modifier: Modifier) -> Unit,
) {
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item -> tile(item, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
