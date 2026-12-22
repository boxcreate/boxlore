package cx.aswin.boxlore.feature.history.story

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shared picture has no see-through pixels, on any screen density: apps show those as black. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorySharePictureTest {
    @Test
    fun `the corners take the colour beside them and leave no edge`() {
        for (density in listOf(1f, 1.5f, 2.625f, 2.8125f, 3f)) {
            val picture = storySharePicture(frame(density), density)
            val (right, bottom) = picture.width - 1 to picture.height - 1
            assertEquals("top corners at $density", listOf(TOP, TOP), listOf(picture.getPixel(0, 0), picture.getPixel(right, 0)))
            assertEquals("bottom corners at $density", listOf(BOTTOM, BOTTOM), listOf(picture.getPixel(0, bottom), picture.getPixel(right, bottom)))
            // Nothing see-through, and no trace of the rounded edge.
            assertEquals("other colours at $density", emptySet<Int>(), picture.colors().filterNot { it.isNear(TOP) || it.isNear(BOTTOM) }.toSet())
        }
    }

    /** The story's frame with only its share card drawn: a rounded card in one colour, its lower half in another. */
    private fun frame(density: Float): Bitmap {
        val frame = createBitmap((400 * density).toInt(), (890 * density).toInt())
        val card = with(StoryShareSpot) { RectF(X * density, Y * density, (X + WIDTH) * density, (Y + HEIGHT) * density) }
        val corner = StoryShareSpot.CORNER * density
        val canvas = Canvas(frame)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawRoundRect(card, corner, corner, paint.apply { color = TOP })
        canvas.clipRect(0, frame.height / 2, frame.width, frame.height)
        canvas.drawRoundRect(card, corner, corner, paint.apply { color = BOTTOM })
        return frame
    }

    /** The same colour but for the drawing's rounding. */
    private fun Int.isNear(other: Int): Boolean = listOf(24, 16, 8, 0).all { abs((this ushr it and 0xFF) - (other ushr it and 0xFF)) <= 1 }

    private fun Bitmap.colors(): Set<Int> = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toSet()

    private companion object {
        const val TOP = 0xFF161A20.toInt()
        const val BOTTOM = 0xFFD0EFE3.toInt()
    }
}
