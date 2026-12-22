package cx.aswin.boxlore.core.designsystem.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * Pages inside one screen, such as Settings, that slide like the app's own. Back opens [backTo] with
 * [onBack], under the finger when it is a swipe; null leaves Back to the app. A page keeps its saved state,
 * such as its scroll position, while pages opened from it show, and loses it once Back leaves it.
 * [move] is never asked about a page and itself. [key] names a page in saved state.
 */
@Composable
fun <T : Any> SlidingPages(
    page: T,
    backTo: T?,
    onBack: () -> Unit,
    move: (from: T, to: T) -> PageMove,
    modifier: Modifier = Modifier,
    key: (T) -> String = { it.toString() },
    content: @Composable (T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pages = remember { SeekableTransitionState(page) }
    val transition = rememberTransition(pages, label = "slidingPages")
    val saved = rememberSaveableStateHolder()
    val order = remember { mutableMapOf<T, Float>() }
    var swipe by remember { mutableStateOf(PageSwipe.NONE) }
    val target by rememberUpdatedState(backTo)
    // The page coming back after a cancelled swipe, until something newer moves the pages.
    val returning = remember { mutableStateOf<Job?>(null) }

    PredictiveBackHandler(enabled = backTo != null) { events ->
        try {
            returning.value?.cancelAndJoin()
            events.collect { event ->
                swipe = PageSwipe.HELD
                target?.let { pages.seekTo(event.progress.coerceIn(0f, 1f), it) }
            }
            if (swipe == PageSwipe.HELD) swipe = PageSwipe.LET_GO
            onBack()
        } catch (_: CancellationException) {
            returning.value = scope.launch {
                animate(pages.fraction, 0f, animationSpec = PageSlide.settleSpec()) { value, _ -> launch { pages.seekTo(value) } }
                pages.snapTo(pages.currentState)
                swipe = PageSwipe.NONE
            }
        }
    }
    LaunchedEffect(page, swipe == PageSwipe.LET_GO) {
        returning.value?.takeIf { it.isActive }?.let {
            it.cancelAndJoin()
            swipe = PageSwipe.NONE
        }
        pages.animateTo(page)
        if (swipe == PageSwipe.LET_GO) swipe = PageSwipe.NONE
    }

    transition.AnimatedContent(
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            val from = order.getOrPut(initialState) { 0f }
            val onTop = initialState == targetState || move(initialState, targetState) != PageMove.BACK
            order[targetState] = if (onTop) from + 1f else from - 1f
            ContentTransform(EnterTransition.None, ExitTransition.KeepUntilTransitionsFinished, order.getValue(targetState), sizeTransform = null)
        },
    ) { shown ->
        val from = transition.currentState
        val to = transition.targetState
        val now = if (from == to) PageMove.IN_PLACE else move(from, to)
        SlidingPage(now, swipe) {
            saved.SaveableStateProvider(key(shown)) { content(shown) }
        }
        // A page Back left starts afresh the next time it opens.
        val left = remember { booleanArrayOf(false) }
        SideEffect { if (from != to) left[0] = shown == from && now == PageMove.BACK }
        DisposableEffect(shown) {
            onDispose {
                order.remove(shown)
                if (left[0]) saved.removeState(key(shown))
            }
        }
    }
}

/** A page that opens over a screen which stays beneath it; see [rememberPageOverlay]. */
@Stable
class PageOverlayState<T : Any> internal constructor(initial: T?) {
    /** 0 while the page covers the screen, 1 once it is away. */
    internal val place = Animatable(if (initial == null) 1f else 0f)
    internal var open by mutableStateOf(initial != null)

    /** The page showing: the open one, or the one still sliding away. */
    var page by mutableStateOf(initial)
        internal set

    /** Nothing of the screen beneath shows, so it may leave composition. */
    val covers: Boolean by derivedStateOf { open && page != null && place.value == 0f }

    /** Slides the screen beneath with the page over it. */
    fun beneath(): Modifier = Modifier.pageSlide { PageSlide.beneath(place.value) }
}

/** The [PageOverlayState] that slides [target] in over the screen, and away again once it is null. */
@Composable
fun <T : Any> rememberPageOverlay(target: T?): PageOverlayState<T> {
    val state = remember { PageOverlayState(target) }
    SideEffect {
        state.open = target != null
        if (target != null) state.page = target
    }
    LaunchedEffect(target == null) {
        if (target != null) {
            state.place.animateTo(0f, PageSlide.spec())
        } else if (state.page != null) {
            // From under a finger that let go part way, only the rest is left to do.
            state.place.animateTo(1f, if (state.place.value > 0f) PageSlide.settleSpec() else PageSlide.spec())
            state.page = null
        }
    }
    return state
}

/**
 * Draws [state]'s page over the screen, or where [modifier] puts it when it is [besideScreen]. A non-null
 * [onBack] closes it on Back, under the finger when that is a swipe.
 */
@Composable
fun <T : Any> PageOverlay(state: PageOverlayState<T>, onBack: (() -> Unit)?, modifier: Modifier = Modifier, besideScreen: Boolean = false, content: @Composable (T) -> Unit) {
    val page = state.page ?: return
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled = onBack != null && state.open) { events ->
        try {
            events.collect { state.place.snapTo(it.progress.coerceIn(0f, 1f)) }
            close?.invoke()
        } catch (_: CancellationException) {
            scope.launch { state.place.animateTo(0f, PageSlide.settleSpec()) }
        }
    }
    Box(
        modifier.fillMaxSize()
            .pageSlide { if (besideScreen) 0f else state.place.value }
            // A page on its way out can't be tapped or read out.
            .then(if (state.open) Modifier else Modifier.clearAndSetSemantics {}.ignoreTouch()),
    ) { content(page) }
}

private fun Modifier.ignoreTouch(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}
