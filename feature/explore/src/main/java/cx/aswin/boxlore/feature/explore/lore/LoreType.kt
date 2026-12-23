package cx.aswin.boxlore.feature.explore.lore

import android.content.Context
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.LocalFontRoundness
import cx.aswin.boxlore.core.designsystem.theme.buildGoogleSansFamily
import kotlin.math.ceil
import kotlin.math.max

/**
 * Lore's big type: one measurer both fits the text and lays it out for drawing, so what was
 * measured is what is drawn. Sizes are in dp and already include the phone's text size.
 */
@Stable
internal class LoreType(
    private val measurer: TextMeasurer,
    private val density: Float,
    private val wordFamily: (stretch: Int) -> FontFamily,
    private val questionFamily: FontFamily,
) : LoreRuler {
    private val families = HashMap<Int, FontFamily>()
    private val wordWidths = HashMap<Pair<String, Int>, Float>()

    val words = LoreWordFitter(this)
    val fitter = LoreFitter(this, words)
    val answers = LoreAnswerFitter(this, fitter)

    override fun wordWidth(word: String, stretch: Int): Float = wordWidths.getOrPut(word to stretch) {
        val width = wordLayout(word, PROBE_SIZE, stretch).size.width / density / PROBE_SIZE
        // Tight spacing is also taken off after the last letter, where nothing follows it.
        width - WORD_SPACING
    }

    override fun lines(text: String, size: Float, maxWidth: Float, leading: Float): LoreLines {
        val layout = questionLayout(text, size, maxWidth, TextAlign.Center, leading)
        val widths = List(layout.lineCount) { line -> (layout.getLineRight(line) - layout.getLineLeft(line)) / density }
        val splits = (0 until layout.lineCount - 1).any { line -> !endsBetweenWords(text, layout.getLineEnd(line)) } ||
            widths.any { it > maxWidth + 1f }
        return LoreLines(widths, size, splits, leading)
    }

    fun wordLayout(word: String, size: Float, stretch: Int): TextLayoutResult = measurer.measure(
        text = word,
        style = TextStyle(
            fontFamily = families.getOrPut(stretch) { wordFamily(stretch) },
            fontSize = size.sp,
            letterSpacing = WORD_SPACING.em,
        ),
        softWrap = false,
        maxLines = 1,
        density = Density(density, 1f),
    )

    fun questionLayout(text: String, size: Float, maxWidth: Float, align: TextAlign, leading: Float = LORE_LINE_HEIGHT): TextLayoutResult {
        val width = max(1, ceil(maxWidth * density).toInt())
        return measurer.measure(
            text = text,
            style = questionStyle(size, align, leading),
            constraints = Constraints(minWidth = width, maxWidth = width),
            density = Density(density, 1f),
        )
    }

    /** The question's look at [size]; every line takes exactly [leading] of it. */
    fun questionStyle(size: Float, align: TextAlign, leading: Float = LORE_LINE_HEIGHT): TextStyle = TextStyle(
        fontFamily = questionFamily,
        fontSize = size.sp,
        lineHeight = (size * leading).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        lineBreak = LineBreak.Heading,
        textAlign = align,
        letterSpacing = QUESTION_SPACING.em,
    )

    /** The next question's word in its button, laid out. */
    fun labelLayout(text: String, word: LoreWord): TextLayoutResult =
        measurer.measure(text = text, style = labelStyle(word), softWrap = false, maxLines = 1, density = Density(density, 1f))

    fun labelStyle(word: LoreWord): TextStyle = TextStyle(
        fontFamily = families.getOrPut(word.stretch) { wordFamily(word.stretch) },
        fontSize = word.size.sp,
        letterSpacing = WORD_SPACING.em,
        lineHeight = (word.size * 1.05f).sp,
    )

    companion object {
        private const val PROBE_SIZE = 100f
        private const val WORD_SPACING = -0.03f
        private const val QUESTION_SPACING = -0.01f
        private const val WORD_WEIGHT = 600
        private const val QUESTION_WEIGHT = 500

        fun create(measurer: TextMeasurer, density: Float, context: Context, roundness: Float): LoreType = LoreType(
            measurer = measurer,
            density = density,
            wordFamily = { stretch -> buildGoogleSansFamily(context, roundness, WORD_WEIGHT, opticalSize = 144f, width = stretch.toFloat()) },
            questionFamily = buildGoogleSansFamily(context, roundness, QUESTION_WEIGHT, opticalSize = 30f),
        )

        private fun endsBetweenWords(text: String, end: Int): Boolean {
            if (end <= 0 || end >= text.length) return true
            val before = text[end - 1]
            return before.isWhitespace() || before in "-/–—" || text[end].isWhitespace()
        }
    }
}

/** Text whose size already includes the phone's text size, or must not follow it. */
@Composable
internal fun LoreFixedText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
        BasicText(text, modifier, style)
    }
}

@Composable
internal fun rememberLoreType(): LoreType {
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current.density
    val direction = LocalLayoutDirection.current
    val context = LocalContext.current
    val roundness = LocalFontRoundness.current
    return remember(resolver, density, direction, context, roundness) {
        LoreType.create(TextMeasurer(resolver, Density(density, 1f), direction, cacheSize = 32), density, context, roundness)
    }
}

/** The phone's text size as it applies to the question's normal and smallest sizes. */
@Composable
internal fun loreTextScale(): LoreTextScale {
    val density = LocalDensity.current
    return with(density) { LoreTextScale(question = 30.sp.toDp().value / 30f, smallest = 18.sp.toDp().value / 18f) }
}
