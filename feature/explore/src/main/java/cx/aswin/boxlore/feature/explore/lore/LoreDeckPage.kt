package cx.aswin.boxlore.feature.explore.lore

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.feature.explore.LearnCuriosityCard
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** The questions around the one on screen; the first of [cards] is on screen, [previous] came before it. */
@Immutable
internal data class LoreDeck(val cards: List<LearnCuriosityCard>, val previous: LearnCuriosityCard?) {
    val current: LearnCuriosityCard get() = cards.first()
    val next: LearnCuriosityCard? get() = cards.getOrNull(1)

    /** The question after [card], for its button. */
    fun after(card: LearnCuriosityCard): LearnCuriosityCard? =
        if (card.episodeId == previous?.episodeId) current else cards.getOrNull(cards.indexOfFirst { it.episodeId == card.episodeId } + 1)
}

/** What listeners can do with a question. */
@Stable
internal class LoreDeckActions(
    val onNext: (LearnCuriosityCard) -> Unit,
    val onBack: (LearnCuriosityCard) -> Unit,
    val onPlay: (LearnCuriosityCard) -> Unit,
    val onQueue: (LearnCuriosityCard) -> Unit,
    val onEpisode: (LearnCuriosityCard) -> Unit,
    /** They asked for more about the question, by turning it over or opening its episode. */
    val onDetails: (LearnCuriosityCard) -> Unit,
)

/** The episode playing now: how far through it is, 0 to 1, and the minutes it has left. */
@Stable
internal class LoreListening(val played: () -> Float, val minutesLeft: () -> Long?)

/**
 * One question filling the page. Swiping up, or its button, moves on to the next; swiping down goes
 * back, on either side of the shape. Tapping it turns it over to a hint of the answer, or opens the
 * episode when there is no hint or the window shows it beside the shape or is too short for it.
 */
@Composable
internal fun LoreDeckPage(
    deck: LoreDeck,
    episodeState: (LearnCuriosityCard) -> LoreEpisodeState,
    listening: LoreListening,
    actions: LoreDeckActions,
    surroundings: LoreSurroundings,
    area: Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestDeck by rememberUpdatedState(deck)
    val latestActions by rememberUpdatedState(actions)
    val opening = rememberLoreOpening(deck.current.episodeId)
    val turn = remember(scope, haptics, opening) {
        LoreTurn(scope, onCommitPoint = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }) { way, _ ->
            val shown = latestDeck
            val turns = way == LoreWay.Next || shown.previous != null
            when {
                way == LoreWay.Next -> latestActions.onNext(shown.current)
                turns -> latestActions.onBack(shown.current)
            }
            turns
        }
    }
    // Every new deck, not only a new question: a refresh can keep the one a turn was leaving.
    LaunchedEffect(deck, turn) { turn.onShown(deck.current.episodeId) }
    val palettes = rememberLorePalettes()
    val slides = rememberLoreSlides(deck)
    val stage = remember(deck, slides, turn, opening, palettes) {
        LoreDeckStage(
            deck = deck,
            turning = turn,
            opening = opening,
            current = palettes(slides.of(deck.current).look),
            next = palettes(deck.next?.let { slides.of(it).look } ?: LoreLook.Other),
            previous = deck.previous?.let { palettes(slides.of(it).look) },
        )
    }
    // The app's navigation bar follows in steps, which look the same and leave it far less to redraw.
    val barTurn = remember(stage) { derivedStateOf { (stage.turn().coerceIn(-1f, 1f) * BAR_STEPS).roundToInt() / BAR_STEPS } }
    LorePageColors(surroundings, { stage.palette(barTurn.value) }, ink = { stage.colour(LorePalette::ink) }, soft = { stage.colour(LorePalette::soft) })
    LoreLayout(surroundings, area.scrollable(turn.dragState, Orientation.Vertical, flingBehavior = turn), stage::ground) { frame ->
        LoreDeckContent(stage, slides, frame, episodeState, listening, actions)
    }
}

/** The deck's questions as slides, kept while their card is around. */
internal class LoreSlides(private val slides: Map<String, LoreSlide>) {
    fun of(card: LearnCuriosityCard): LoreSlide = slides.getValue(card.episodeId)
}

@Composable
private fun rememberLoreSlides(deck: LoreDeck): LoreSlides {
    val cards = remember(deck) { listOfNotNull(deck.previous) + deck.cards.take(SLIDES_AHEAD) }
    return remember(cards) { LoreSlides(cards.associate { it.episodeId to LoreSlide.of(it.episodeId, it.question, answer = it.explanation) }) }
}

