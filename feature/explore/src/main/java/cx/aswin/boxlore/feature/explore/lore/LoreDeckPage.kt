package cx.aswin.boxlore.feature.explore.lore

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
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
import androidx.compose.ui.graphics.graphicsLayer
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
    val onPodcast: (LearnCuriosityCard) -> Unit,
    val onEpisode: (LearnCuriosityCard) -> Unit,
    /** They asked for more about the question, by opening it or its episode. */
    val onDetails: (LearnCuriosityCard) -> Unit,
)

/** The episode playing now: how far through it is, 0 to 1, and the minutes it has left. */
@Stable
internal class LoreListening(val played: () -> Float, val minutesLeft: () -> Long?)

/**
 * One question filling the page. Swiping up, or its button, moves on to the next; swiping down goes
 * back. Tapping the shape opens it into the cover and a hint, or straight to the episode in windows
 * that already show those beside it or are too short to.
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
        LoreTurn(scope, onCommitPoint = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }) { way, page ->
            val shown = latestDeck
            val turns = way == LoreWay.Next || (!page.closes && shown.previous != null)
            when {
                way == LoreWay.Next -> latestActions.onNext(shown.current)
                turns -> latestActions.onBack(shown.current)
                else -> opening.closeNow()
            }
            turns
        }
    }
    val palettes = rememberLorePalettes()
    val slides = rememberLoreSlides(deck)
    val stage = remember(deck, slides, turn, opening, palettes) {
        LoreDeckStage(
            deck = deck,
            turn = turn,
            opening = opening,
            current = palettes(slides.of(deck.current).look),
            next = palettes(deck.next?.let { slides.of(it).look } ?: LoreLook.Other),
            previous = deck.previous?.let { palettes(slides.of(it).look) },
        )
    }
    LoreHeaderColors(surroundings, stage::headerInk, stage::headerSoft)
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
    return remember(cards) { LoreSlides(cards.associate { it.episodeId to LoreSlide.of(it.episodeId, it.question) }) }
}

/** Which question is tapped open, and how far open it is. */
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

    suspend fun settle() = animate(amount, if (openId != null) 1f else 0f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 300f, visibilityThreshold = 0.002f)) { value, _ -> amount = value }
}

