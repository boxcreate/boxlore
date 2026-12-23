package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.tabletInputFeedback
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import cx.aswin.boxlore.feature.explore.R

/** What one question's page can do. [onBack] is null on the first question. */
internal class LoreCardActions(
    val onQuestion: () -> Unit,
    /** Back from the hint to the question. */
    val onQuestionSide: () -> Unit,
    val onPlay: () -> Unit,
    val onQueue: () -> Unit,
    val onEpisode: () -> Unit,
    /** From the next button, which the new page grows out of. */
    val onNext: () -> Unit,
    /** The same turns as a swipe, for screen readers. */
    val onSwipeNext: () -> Unit,
    val onBack: (() -> Unit)?,
)

/** One question's own part of the page: everything but the shape, which all questions share. */
@Immutable
internal data class LoreCardLook(
    val card: LearnCuriosityCard,
    val scene: LoreScene,
    val state: LoreEpisodeState,
    val minutesLeft: Long?,
    /** The question its next button leads to. */
    val next: LoreSlide?,
)

/**
 * The question's place and its episode, or its hint once it is turned over. The episode stays
 * where it is, unless the hint needs the whole page. [motion] moves it all while the page turns.
 */
@Composable
internal fun LoreCardContent(
    look: LoreCardLook,
    frame: LoreFrame,
    type: LoreType,
    scroll: LoreScrolling,
    actions: LoreCardActions,
    motion: LoreMotion,
    modifier: Modifier = Modifier,
) {
    val over = motion.over
    val textScale = loreTextScale().smallest
    // Held in every window, so the details keep their place while there is no room for them beside the shape.
    val beside = rememberLoreScroll("beside-${look.card.episodeId}")
    val hint = LoreScrolling(rememberLoreScroll("open-${look.card.episodeId}"), scroll.guard)
    val answer = look.scene.answer
    val isOver by remember(over) { derivedStateOf { over() > 0f } }
    val question = Modifier.graphicsLayer { alpha = motion.question() }
    val front = Modifier.shownWhile { !loreShowsBack(over()) }.graphicsLayer { alpha = (1f - 2f * over()).coerceIn(0f, 1f) }
    val back = Modifier.shownWhile { loreShowsBack(over()) }.graphicsLayer { alpha = (2f * over() - 1f).coerceIn(0f, 1f) }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(question).then(front)) {
            LoreQuestion(look.scene, frame, scroll.state, type, Modifier.loreQuestionActions(look.scene, actions), scroll.guard) {
                if (!frame.sideBySide) {
                    LoreSource(look, loreMetaLines(textScale), actions.onEpisode, Modifier.padding(top = PAGE_SOURCE_ABOVE.dp, bottom = PAGE_SOURCE_BELOW.dp))
                }
            }
        }
        if (frame.sideBySide) {
            LoreBeside(look, frame, beside, motion, actions.onEpisode)
        } else if (look.scene.fit is LoreFit.Inside) {
            // As tall for every question, so the cover keeps its place from one to the next.
            val place = Modifier.loreAt(frame.infoStart, frame.sourceTop(textScale)).size(frame.infoWidth.dp, frame.sourceHeight(textScale).dp)
            LoreSource(look, loreMetaLines(textScale), actions.onEpisode, if (answer is LoreAnswerFit.OnPage) place.then(front) else place, motion = motion)
        }
        if (answer != null && isOver) {
            Box(Modifier.fillMaxSize().then(question).then(back)) { LoreAnswer(look, answer, frame, type, hint, actions) }
        }
    }
}

/** Tapping the question turns it over, or opens its episode where there is nothing to turn over to. */
@Composable
private fun Modifier.loreQuestionActions(scene: LoreScene, actions: LoreCardActions): Modifier {
    val label = stringResource(if (scene.answer != null) R.string.lore_show_hint else R.string.lore_action_details)
    return loreTurnable(remember(scene.look) { LoreOutlineShape(scene.look) }, label, actions, actions.onQuestion)
}

/** A side of the question: a tap does what [label] says, and screen readers can also turn the page from it. */
@Composable
internal fun Modifier.loreTurnable(shape: Shape, label: String, actions: LoreCardActions, onClick: () -> Unit): Modifier {
    val next = stringResource(R.string.lore_next_question)
    val back = stringResource(R.string.lore_previous_question)
    val interaction = remember { MutableInteractionSource() }
    return semantics {
        liveRegion = LiveRegionMode.Polite
        customActions = listOfNotNull(
            CustomAccessibilityAction(next) {
                actions.onSwipeNext()
                true
            },
            actions.onBack?.let { goBack ->
                CustomAccessibilityAction(back) {
                    goBack()
                    true
                }
            },
        )
    }
        .tabletInputFeedback(interaction, shape, enabled = true)
        .clickable(interaction, indication = null, onClickLabel = label, onClick = onClick)
}

/** Leaves its content out of the page, and out of reach of touches and screen readers, until [visible]. */
internal fun Modifier.shownWhile(visible: () -> Boolean): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    layout(content.width, content.height) { if (visible()) content.place(0, 0) }
}
