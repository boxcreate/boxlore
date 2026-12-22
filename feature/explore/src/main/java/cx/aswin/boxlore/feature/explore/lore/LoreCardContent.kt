package cx.aswin.boxlore.feature.explore.lore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
    val onPlay: () -> Unit,
    val onQueue: () -> Unit,
    val onPodcast: () -> Unit,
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
 * The question's place, its show and its buttons. [around] fades all but the buttons as the
 * question is tapped open.
 */
@Composable
internal fun LoreCardContent(
    look: LoreCardLook,
    frame: LoreFrame,
    type: LoreType,
    scroll: LoreScrolling,
    actions: LoreCardActions,
    around: () -> Float,
    modifier: Modifier = Modifier,
) {
    val palette = look.scene.palette
    val textScale = loreTextScale().smallest
    // Held in every window, so the details keep their place while there is no room for them beside the shape.
    val beside = rememberLoreScroll("beside-${look.card.episodeId}")
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().shownWhile { around() > 0f }.graphicsLayer { alpha = around() }) {
            val source = @Composable { place: Modifier ->
                LoreSource(look.card, palette, look.minutesLeft, loreMetaLines(textScale), actions.onPodcast, place)
            }
            val onPage = look.scene.fit is LoreFit.OnPage
            LoreQuestion(look.scene, frame, scroll.state, type, Modifier.loreQuestionActions(look.scene.look, actions), scroll.guard) {
                if (!frame.sideBySide) source(Modifier.padding(top = PAGE_SOURCE_ABOVE.dp, bottom = PAGE_SOURCE_BELOW.dp))
            }
            if (frame.sideBySide) {
                LoreBeside(look.card, palette, frame, beside, look.minutesLeft, actions.onPodcast, actions.onEpisode)
            } else if (!onPage) {
                source(Modifier.loreAt(frame.infoStart, frame.sourceTop(textScale)).width(frame.infoWidth.dp))
            }
        }
        LoreActions(
            look = look,
            type = type,
            height = frame.actionsHeight,
            onPlay = actions.onPlay,
            onQueue = actions.onQueue,
            onNext = actions.onNext,
            modifier = Modifier.loreAt(frame.infoStart, frame.actionsTop).width(frame.infoWidth.dp),
        )
    }
}

/** Tapping the question asks for more about it; screen readers can also turn the page from it. */
@Composable
private fun Modifier.loreQuestionActions(look: LoreLook, actions: LoreCardActions): Modifier {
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
            actions.onBack?.let {
                CustomAccessibilityAction(back) {
                it()
                true
            }
            },
        )
    }
        .tabletInputFeedback(interaction, remember(look) { LoreOutlineShape(look) }, enabled = true)
        .clickable(interaction, indication = null, onClickLabel = stringResource(R.string.lore_action_details), onClick = actions.onQuestion)
}

/** Leaves its content out of the page, and out of reach of touches and screen readers, until [visible]. */
internal fun Modifier.shownWhile(visible: () -> Boolean): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    layout(content.width, content.height) { if (visible()) content.place(0, 0) }
}
