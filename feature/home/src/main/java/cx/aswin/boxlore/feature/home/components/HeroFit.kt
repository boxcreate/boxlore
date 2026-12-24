package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator

/** A size a hero title may take: [size] and [line] in sp, on at most [lines] lines. */
internal data class HeroTitleStep(val size: Int, val line: Int, val lines: Int)

/** The type a title settled on, and whether it is still too long and ends with "…". */
internal data class HeroFittedTitle(val style: TextStyle, val maxLines: Int, val cut: Boolean) {
    /** Compose centres a cut line by its length before the cut, which pushes the "…" off its end. */
    fun aligned(align: TextAlign): TextAlign = if (cut && align == TextAlign.Center) TextAlign.Start else align
}

/**
 * The first of [steps] (largest first) at which [text] fits [width] and [maxHeight] whole, without a
 * word cut in two. A word too long for any of them may be cut, at the largest of the smaller half that
 * holds the title. When none does, the last step, on as many lines as the height holds: the title
 * then ends with "…", and never pushes Play or the show's name off the card.
 */
internal fun fitHeroTitle(
    text: AnnotatedString,
    style: TextStyle,
    steps: List<HeroTitleStep>,
    measurer: TextMeasurer,
    width: Int,
    maxHeight: Int,
    placeholders: (HeroTitleStep) -> List<AnnotatedString.Range<Placeholder>> = { emptyList() },
): HeroFittedTitle {
    fun measured(step: HeroTitleStep, lines: Int): TextLayoutResult = measurer.measure(
        text = text,
        style = style.sized(step),
        overflow = TextOverflow.Ellipsis,
        maxLines = lines,
        placeholders = placeholders(step),
        constraints = Constraints(maxWidth = width.coerceAtLeast(0)),
    )
    for (step in steps) {
        val result = measured(step, step.lines)
        if (!result.hasVisualOverflow && result.size.height <= maxHeight && !splitsWord(result)) return HeroFittedTitle(style.sized(step), step.lines, cut = false)
    }
    for (step in steps.drop(steps.size / 2)) {
        val result = measured(step, step.lines)
        if (!result.hasVisualOverflow && result.size.height <= maxHeight) return HeroFittedTitle(style.sized(step), step.lines, cut = false)
    }
    val last = steps.last()
    var lines = last.lines
    while (lines > 1 && measured(last, lines).size.height > maxHeight) lines--
    return HeroFittedTitle(style.sized(last), lines, cut = measured(last, lines).hasVisualOverflow)
}

private fun TextStyle.sized(step: HeroTitleStep) = copy(fontSize = step.size.sp, lineHeight = step.line.sp)

/** Whether a line ends where no line may break: inside a word too long for the line. */
private fun splitsWord(result: TextLayoutResult): Boolean {
    if (result.lineCount < 2) return false
    val text = result.layoutInput.text.text
    val breaks = BreakIterator.getLineInstance().apply { setText(text) }
    return (0 until result.lineCount - 1).any { line ->
        val end = result.getLineEnd(line)
        end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace() && !breaks.isBoundary(end)
    }
}

/** A hero title at the largest of [steps] that fits the room it is given ([fitHeroTitle]). */
@Composable
internal fun HeroTitleText(
    title: String,
    color: Color,
    steps: List<HeroTitleStep>,
    modifier: Modifier = Modifier,
    style: TextStyle = heroTitleStyle(),
    align: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val density = LocalDensity.current
        val fitted = remember(title, style, steps, width, height, density) { fitHeroTitle(AnnotatedString(title), style, steps, measurer, width, height) }
        Text(
            title,
            style = fitted.style,
            color = color,
            textAlign = fitted.aligned(align),
            maxLines = fitted.maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag("home_hero_title").semantics { heading() },
        )
    }
}

/**
 * A card's title over one line of [supporting] words. The supporting line keeps its room first, so a
 * long title gives way instead of pushing it off.
 */
@Composable
@Suppress("LongParameterList") // The words, their colours and where they sit.
internal fun HeroWords(
    title: String,
    supporting: String,
    color: Color,
    softColor: Color,
    steps: List<HeroTitleStep>,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    Column(
        modifier.heroPeekFade(heroPeekContent()).testTag("home_hero_copy"),
        horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        HeroTitleText(title, color, steps, Modifier.weight(1f, fill = false).fillMaxWidth(), align = align)
        if (supporting.isNotBlank()) HeroSupportingText(supporting, softColor, Modifier.fillMaxWidth().padding(top = 4.dp), align)
    }
}

@Composable
internal fun HeroSupportingText(text: String, color: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, maxLines: Int = 1) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
        color = color,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag("home_hero_supporting_name"),
    )
}

/** The first of [options] (fullest first) that fits [width] on one line; the last when none does. */
internal fun firstFittingLabel(options: List<String>, style: TextStyle, measurer: TextMeasurer, width: Int): String =
    options.firstOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width < width } ?: options.last()

/**
 * One line that says as much as fits: the fullest of [options] that does, and the last one shrunk to
 * [minSize], then ended with "…", when even that is too long. Draws nothing without options.
 */
@Composable
internal fun HeroFitLine(
    options: List<String>,
    style: TextStyle,
    color: Color,
    tag: String,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
    minSize: TextUnit = 11.sp,
) {
    if (options.isEmpty()) return
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val density = LocalDensity.current
        val text = remember(options, style, width, density) { firstFittingLabel(options, style, measurer, width) }
        Text(
            text,
            style = style,
            color = color,
            textAlign = align,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize, stepSize = 0.5.sp),
            modifier = Modifier.testTag(tag),
        )
    }
}