/** Which question is turned over to its hint, and how far round it is. */
@Stable
internal class LoreOpening(initial: String?) {
    var openId by mutableStateOf(initial)
        private set
    private var shownId by mutableStateOf(initial)
    private var amount by mutableFloatStateOf(if (initial != null) 1f else 0f)

    fun isOpen(id: String) = openId == id

    fun amountOf(id: String): Float = if (shownId == id) amount else 0f

    fun open(id: String) {
        if (shownId != id) amount = 0f
        openId = id
        shownId = id
    }

    fun close() {
        openId = null
    }

    fun closeNow() {
        openId = null
        amount = 0f
    }

    suspend fun settle() = animate(amount, if (openId != null) 1f else 0f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 230f, visibilityThreshold = 0.002f)) { value, _ -> amount = value }
}

@Composable
private fun rememberLoreOpening(currentId: String): LoreOpening {
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    val opening = remember { LoreOpening(saved) }
    // A question that is no longer on screen turns back, so coming back to it starts from its own side.
    LaunchedEffect(currentId) { if (opening.openId != null && opening.openId != currentId) opening.closeNow() }
    LaunchedEffect(opening.openId) {
        saved = opening.openId
        opening.settle()
    }
    return opening
}

/** The colours and progress of a deck mid-turn, read while drawing. */
@Stable
internal class LoreDeckStage(
    val deck: LoreDeck,
    val turning: LoreTurn,
    val opening: LoreOpening,
    val current: LorePalette,
    val next: LorePalette,
    val previous: LorePalette?,
) {
    private val id = deck.current.episodeId

    /** How far the page has turned, either way and by swipe or button. */
    fun turn(): Float = turning.progressOf(id)

    /** How far the shape itself has turned; a pressed button grows the next page over it instead. */
    fun swiped(): Float = if (growsFrom() != null) 0f else turn()

    fun grown(): Float = turn()

    fun growsFrom(): Offset? = turning.growsFrom.takeIf { turn() > 0f }

    /** How far the question is turned over to its hint. */
    fun over(): Float = opening.amountOf(id).coerceIn(0f, 1f)

    private fun target(way: Float): LorePalette = if (way < 0f) previous ?: current else next

    private fun mixed(amount: Float): Float = loreEase(abs(amount).coerceAtMost(1f))

    fun ground(): Color = lerp(current.ground, target(swiped()).ground, mixed(swiped()))

    /** A colour of what stays on screen while the page turns: the header, the buttons. */
    fun colour(of: (LorePalette) -> Color): Color = lerp(of(current), of(target(turn())), mixed(turn()))

    /** Every colour [turn] of the way to the next question, or back to the one before. */
    fun palette(turn: Float): LorePalette = lerp(current, target(turn), mixed(turn))

    /** How visible the question on screen is, and the one coming in. */
    fun leaving(): Float = (1f - abs(swiped()) * LEAVE_RATE).coerceIn(0f, 1f)

    /** As [leaving], also when the next page grows out of its button. */
    fun fading(): Float = (1f - abs(turn()) * LEAVE_RATE).coerceIn(0f, 1f)

    /** How much of the next episode shows in the growing page, once the page has its own colour. */
    fun revealed(): Float = ((turn() - REVEALED_FROM) / (REVEALED_BY - REVEALED_FROM)).coerceIn(0f, 1f)

    fun arriving(way: LoreWay): Float = when {
        turn() * way.sign <= 0f -> 0f
        // The growing shape starts plain: the next page's own buttons come once it has room for them.
        growsFrom() != null -> ((turn() - GROWN_FROM) / (GROWN_BY - GROWN_FROM)).coerceIn(0f, 1f)
        else -> ((abs(turn()) - ARRIVE_FROM) / (1f - ARRIVE_FROM)).coerceIn(0f, 1f)
    }
}

/** The questions laid out for the window: the one on screen and those a swipe away. */
internal class LoreDeckScenes(val current: LoreScene, val next: LoreScene, val previous: LoreScene?)

@Composable
private fun rememberLoreScenes(stage: LoreDeckStage, slides: LoreSlides, frame: LoreFrame, scale: LoreTextScale, type: LoreType): LoreDeckScenes {
    val deck = stage.deck
    val current = rememberLoreScene(slides.of(deck.current), stage.current, frame, scale, type)
    val next = rememberLoreScene(deck.next?.let(slides::of) ?: BlankSlide, stage.next, frame, scale, type)
    val previous = deck.previous?.let { rememberLoreScene(slides.of(it), stage.previous ?: stage.current, frame, scale, type) }
    return LoreDeckScenes(current, next, previous)
}

