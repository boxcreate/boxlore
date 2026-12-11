package cx.aswin.boxlore.campaign

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.R
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneOwnsStatusBar
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneStatusBarsPadding
import cx.aswin.boxlore.core.designsystem.theme.ExpressiveMotion
import cx.aswin.boxlore.core.designsystem.theme.LocalEffectiveDarkTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A plain page's frame: the page inside the safe area, the strips around it (status bar, cutouts,
 * gesture or navigation bar) in the page's own [color], a grabber below the status bar, and system
 * bar icons that read on it. Swiping down while the page can't scroll further up ([canScrollUp])
 * moves the whole frame with the finger; released past a quarter of the height or flung down, it
 * slides away and [onClose] runs once, otherwise it springs back. Behind it, boxlore's surface under a
 * scrim that fades as it goes. Taps, long presses and every other drag stay the page's. TalkBack gets
 * Close on the frame and on the grabber; Back closes it through the route. [isCovered] says whether
 * another screen now sits on top of the page's entry, so leaving for it keeps that screen's icons.
 */
@Composable
internal fun CampaignPageFrame(
    color: Color,
    canScrollUp: () -> Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isCovered: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val currentClose by rememberUpdatedState(onClose)
    val swipe = remember { CampaignSwipe(scope) { currentClose() } }
    val stripState = animateColorAsState(color, label = "campaign_page_strip")
    val strip by stripState
    // The icons follow the strip as it fades, flipping only when it crosses to the other side.
    val darkIcons by remember { derivedStateOf { pageWantsDarkIcons(stripState.value) } }
    val grabber by animateColorAsState(grabberColorOn(color), label = "campaign_page_grabber")
    val scrim = MaterialTheme.colorScheme.scrim
    val surface = MaterialTheme.colorScheme.surface
    val closeLabel = stringResource(R.string.campaign_page_close)
    CampaignPageSystemBars(darkIcons, isCovered)
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { swipe.height = it.height.toFloat() }
            .drawBehind {
                // Only what the moving page uncovers: boxlore's surface, dimmed less the further it goes.
                if (swipe.offset > 0f) {
                    drawRect(surface)
                    drawRect(scrim.copy(alpha = SCRIM_ALPHA * (1f - swipe.progress)))
                }
            }
            .campaignSwipeToClose(swipe, canScrollUp)
            .semantics { customActions = listOf(CustomAccessibilityAction(closeLabel) { swipe.closeNow() }) }
            .testTag(CAMPAIGN_FRAME_TAG),
    ) {
        Column(Modifier.fillMaxSize().offset { IntOffset(0, swipe.offset.roundToInt()) }.background(strip)) {
            Box(Modifier.fillMaxWidth().boxlorePaneStatusBarsPadding().height(GRABBER_BAND), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(GRABBER_WIDTH, GRABBER_HEIGHT)
                        .background(grabber, CircleShape)
                        // A custom action alone gives TalkBack nothing to land on; the grabber is that place.
                        .semantics {
                            contentDescription = closeLabel
                            onClick(closeLabel) { swipe.closeNow() }
                        }
                        .testTag(CAMPAIGN_GRABBER_TAG),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // The band above already keeps clear of the status bar and a top cutout.
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                content = content,
            )
        }
    }
}

/** Where a drag stands: still within the touch slop, a swipe that closes the page, or the page's own. */
internal enum class CampaignSwipeIntent { UNDECIDED, CLOSE, PAGE }

/**
 * A drag past [slop] closes the page only when it is mostly downward (`|dy| > 2|dx|`) and the page
 * can't scroll further up; any other drag past the slop (sideways, upward, or down while the page
 * still scrolls) stays the page's.
 */
internal fun campaignSwipeIntent(dx: Float, dy: Float, slop: Float, canScrollUp: Boolean): CampaignSwipeIntent =
    when {
        dx * dx + dy * dy <= slop * slop -> CampaignSwipeIntent.UNDECIDED
        dy > 0f && abs(dy) > 2 * abs(dx) && !canScrollUp -> CampaignSwipeIntent.CLOSE
        else -> CampaignSwipeIntent.PAGE
    }

/**
 * Whether a swipe released [offset] down a frame [height] tall, moving at [velocityY], closes: a
 * downward fling at [flingVelocity] or faster, or past [CLOSE_FRACTION] of the height unless flung
 * back up. Otherwise it springs back.
 */
internal fun campaignSwipeCloses(offset: Float, height: Float, velocityY: Float, flingVelocity: Float): Boolean =
    when {
        velocityY <= -flingVelocity -> false
        velocityY >= flingVelocity -> true
        else -> height > 0f && offset >= height * CLOSE_FRACTION
    }

/** Dark grabber and system bar icons on a light page, light ones on a dark page. */
internal fun pageWantsDarkIcons(background: Color): Boolean = background.luminance() > 0.5f

/** The grabber: black or white at 40%, whichever reads on the page colour. */
internal fun grabberColorOn(background: Color): Color =
    (if (pageWantsDarkIcons(background)) Color.Black else Color.White).copy(alpha = GRABBER_ALPHA)

/** The frame's position: where the finger holds it, the spring back, and the one close. */
internal class CampaignSwipe(private val scope: CoroutineScope, private val close: () -> Unit) {
    var offset by mutableFloatStateOf(0f)
        private set
    var height = 0f
    private var settling: Job? = null

    /** Set once the page is closing, by a swipe or by TalkBack; nothing moves or closes it again. */
    var isClosing = false
        private set

    /** How far the frame has gone, 0 at rest and 1 off the bottom. */
    val progress: Float get() = if (height > 0f) (offset / height).coerceIn(0f, 1f) else 0f

