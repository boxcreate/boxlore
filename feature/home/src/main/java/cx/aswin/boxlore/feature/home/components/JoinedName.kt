package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight

/**
 * A name as one [large] line where it fits; else up to [lines] lines from [small] down, as large as
 * they can be while the longest word still fits a line. Only a word too long even at the smallest
 * size may be cut.
 */
@Composable
internal fun JoinedName(name: String, color: Color, tag: String, large: TextUnit, small: TextUnit, lines: Int) {
    val style = joinedTitleStyle().copy(lineHeight = 1.24.em)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val density = LocalDensity.current
        val (oneLine, wrapped) = remember(name, style, large, small, width, density) {
            fun fits(text: String, size: TextUnit) = measurer.measure(text, style.copy(fontSize = size), maxLines = 1, softWrap = false).size.width <= width
            // Sizes are tried one by one: large text settings don't scale every size by the same amount.
            val sizes = generateSequence(small.value) { it - 0.5f }.takeWhile { it >= SmallestName.value }.map { it.sp }
            val words = name.split(' ')
            val whole = sizes.firstOrNull { size -> words.all { fits(it, size) } }
            fits(name, large) to (whole ?: SmallestName.takeIf { words.size > 1 && fits(words.first(), it) })
        }
        val wraps = lines > 1 && wrapped != null
        val size = if (oneLine) large else wrapped?.takeIf { wraps } ?: small
        Text(
            text = name,
            style = style.copy(fontSize = size),
            color = color,
            maxLines = if (oneLine || !wraps) 1 else lines,
            softWrap = !oneLine && wraps,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = SmallestName, maxFontSize = size, stepSize = 0.5.sp),
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
internal fun joinedTitleStyle(): TextStyle =
    MaterialTheme.typography.titleMedium.copy(fontWeight = GoogleSansWeight.semiBold, fontSize = JoinedTitleSize, lineHeight = 25.sp, letterSpacing = (-0.3).sp)

internal val JoinedTitleSize = 20.sp
private val SmallestName = 11.sp
