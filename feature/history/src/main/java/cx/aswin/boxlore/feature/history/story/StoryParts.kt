package cx.aswin.boxlore.feature.history.story

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.rememberGoogleSansFamily
import cx.aswin.boxlore.feature.history.historyTextStyle

/** The story boards' type: sizes in frame units (the frame scales as a whole, so text never reflows). */
internal object StoryType {
    @Composable
    fun of(size: Float, line: Float? = null, weight: FontWeight = GoogleSansWeight.regular, tracking: Float = 0f): TextStyle = historyTextStyle(size, line, weight, tracking)

    /** Headlines and large numbers: bold and a little wide. Set its size with [sized]. */
    @Composable
    fun headline(): TextStyle = historyTextStyle(HEADLINE_SIZE).copy(
        fontFamily = rememberGoogleSansFamily(HEADLINE_WEIGHT, opticalSize = HEADLINE_SIZE, width = HEADLINE_WIDTH),
        fontWeight = FontWeight(HEADLINE_WEIGHT),
        letterSpacing = (-0.01f).em,
        // Lines of about the same length, rather than a last one with a single word.
        lineBreak = LineBreak.Heading,
    )

    private const val HEADLINE_SIZE = 36f
    private const val HEADLINE_WEIGHT = 700
    private const val HEADLINE_WIDTH = 110f
}

/** Echo's bubble: its background, its text, and the show names in it. */
internal data class StoryBubbleColors(val background: Color, val text: Color, val names: Color)

/** Echo's speech bubble: 20dp corners with one 5dp corner pointing at Echo. */
@Composable
internal fun StoryBubble(text: AnnotatedString, colors: StoryBubbleColors, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    Text(text = StoryNames.colored(text, colors.names), style = StoryType.of(15f, 20f, GoogleSansWeight.semiBold).copy(lineBreak = LineBreak.Heading), color = colors.text, modifier = modifier.clip(shape).background(colors.background).padding(horizontal = 15.dp, vertical = 11.dp))
}

internal object StoryBubbles {
    /** Tail at the bottom left (Echo below left). */
    val TailBottomStart = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 5.dp)

    /** Tail at the bottom right (Echo below right). */
    val TailBottomEnd = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 5.dp, bottomStart = 20.dp)
}

/**
 * The boards' soft blob: an ellipse-cornered square whose corners have uneven radii, as a share of
 * its width ([horizontal], from the top-left, clockwise) and height ([vertical]).
 */
internal class StoryBlobShape(private val horizontal: List<Float>, private val vertical: List<Float>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val tlX = horizontal[0] * w
        val trX = horizontal[1] * w
        val brX = horizontal[2] * w
        val blX = horizontal[3] * w
        val tlY = vertical[0] * h
        val trY = vertical[1] * h
        val brY = vertical[2] * h
        val blY = vertical[3] * h
        val path = Path().apply {
            moveTo(tlX, 0f)
            lineTo(w - trX, 0f)
            arcTo(Rect(w - 2 * trX, 0f, w, 2 * trY), -90f, 90f, false)
            lineTo(w, h - brY)
            arcTo(Rect(w - 2 * brX, h - 2 * brY, w, h), 0f, 90f, false)
            lineTo(blX, h)
            arcTo(Rect(0f, h - 2 * blY, 2 * blX, h), 90f, 90f, false)
            lineTo(0f, tlY)
            arcTo(Rect(0f, 0f, 2 * tlX, 2 * tlY), 180f, 90f, false)
            close()
        }
        return Outline.Generic(path)
    }

    companion object {
        /** 46% 54% 44% 56% / 52% 46% 54% 48%: the earlier stories' blobs. */
        val Entry = StoryBlobShape(listOf(0.46f, 0.54f, 0.44f, 0.56f), listOf(0.52f, 0.46f, 0.54f, 0.48f))
    }
}

/** A show's whole artwork, [size] square with [corner] corners; a show without any keeps its place. */
@Composable
internal fun StoryArt(show: StoryShow, size: Float, corner: Float, modifier: Modifier = Modifier) {
    OptimizedImage(url = show.imageUrl, proxyWidth = if (size > 150f) 512 else 256, contentDescription = null, modifier = modifier.size(size.dp).clip(RoundedCornerShape(corner.dp)))
}