    /** A new drag takes the frame where it is now, stopping a spring-back; returns that offset. */
    fun grab(): Float {
        settling?.cancel()
        return offset
    }

    fun drag(to: Float) {
        if (isClosing) return
        settling?.cancel()
        offset = to.coerceAtLeast(0f)
    }

    fun release(velocityY: Float, flingVelocity: Float) {
        if (isClosing) return
        if (campaignSwipeCloses(offset, height, velocityY, flingVelocity)) {
            isClosing = true
            settle(height, velocityY) { close() }
        } else {
            springBack()
        }
    }

    fun springBack() {
        if (!isClosing && offset > 0f) settle(0f, 0f) {}
    }

    /** Closes at once (TalkBack's Close), unless the page is already closing. */
    fun closeNow(): Boolean {
        if (isClosing) return false
        isClosing = true
        settling?.cancel()
        close()
        return true
    }

    private fun settle(target: Float, velocity: Float, then: () -> Unit) {
        settling?.cancel()
        settling = scope.launch {
            animate(offset, target, velocity, ExpressiveMotion.SpatialLargeSpring) { value, _ -> offset = value }
            then()
        }
    }
}

/**
 * Sees every gesture before the page does (the initial pass) and takes only a swipe down
 * ([campaignSwipeIntent]): from then on its events are consumed, so the page gets a cancel and never
 * counts the drag as a tap.
 */
private fun Modifier.campaignSwipeToClose(swipe: CampaignSwipe, canScrollUp: () -> Boolean): Modifier =
    pointerInput(swipe) {
        val fling = CLOSE_FLING_VELOCITY.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (swipe.isClosing) return@awaitEachGesture
            val start = awaitCloseIntent(down, viewConfiguration.touchSlop, canScrollUp) ?: return@awaitEachGesture
            followSwipe(down.id, start, swipe, fling)
        }
    }

/** Follows [down]'s finger until its drag is decided: where it was when it became a close, or null when it stays the page's. */
private suspend fun AwaitPointerEventScope.awaitCloseIntent(down: PointerInputChange, slop: Float, canScrollUp: () -> Boolean): Offset? {
    var intent = CampaignSwipeIntent.UNDECIDED
    var change: PointerInputChange? = null
    while (intent == CampaignSwipeIntent.UNDECIDED) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        change = event.changes.firstOrNull { it.id == down.id }
        intent =
            if (change == null || !change.pressed || event.changes.size > 1) {
                CampaignSwipeIntent.PAGE
            } else {
                val moved = change.position - down.position
                campaignSwipeIntent(moved.x, moved.y, slop, canScrollUp())
            }
    }
    if (intent != CampaignSwipeIntent.CLOSE) return null
    return change?.also { it.consume() }?.position
}

/** Moves the frame with finger [id] from [start] until it lifts, then closes or springs back. */
private suspend fun AwaitPointerEventScope.followSwipe(id: PointerId, start: Offset, swipe: CampaignSwipe, fling: Float) {
    val velocity = VelocityTracker()
    val base = swipe.grab()
    var lifted = false
    try {
        while (!lifted) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == id }
            event.changes.forEach { it.consume() }
            change?.let {
                velocity.addPointerInputChange(it)
                swipe.drag(base + it.position.y - start.y)
            }
            lifted = change == null || !change.pressed
        }
        swipe.release(velocity.calculateVelocity().y, fling)
    } catch (cancelled: CancellationException) {
        swipe.springBack()
        throw cancelled
    }
}

/**
 * Dark or light status and navigation bar icons ([darkIcons]) while the page is shown; the theme's
 * status bar icons and the earlier navigation bar icons again once it closes, goes with its Activity
 * or hands the status bar to another pane. A screen opened on top ([isCovered]) sets its own as it
 * enters, and coming back sets the page's again once its entry is resumed, after that screen has
 * left and restored its own.
 */
@Composable
private fun CampaignPageSystemBars(darkIcons: Boolean, isCovered: () -> Boolean) {
    val owns = boxlorePaneOwnsStatusBar()
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    val restoreStatus by rememberUpdatedState(!LocalEffectiveDarkTheme.current)
    val ownsNow by rememberUpdatedState(owns)
    val covered by rememberUpdatedState(isCovered)
    // Read before this page sets them: what enableEdgeToEdge (or the screen below) chose.
    val restoreNavigation = remember(controller, owns) { controller.isAppearanceLightNavigationBars }
    DisposableEffect(controller, owns) {
        onDispose {
            // A screen opened on top set its own icons as it entered; restoring now would undo them.
            if (owns && (!ownsNow || !covered())) {
                controller.isAppearanceLightStatusBars = restoreStatus
                controller.isAppearanceLightNavigationBars = restoreNavigation
            }
        }
    }
    if (!owns) return
    val apply = {
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
    SideEffect { if (!covered()) apply() }
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(resumed, darkIcons) { if (resumed) apply() }
}

/** Released past this share of the height, the swipe closes the page. */
internal const val CLOSE_FRACTION = 0.25f

/** A downward fling at least this fast (per second) closes the page wherever it is released. */
private val CLOSE_FLING_VELOCITY = 1_000.dp
private const val SCRIM_ALPHA = 0.32f
private const val GRABBER_ALPHA = 0.4f
private val GRABBER_BAND = 16.dp
private val GRABBER_WIDTH = 32.dp
private val GRABBER_HEIGHT = 4.dp

internal const val CAMPAIGN_FRAME_TAG = "campaign_frame"
internal const val CAMPAIGN_GRABBER_TAG = "campaign_grabber"