@Composable
private fun rememberLoreOpening(currentId: String): LoreOpening {
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    val opening = remember { LoreOpening(saved) }
    // A question that is no longer on screen closes, so coming back to it starts from its shape.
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
    val turn: LoreTurn,
    val opening: LoreOpening,
    val current: LorePalette,
    val next: LorePalette,
    val previous: LorePalette?,
) {
    private val id = deck.current.episodeId

    /** Dragging an opened question down closes it instead of going back. */
    private fun closing(): Boolean = turn.progressOf(id) < 0f && turn.closes

    /** How far the page has turned, either way and by swipe or button. */
    private fun turned(): Float = if (closing()) 0f else turn.progressOf(id)

    /** How far the shape itself has turned; a pressed button grows the next page over it instead. */
    fun swiped(): Float = if (growsFrom() != null) 0f else turned()

    fun grown(): Float = turned()

    fun growsFrom(): Offset? = turn.growsFrom.takeIf { turned() > 0f }

    fun open(): Float {
        val amount = opening.amountOf(id)
        return if (closing()) amount * (1f - loreEase(abs(turn.progressOf(id)).coerceAtMost(1f))) else amount
    }

    private fun target(): LorePalette = if (turned() < 0f) previous ?: current else next

    private fun mixed(amount: Float): Float = loreEase(abs(amount).coerceAtMost(1f))

    fun ground(): Color = lerp(current.ground, target().ground, mixed(swiped()))

    fun headerInk(): Color = lerp(lerp(current.ink, current.onShape, open()), target().ink, mixed(turned()))

    fun headerSoft(): Color =
        lerp(lerp(current.soft, lerp(current.shape, current.onShape, HEADER_ON_SHAPE), open()), target().soft, mixed(turned()))

    /** How visible the text and buttons of the question on screen are, and of the one coming in. */
    fun leaving(): Float = (1f - abs(swiped()) * LEAVE_RATE).coerceIn(0f, 1f)

    fun arriving(way: LoreWay): Float = when {
        turned() * way.sign <= 0f -> 0f
        // The growing shape starts plain: the next page's own buttons come once it has room for them.
        growsFrom() != null -> ((turned() - GROWN_FROM) / (GROWN_BY - GROWN_FROM)).coerceIn(0f, 1f)
        else -> ((abs(turned()) - ARRIVE_FROM) / (1f - ARRIVE_FROM)).coerceIn(0f, 1f)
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

/** One laid-out deck: what its questions, their shape and the opened page all need. */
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
    val openLayout: LoreOpenLayout = LoreOpenLayout.of(frame, scenes.current.look, textScale)

    /** Whether the question is asked to be open; [open] is how far it is on its way there. */
    val isOpen: Boolean = frame.opens && stage.opening.isOpen(card.episodeId)

    fun open(): Float = if (frame.opens) stage.open() else 0f

    fun lookOf(shown: LearnCuriosityCard, scene: LoreScene): LoreCardLook {
        val state = episodeState(shown)
        return LoreCardLook(shown, scene, state, if (state.isCurrent) listening.minutesLeft() else null, deck.after(shown)?.let(slides::of))
    }

    /** What [shown] can do; the next page grows out of its button at [button]. */
    fun actionsOf(shown: LearnCuriosityCard, button: Offset) = LoreCardActions(
        onQuestion = {
            actions.onDetails(shown)
            if (frame.opens) stage.opening.open(shown.episodeId) else actions.onEpisode(shown)
        },
        onPlay = { actions.onPlay(shown) },
        onQueue = { actions.onQueue(shown) },
        onPodcast = { actions.onPodcast(shown) },
        onEpisode = {
            actions.onDetails(shown)
            actions.onEpisode(shown)
        },
        onNext = { stage.turn.turn(LoreWay.Next, from = button) },
        onSwipeNext = { stage.turn.turn(LoreWay.Next) },
        onBack = if (deck.previous == null) null else ({ stage.turn.turn(LoreWay.Back) }),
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
    val onShape by remember(stage, frame) { derivedStateOf { frame.opens && stage.open() > 0.5f && abs(stage.grown()) < 0.5f } }
    LoreStatusBarIcons(onShape)
    BackHandler(enabled = view.isOpen) { stage.opening.close() }
    LoreTurnSize(view)

    val guard = remember(stage.turn, id) { LoreScrollGuard({ stage.turn.progressOf(id) != 0f }, stage.turn.dragState::dispatchRawDelta) }
    val scroll = LoreScrolling(rememberLoreScroll(id), guard)
    val openedScroll = LoreScrolling(rememberLoreScroll("open-$id"), guard)
    LoreDeckShape(view, scroll.state, openedScroll.state)
    LoreDeckCards(view, type, scroll)

    val opened by remember(stage, frame) { derivedStateOf { frame.opens && stage.open() > 0f } }
    if (view.isOpen || opened) {
        LoreOpened(
            look = view.lookOf(view.card, scenes.current),
            frame = frame,
            layout = view.openLayout,
            scroll = openedScroll,
            onEpisode = { actions.onEpisode(view.card) },
            modifier = Modifier.graphicsLayer { alpha = ((stage.open() - OPENED_FROM) / (1f - OPENED_FROM)).coerceIn(0f, 1f) * stage.leaving() },
        )
    }
}

/** Tells the turn how far a finger goes on this page. */
@Composable
private fun LoreTurnSize(view: LoreDeckView) {
    val page = with(LocalDensity.current) {
        LoreTurnPage(
            key = view.card.episodeId,
            span = max(view.frame.side(view.textScale), SMALLEST_SPAN).dp.toPx(),
            commit = COMMIT.dp.toPx(),
            hasBack = view.deck.previous != null || view.isOpen,
            closes = view.isOpen,
        )
    }
    view.stage.turn.update(page)
}

/** The question on screen, with those a swipe away waiting around it. */
@Composable
private fun LoreDeckCards(view: LoreDeckView, type: LoreType, scroll: LoreScrolling) {
    val (stage, scenes, frame) = Triple(view.stage, view.scenes, view.frame)
    val density = LocalDensity.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val button = remember(frame, density, mirrored) { nextButtonCentre(frame, density, mirrored) }
    val reveal = remember(scenes.next.look, frame, density) {
        with(density) { LoreReveal(scenes.next.look, (frame.actionsHeight / 2f).dp.toPx(), REVEAL_BLEED.dp.toPx()) }
    }
    LoreRevealStage(scenes.next, scenes.next.look.button(from = scenes.current.look).container, reveal, stage::growsFrom, stage::grown, Modifier.zIndex(1f))

    @Composable
    fun page(shown: LearnCuriosityCard, scene: LoreScene, scrolling: LoreScrolling, around: () -> Float, modifier: Modifier) {
        LoreCardContent(view.lookOf(shown, scene), frame, type, scrolling, view.actionsOf(shown, button), around, modifier)
    }

    @Composable
    fun waiting(shown: LearnCuriosityCard, scene: LoreScene, modifier: Modifier) =
        page(shown, scene, LoreScrolling(rememberLoreScroll(shown.episodeId), scroll.guard), { 1f }, modifier)

    val (before, after) = view.deck.previous to view.deck.next
    if (before != null && scenes.previous != null) {
        key(before.episodeId) { waiting(before, scenes.previous, Modifier.waiting { stage.arriving(LoreWay.Back) }) }
    }
    key(view.card.episodeId) {
        page(view.card, scenes.current, scroll, { (1f - view.open() * AROUND_FADE).coerceIn(0f, 1f) }, Modifier.graphicsLayer { alpha = stage.leaving() })
    }
    if (after != null) {
        key(after.episodeId) {
            waiting(after, scenes.next, Modifier.zIndex(2f).waiting { stage.arriving(LoreWay.Next) }.seenThrough(reveal, stage::growsFrom, stage::grown))
        }
    }
}

/** The page waiting next to the one on screen: loaded, but out of reach until it is turned to. */
private fun Modifier.waiting(visible: () -> Float): Modifier =
    shownWhile { visible() > 0f }.graphicsLayer { alpha = visible() }.clearAndSetSemantics { }

/** The shape, with its playback ring and swipe arrows. */
@Composable
private fun LoreDeckShape(view: LoreDeckView, scroll: ScrollState, openedScroll: ScrollState) {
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
        state = {
            val seat = with(density) {
                LoreOpenSeat(Offset((frame.width / 2f).dp.toPx(), view.openLayout.centreY.dp.toPx() - openedScroll.value), view.openLayout.side.dp.toPx())
            }
            LoreFrameState(stage.swiped(), view.open(), seat, ring.value, current.scrolledBy(scroll), scrollTop)
        },
    )
    if (inside == null) return
    val still = { stage.leaving() * (1f - view.open() * MARKS_FADE).coerceIn(0f, 1f) }
    if (isPlaying) LoreRing(current, { ring.value * still() }, view.listening.played)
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
private const val HEADER_ON_SHAPE = 0.18f
private const val LEAVE_RATE = 2.4f
private const val ARRIVE_FROM = 0.6f
private const val GROWN_FROM = 0.4f
private const val GROWN_BY = 0.75f
private const val AROUND_FADE = 2f
private const val OPENED_FROM = 0.45f
private const val MARKS_FADE = 3f
private const val REVEAL_BLEED = 160f