/** One laid-out deck: what its questions and their shape all need. */
@Stable
private class LoreDeckView(
    val stage: LoreDeckStage,
    val slides: LoreSlides,
    val scenes: LoreDeckScenes,
    val frame: LoreFrame,
    val textScale: Float,
    val episodeState: (LearnCuriosityCard) -> LoreEpisodeState,
    val listening: LoreListening,
    val actions: LoreDeckActions,
) {
    val deck: LoreDeck = stage.deck
    val card: LearnCuriosityCard = deck.current

    /** Whether the question is asked to be turned over; [over] is how far it is on its way there. */
    val isOver: Boolean = scenes.current.answer != null && stage.opening.isOpen(card.episodeId)

    fun over(): Float = if (scenes.current.answer != null) stage.over() else 0f

    fun lookOf(shown: LearnCuriosityCard, scene: LoreScene): LoreCardLook {
        val state = episodeState(shown)
        return LoreCardLook(shown, scene, state, if (state.isCurrent) listening.minutesLeft() else null, deck.after(shown)?.let(slides::of))
    }

    /** What [shown] can do; the next page grows out of its button at [button]. */
    fun actionsOf(shown: LearnCuriosityCard, button: Offset) = LoreCardActions(
        onQuestion = {
            actions.onDetails(shown)
            if (scenes.current.answer != null) stage.opening.open(shown.episodeId) else actions.onEpisode(shown)
        },
        onQuestionSide = stage.opening::close,
        onPlay = { actions.onPlay(shown) },
        onQueue = { actions.onQueue(shown) },
        onEpisode = {
            actions.onDetails(shown)
            actions.onEpisode(shown)
        },
        onNext = { stage.turning.turn(LoreWay.Next, from = button) },
        onSwipeNext = { stage.turning.turn(LoreWay.Next) },
        onBack = if (deck.previous == null) null else ({ stage.turning.turn(LoreWay.Back) }),
    )
}

@Composable
private fun LoreDeckContent(
    stage: LoreDeckStage,
    slides: LoreSlides,
    frame: LoreFrame,
    episodeState: (LearnCuriosityCard) -> LoreEpisodeState,
    listening: LoreListening,
    actions: LoreDeckActions,
) {
    val type = rememberLoreType()
    val scale = loreTextScale()
    val scenes = rememberLoreScenes(stage, slides, frame, scale, type)
    val view = LoreDeckView(stage, slides, scenes, frame, scale.smallest, episodeState, listening, actions)
    val id = view.card.episodeId
    BackHandler(enabled = view.isOver) { stage.opening.close() }
    LoreTurnSize(view)

    val guard = remember(stage.turning, id) { LoreScrollGuard({ stage.turning.progressOf(id) != 0f }, stage.turning.dragState::dispatchRawDelta) }
    // Held in every window, so both keep their place while there is no use for them.
    val scroll = LoreCardScrolling(LoreScrolling(rememberLoreScroll(id), guard), rememberLoreScroll("beside-$id"))
    LoreDeckShape(view, scroll.question.state)
    LoreDeckCards(view, type, scroll)
}

/** Tells the turn how far a finger goes on this page. */
@Composable
private fun LoreTurnSize(view: LoreDeckView) {
    val page = with(LocalDensity.current) {
        LoreTurnPage(
            key = view.card.episodeId,
            span = max(view.frame.side(view.textScale), SMALLEST_SPAN).dp.toPx(),
            commit = COMMIT.dp.toPx(),
            hasBack = view.deck.previous != null,
        )
    }
    view.stage.turning.update(page)
}

/** The question on screen, with those a swipe away waiting around it, and the buttons they share. */
@Composable
private fun LoreDeckCards(view: LoreDeckView, type: LoreType, scroll: LoreCardScrolling) {
    val (stage, scenes, frame) = Triple(view.stage, view.scenes, view.frame)
    val density = LocalDensity.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val button = remember(frame, density, mirrored) { nextButtonCentre(frame, density, mirrored) }
    val reveal = remember(scenes.next.look, frame, density) {
        with(density) { LoreReveal(scenes.next.look, (frame.actionsHeight / 2f).dp.toPx(), REVEAL_BLEED.dp.toPx()) }
    }
    LoreRevealStage(scenes.next, scenes.next.look.button(from = scenes.current.look).container, reveal, stage::growsFrom, stage::grown, Modifier.zIndex(1f))

    val current = view.lookOf(view.card, scenes.current)
    val before = view.deck.previous?.let { card -> scenes.previous?.let { view.lookOf(card, it) } }
    val after = view.deck.next?.let { view.lookOf(it, scenes.next) }
    val hintOnPage = view.showsHintOnPage(current)
    val stays = { way: LoreWay -> !hintOnPage && loreEpisodeStays(frame, scroll.beside, current, if (way == LoreWay.Next) after else before) }

    // One place per question, so its cover and its scrolling come along when it becomes the one on screen.
    for ((look, way) in listOfNotNull(before?.to(LoreWay.Back), current to null, after?.to(LoreWay.Next))) {
        key(look.card.episodeId) {
            val motion = remember(stage, way, frame, current, before, after, hintOnPage, scroll.beside) { LoreMotion(stage, way, if (way == null) view::over else NotOver, stays) }
            val waiting = LoreCardScrolling(LoreScrolling(rememberLoreScroll(look.card.episodeId), scroll.question.guard), rememberLoreScroll("beside-${look.card.episodeId}"))
            val place = when (way) {
                null -> Modifier
                LoreWay.Back -> Modifier.zIndex(1f)
                LoreWay.Next -> Modifier.zIndex(2f).seenThrough(reveal, stage::growsFrom, stage::grown)
            }
            LoreCardContent(
                look = look,
                frame = frame,
                type = type,
                scroll = if (way == null) scroll else waiting,
                actions = view.actionsOf(look.card, button),
                motion = motion,
                modifier = if (way == null) place else place.shownWhile(motion::isInView).clearAndSetSemantics { },
            )
        }
    }

    val turning = remember(stage, current, before, after) { LoreButtonTurn(stage, before, current, after) }
    LoreActions(turning, type, frame.actionsHeight, view.actionsOf(view.card, button), Modifier.zIndex(3f).loreAt(frame.infoStart, frame.actionsTop).width(frame.infoWidth.dp))
}

