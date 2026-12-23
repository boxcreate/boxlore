package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import cx.aswin.boxlore.feature.explore.R
import cx.aswin.boxlore.feature.explore.loreControlClickable
import kotlin.math.min

/**
 * A question turned over: a hint of the answer where the question was, and the button that turns it
 * back. In the shape the hint is drawn by the stage, so this is only its place, read out as text.
 */
@Composable
internal fun LoreAnswer(
    look: LoreCardLook,
    fit: LoreAnswerFit,
    frame: LoreFrame,
    type: LoreType,
    scroll: LoreScrolling,
    actions: LoreCardActions,
    modifier: Modifier = Modifier,
) {
    val palette = look.scene.palette
    val hint = look.scene.slide.answer.orEmpty()
    val textScale = loreTextScale().smallest
    val spoken = Modifier.testTag(LORE_OPENED_TAG).semantics(mergeDescendants = true) { text = AnnotatedString(hint) }
    val back = stringResource(R.string.lore_back_to_question)
    val button = @Composable { place: Modifier -> LoreBackButton(palette, frame.backHeight(textScale), actions.onQuestionSide, place) }
    when (fit) {
        is LoreAnswerFit.Inside -> Box(modifier.loreAt(frame.centreX() - fit.side / 2f, frame.centreY(textScale) - fit.side / 2f).size(fit.side.dp)) {
            val shape = remember(look.scene.look) { LoreOutlineShape(look.scene.look) }
            Box(Modifier.fillMaxSize().then(spoken).loreTurnable(shape, back, actions, actions.onQuestionSide))
            button(Modifier.align(Alignment.BottomCenter))
        }
        is LoreAnswerFit.OnPage -> Column(
            modifier.loreAt(frame.pageStart, frame.pageTop)
                .size(frame.pageWidth.dp, (frame.pageBottom - frame.pageTop).coerceAtLeast(0f).dp)
                .softEnds(scroll.state) { palette.ground }
                .nestedScroll(scroll.guard)
                .verticalScroll(scroll.state),
        ) {
            button(Modifier)
            Spacer(Modifier.height(PAGE_GAP.dp))
            Box(Modifier.fillMaxWidth().then(spoken).loreTurnable(RoundedCornerShape(12.dp), back, actions, actions.onQuestionSide)) {
                val style = remember(type, fit) { type.questionStyle(fit.lines.size, TextAlign.Start, fit.lines.leading) }
                LoreFixedText(hint, style.copy(color = palette.ink), Modifier.fillMaxWidth().clearAndSetSemantics { })
            }
            if (fit.showsSource) {
                LoreSource(
                    look = look,
                    metaLines = 1,
                    onEpisode = actions.onEpisode,
                    modifier = Modifier.padding(top = PAGE_SOURCE_ABOVE.dp, bottom = PAGE_SOURCE_BELOW.dp),
                    showsCover = loreShowsCover(textScale),
                )
            }
        }
    }
}

@Composable
private fun LoreHint(card: LearnCuriosityCard, palette: LorePalette, modifier: Modifier = Modifier) {
    val hint = card.explanation?.takeIf { it.isNotBlank() } ?: return
    Text(hint, color = palette.ink, style = loreText(17, 25, 450), overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/**
 * The column beside the shape in wide windows: the episode, its show and a hint of the answer. It
 * scrolls when large text needs more room; a sideways phone gets a short one that ends cleanly.
 */
@Composable
internal fun LoreBeside(look: LoreCardLook, frame: LoreFrame, scroll: ScrollState, motion: LoreMotion, onEpisode: () -> Unit) {
    val (card, palette) = look.card to look.scene.palette
    val height = (frame.actionsTop - frame.top - 8f).coerceAtLeast(0f)
    val place = Modifier.loreAt(frame.infoStart, frame.top).size(frame.infoWidth.dp, height.dp)
    if (height < SHORT_COLUMN) {
        val row = frame.sourceHeight(loreTextScale().smallest, SHORT_META_LINES).coerceAtMost(height)
        Column(place.padding(top = 6.dp)) {
            LoreSource(look, SHORT_META_LINES, onEpisode, Modifier.height(row.dp), motion = motion)
            Box(Modifier.padding(top = 10.dp).weight(1f).then(motion.words)) { LoreHint(card, palette) }
        }
        return
    }
    val cover = min(COVER_BESIDE, height * COVER_BESIDE_SHARE)
    val travel = (height - COVER_BESIDE_TOP - cover).dp
    var name by remember { mutableIntStateOf(0) }
    Column(place.softEnds(scroll) { motion.ground(palette) }.verticalScroll(scroll)) {
        Column(
            Modifier.padding(top = COVER_BESIDE_TOP.dp).fillMaxWidth()
                .testTag(LORE_SOURCE_TAG)
                // Not clipped: its words move through the whole column.
                .loreControlClickable(enabled = true, shape = RoundedCornerShape(24.dp), onClickLabel = stringResource(R.string.lore_action_details), clips = false, onClick = onEpisode),
        ) {
            LoreCover(card, palette, Modifier.size(cover.dp).then(motion.cover), corner = 24.dp, proxyWidth = 480)
            Column(Modifier.fillMaxWidth().onSizeChanged { name = it.height }.then(motion.wordsBelow(travel))) {
                Text(card.episodeTitle, color = palette.ink, style = loreText(28, 33, 600), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp))
                Text(loreShowLine(card, look.minutesLeft), color = palette.ink, style = loreText(16, 23, 600), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
            }
        }
        LoreHint(card, palette, motion.wordsBelow(travel) { name }.padding(top = 8.dp, bottom = 12.dp))
    }
}

internal const val LORE_OPENED_TAG = "lore_opened"

private const val SHORT_COLUMN = 260f
private const val SHORT_META_LINES = 2
private const val COVER_BESIDE = 168f
private const val COVER_BESIDE_TOP = 20f
private const val COVER_BESIDE_SHARE = 0.36f
