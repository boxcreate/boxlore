package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The question on screen as listeners touch and hear it. Inside the shape its words are drawn by
 * the stage, so this is only the shape's place, read out as one heading. When they don't fit there,
 * the question is set here on the page, under the small shape and above [footer], and scrolls if
 * it must.
 */
@Composable
internal fun LoreQuestion(
    scene: LoreScene,
    frame: LoreFrame,
    scroll: ScrollState,
    type: LoreType,
    modifier: Modifier = Modifier,
    connection: NestedScrollConnection? = null,
    footer: @Composable () -> Unit = {},
) {
    val spoken = Modifier.testTag(LORE_QUESTION_TAG).semantics(mergeDescendants = true) {
        heading()
        text = AnnotatedString(scene.slide.sentence)
    }
    when (val fit = scene.fit) {
        is LoreFit.Inside -> {
            val scale = loreTextScale().smallest
            Box(Modifier.loreAt(frame.centreX() - fit.side / 2f, frame.centreY(scale) - fit.side / 2f).size(fit.side.dp).then(spoken).then(modifier))
        }
        is LoreFit.OnPage -> Column(
            Modifier.loreAt(frame.pageStart, frame.pageTop)
                .size(frame.pageWidth.dp, (frame.pageBottom - frame.pageTop).coerceAtLeast(0f).dp)
                .softEnds(scroll, above = scene.palette.ground, below = scene.palette.ground)
                .then(if (connection != null) Modifier.nestedScroll(connection) else Modifier)
                .verticalScroll(scroll),
        ) {
            Column(Modifier.fillMaxWidth().then(spoken).then(modifier)) {
                if (fit.side > 0f) Spacer(Modifier.height((fit.side + PAGE_GAP).dp))
                val style = remember(type, fit) { type.questionStyle(fit.lines.size, TextAlign.Start) }
                LoreFixedText(fit.text, style.copy(color = scene.palette.ink), Modifier.fillMaxWidth().clearAndSetSemantics { })
            }
            footer()
        }
    }
}

internal const val LORE_QUESTION_TAG = "lore_question"
