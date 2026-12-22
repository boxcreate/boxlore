package cx.aswin.boxlore.feature.history.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.feature.history.story.StoryNames
import cx.aswin.boxlore.feature.history.story.StoryType
import cx.aswin.boxlore.feature.history.story.sized

/** The Insights cards' big corners, and the small ones where two cards touch. */
internal val CardCorner = 44.dp
internal val JoinCorner = 14.dp

/** The space between two cards that belong together. */
internal val JoinGap = 4.dp

/** A block of colour with the page's big corners. */
@Composable
internal fun ColorCard(
    color: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(CardCorner),
    padding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 26.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().clip(shape).background(color).padding(padding), content = content)
}

/** A card's headline, its marked words in [names]. */
@Composable
internal fun CardHeadline(text: AnnotatedString, color: Color, names: Color, modifier: Modifier = Modifier, size: Float = 36f) {
    Text(StoryNames.colored(text, names), style = StoryType.headline().sized(size), color = color, modifier = modifier.semantics { heading() })
}

/** A large number on one line: it shrinks before it is cut. */
@Composable
internal fun BigNumber(text: String, size: Float, min: Float, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = StoryType.headline().sized(size),
        color = color,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = min.sp, maxFontSize = size.sp),
        modifier = modifier,
    )
}

/** How wide [text] is as a [BigNumber] of [size]. */
@Composable
internal fun numberWidth(text: String, size: Float): Dp {
    val measurer = rememberTextMeasurer()
    val style = StoryType.headline().sized(size)
    val density = LocalDensity.current
    return remember(text, style, density) { with(density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp() } }
}

/** Material's scalloped shapes: a soft one for large blocks and a rounder one for small ones. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object Scallops {
    val large: Shape @Composable get() = MaterialShapes.Cookie12Sided.toShape()
    val small: Shape @Composable get() = MaterialShapes.Cookie9Sided.toShape()
}

/** A shape of colour with [content] in its middle. */
@Composable
internal fun ColorShape(color: Color, shape: Shape, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.background(color, shape), contentAlignment = androidx.compose.ui.Alignment.Center, content = content)
}

/** How far into an episode the listener got: the played part in waves, the rest a straight line. */
@Composable
internal fun WavyProgress(progress: Float, color: Color, track: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val line = 4.dp.toPx()
        val half = 7.dp.toPx()
        val middle = size.height / 2
        val inset = line / 2
        val end = (size.width * progress.coerceIn(0f, 1f)).coerceAtLeast(16.dp.toPx())
        val wave = Path().apply {
            moveTo(inset, middle)
            var x = inset
            var up = true
            while (x + half <= end && x + half <= size.width - inset) {
                relativeQuadraticTo(half / 2, if (up) -half else half, half, 0f)
                x += half
                up = !up
            }
        }
        val waved = wave.getBounds().right
        drawPath(wave, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (waved + half < size.width - inset) drawLine(track, Offset(waved + half, middle), Offset(size.width - inset, middle), line, StrokeCap.Round)
    }
}