/** A question waiting its turn is on its own side. */
private val NotOver: () -> Float = { 0f }

/** Whether the question is turned over to a hint set on the page, which takes the place of the episode's row. */
private fun LoreDeckView.showsHintOnPage(current: LoreCardLook): Boolean = isOver && current.scene.answer is LoreAnswerFit.OnPage

/**
 * Whether the episodes of two questions sit in the same place, so one can give way to the other there.
 * A column [beside] the shape that has scrolled has taken its cover along.
 */
private fun loreEpisodeStays(frame: LoreFrame, beside: ScrollState, from: LoreCardLook, to: LoreCardLook?): Boolean = when {
    to == null -> false
    frame.sideBySide -> beside.value == 0
    else -> from.scene.fit is LoreFit.Inside && to.scene.fit is LoreFit.Inside
}

/** The shape, with its playback ring and swipe arrows. */
@Composable
private fun LoreDeckShape(view: LoreDeckView, scroll: ScrollState) {
    val (stage, scenes, frame) = Triple(view.stage, view.scenes, view.frame)
    val current = scenes.current
    val key = current.slide.key
    val density = LocalDensity.current
    val isPlaying = view.episodeState(view.card).isCurrent
    val inside = current.fit as? LoreFit.Inside
    val scrollTop = with(density) { frame.pageTop.dp.toPx() }
    val ring = rememberLoreRing(key, shown = isPlaying && inside != null)
    LoreStage(
        current = current,
        target = { if (stage.swiped() < 0f) scenes.previous else scenes.next },
        state = { LoreFrameState(stage.swiped(), view.over(), ring.value, current.scrolledBy(scroll), scrollTop) },
    )
    if (inside == null) return
    // A hint set on the page takes the shape's place, and what is around the shape goes with it.
    val hides = current.answer is LoreAnswerFit.OnPage
    val still = { stage.leaving() * if (hides) (1f - view.over() * MARKS_FADE).coerceIn(0f, 1f) else 1f }
    if (isPlaying) LoreRing(current, { ring.value * still() }, view::over, view.listening.played)
    LoreArrows(key, LoreArrowSeat.of(frame, view.textScale, inside.side, scenes.previous != null), current.palette.ink, stage::swiped, still)
}

private fun nextButtonCentre(frame: LoreFrame, density: Density, mirrored: Boolean): Offset = with(density) {
    val fromStart = frame.infoStart + frame.infoWidth - frame.actionsHeight / 2f
    Offset((if (mirrored) frame.width - fromStart else fromStart).dp.toPx(), (frame.actionsTop + frame.actionsHeight / 2f).dp.toPx())
}

/** Where the last question turns to: Lore's own page, before it says there is nothing more. */
private val BlankSlide = LoreSlide("", "", "", LoreLook.Other)

private const val SLIDES_AHEAD = 3
private const val SMALLEST_SPAN = 260f

/** How far a finger drags before letting go turns the page. */
private const val COMMIT = 88f
private const val LEAVE_RATE = 2.4f
private const val ARRIVE_FROM = 0.6f
private const val GROWN_FROM = 0.4f
private const val GROWN_BY = 0.75f
private const val MARKS_FADE = 3f
private const val REVEAL_BLEED = 160f
private const val REVEALED_FROM = 0.12f
private const val REVEALED_BY = 0.4f
private const val BAR_STEPS = 24f
