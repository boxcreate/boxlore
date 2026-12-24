package cx.aswin.boxlore.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

/**
 * Two tones a cover is redrawn in: its darkest parts become [shadow] and its brightest [highlight],
 * by brightness alone ([colorFilter]). [ArtworkTones] picks the pair for a cover.
 */
@Immutable
data class ArtworkDuotone(val shadow: Color, val highlight: Color) {
    /**
     * A color matrix that maps each pixel's brightness onto the line from [shadow] to [highlight],
     * with a slight contrast lift so flat covers keep their shapes. Cheap, works on every Android
     * version and needs no extra bitmap.
     */
    fun colorFilter(): ColorFilter {
        // Brightness after the contrast lift: c * (0.2126 R + 0.7152 G + 0.0722 B) - (c - 1) * 127.5.
        val lift = (DuotoneContrast - 1f) * 127.5f
        fun row(from: Float, to: Float): FloatArray {
            val span = (to - from) * DuotoneContrast
            return floatArrayOf(span * 0.2126f, span * 0.7152f, span * 0.0722f, 0f, from * 255f - (to - from) * lift)
        }
        return ColorFilter.colorMatrix(
            ColorMatrix(
                row(shadow.red, highlight.red) + row(shadow.green, highlight.green) + row(shadow.blue, highlight.blue) +
                    floatArrayOf(0f, 0f, 0f, 1f, 0f),
            ),
        )
    }
}

private const val DuotoneContrast = 1.12f
