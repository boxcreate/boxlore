package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/** The next question's shape growing out of its button until it covers the page. */
internal class LoreReveal(private val look: LoreLook, private val buttonReach: Float, private val bleed: Float) {
    private val path = Path()

    /** The shape [amount] of the way, grown from [centre] on a page of [size] that runs [bleed] past it. */
    fun at(centre: Offset, amount: Float, size: Size): Path {
        val far = hypot(max(centre.x, size.width - centre.x) + bleed, max(centre.y, size.height - centre.y) + bleed)
        val full = far / look.outline.inner
        look.outline.drawInto(path, LoreSeat(centre, buttonReach + (full - buttonReach) * amount.coerceIn(0f, 1f).pow(GROWTH)))
        return path
    }

    val margin: Float get() = bleed

    private companion object {
        /** Starts slowly, so the shape is seen leaving its button. */
        const val GROWTH = 1.7f
    }
}

/** The next page behind its buttons, seen through the growing shape. */
@Composable
internal fun LoreRevealStage(next: LoreScene, button: Color, reveal: LoreReveal, growsFrom: () -> Offset?, amount: () -> Float, modifier: Modifier = Modifier) {
    val shape = remember { Path() }
    Canvas(modifier.fillMaxSize()) {
        val centre = growsFrom() ?: return@Canvas
        val grown = amount()
        clipPath(reveal.at(centre, grown, size)) {
            // It leaves in the button's own colour and turns into the page's on the way.
            drawRect(
                lerp(button, next.palette.ground, (grown * 2.5f).coerceIn(0f, 1f)),
                topLeft = Offset(-reveal.margin, -reveal.margin),
                size = Size(size.width + 2 * reveal.margin, size.height + 2 * reveal.margin),
            )
            drawLoreStage(next, null, LoreFrameState(0f, 0f, null, 0f, 0f), shape)
        }
    }
}

/** Shows this page's buttons and text only inside the growing shape. */
internal fun Modifier.seenThrough(reveal: LoreReveal, growsFrom: () -> Offset?, amount: () -> Float): Modifier = drawWithContent {
    val centre = growsFrom()
    if (centre == null) drawContent() else clipPath(reveal.at(centre, amount(), size)) { this@drawWithContent.drawContent() }
}
