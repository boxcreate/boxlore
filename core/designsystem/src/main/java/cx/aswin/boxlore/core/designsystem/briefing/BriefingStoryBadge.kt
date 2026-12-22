package cx.aswin.boxlore.core.designsystem.briefing

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion

/** Where a story stands: not reached yet, the one the listener is on, or heard. */
enum class BriefingStoryStatus { Waiting, Current, Heard }

/**
 * A story's number in its own shape. The current story grows in the accent, a heard one shows a tick.
 * Decorative: the row it stands on says the story and its state.
 */
@Composable
fun BriefingStoryBadge(story: Int, status: BriefingStoryStatus, modifier: Modifier = Modifier, size: Dp = BriefingStoryBadgeSize) {
    val scheme = MaterialTheme.colorScheme
    val waiting = status == BriefingStoryStatus.Waiting
    val fill = animateColorAsState(if (waiting) scheme.primary else scheme.tertiary, tween(COLOR_MS), label = "briefBadgeFill")
    val ink by animateColorAsState(if (waiting) scheme.onPrimary else scheme.onTertiary, tween(COLOR_MS), label = "briefBadgeInk")
    val scale = animateFloatAsState(if (status == BriefingStoryStatus.Current) 1.25f else 1f, ExpressiveMotion.FormalSpring, label = "briefBadgeScale")
    val tick = animateFloatAsState(if (status == BriefingStoryStatus.Heard) 1f else 0f, tween(COLOR_MS), label = "briefBadgeTick")
    val outline = briefingStoryShape(story)
    Box(
        modifier
            .clearAndSetSemantics {}
            .size(size)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shape = outline
                clip = true
            }
            .drawBehind { drawRect(fill.value) },
        contentAlignment = Alignment.Center,
    ) {
        // The number belongs to its shape, so it keeps the shape's size instead of the text size.
        val number = with(LocalDensity.current) { 14.dp.toSp() }
        Text((story + 1).toString(), Modifier.graphicsLayer { alpha = 1f - tick.value }, color = ink, style = briefingTextStyle(14, 16).copy(fontSize = number, lineHeight = number))
        Icon(Icons.Rounded.Check, null, Modifier.size(19.dp).graphicsLayer { alpha = tick.value }, tint = ink)
    }
}

val BriefingStoryBadgeSize = 32.dp

/** Six shapes in turn, so neighbouring stories never share one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun briefingStoryShape(story: Int): Shape = when (story % 6) {
    0 -> MaterialShapes.Cookie9Sided
    1 -> MaterialShapes.Clover4Leaf
    2 -> MaterialShapes.Sunny
    3 -> MaterialShapes.Cookie4Sided
    4 -> MaterialShapes.Flower
    else -> MaterialShapes.Cookie6Sided
}.toShape()

private const val COLOR_MS = 200
