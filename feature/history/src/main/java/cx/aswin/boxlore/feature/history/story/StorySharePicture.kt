package cx.aswin.boxlore.feature.history.story

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import androidx.core.graphics.createBitmap
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The picture that is shared: the share card cut from the story's [frame] as drawn (Echo included), at the
 * screen's resolution. Its rounded corners are filled with the colour beside them, so the picture is a plain
 * rectangle with nothing see-through, which some apps would show as black.
 */
internal fun storySharePicture(frame: Bitmap, density: Float): Bitmap {
    // Only pixels the card covers whole: its edges can fall inside a pixel.
    val left = ceil(StoryShareSpot.X * density).toInt().coerceIn(0, frame.width - 1)
    val top = ceil(StoryShareSpot.Y * density).toInt().coerceIn(0, frame.height - 1)
    val right = floor((StoryShareSpot.X + StoryShareSpot.WIDTH) * density).toInt().coerceIn(left + 1, frame.width)
    val bottom = floor((StoryShareSpot.Y + StoryShareSpot.HEIGHT) * density).toInt().coerceIn(top + 1, frame.height)
    // The frame can be in the graphics chip's memory, where pixels can't be read.
    val card = Bitmap.createBitmap(frame, left, top, right - left, bottom - top).copy(Bitmap.Config.ARGB_8888, false)
    val picture = createBitmap(card.width, card.height)
    val canvas = Canvas(picture)
    canvas.drawBitmap(card, 0f, 0f, null)
    val corner = StoryShareSpot.CORNER * density
    val (width, height) = card.width.toFloat() to card.height.toFloat()
    val fill = Paint() // Not softened: it meets the same colour.
    for (atLeft in listOf(true, false)) {
        for (atTop in listOf(true, false)) {
            val middle = PointF(if (atLeft) corner else width - corner, if (atTop) corner else height - corner)
            // The colour just past where the corner's curve meets the card's top or bottom edge.
            val beside = if (atLeft) middle.x + EDGE_PX else middle.x - EDGE_PX
            fill.color = card.getPixel(beside.toInt(), if (atTop) 0 else card.height - 1)
            // A little inside the curve, over its softened edge, which would stay visible as a thin line.
            val outside = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                addRect(middle.x - corner, middle.y - corner, middle.x + corner, middle.y + corner, Path.Direction.CW)
                addCircle(middle.x, middle.y, corner - EDGE_PX, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipRect(if (atLeft) 0f else middle.x, if (atTop) 0f else middle.y, if (atLeft) middle.x else width, if (atTop) middle.y else height)
            canvas.drawPath(outside, fill)
            canvas.restore()
        }
    }
    return picture
}

/** How far the curve's softened edge reaches into the card. */
private const val EDGE_PX = 2f
