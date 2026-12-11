package cx.aswin.boxlore.campaign

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
 * slides away and [onClose] runs once as soon as it is off the bottom, otherwise it springs back.
 * Behind it, boxlore's background under a light scrim ([campaignBackdrop]); once the backdrop sits
 * under a system bar, that bar's icons suit it ([campaignBarIcons]). Taps, long presses and every
 * other drag stay the page's. TalkBack gets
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
    val grabber by animateColorAsState(grabberColorOn(color), label = "campaign_page_grabber")
    val scrim = MaterialTheme.colorScheme.scrim
    val background = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.getTop(density).toFloat()
    val navigationBar = WindowInsets.navigationBars.getBottom(density).toFloat()
    // The icons follow the strip as it fades and the backdrop as the page moves, flipping only when one crosses to the other side.
    val icons by remember(background, scrim, statusBar, navigationBar) {
        derivedStateOf {
            val backdrop = campaignBackdrop(background, scrim, swipe.offset, swipe.height) ?: background
            campaignBarIcons(swipe.offset, swipe.height, statusBar, navigationBar, pageWantsDarkIcons(stripState.value), pageWantsDarkIcons(backdrop))
        }
    }
    val closeLabel = stringResource(R.string.campaign_page_close)
    CampaignPageSystemBars(icons, isCovered)
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { swipe.height = it.height.toFloat() }
            .drawBehind { campaignBackdrop(background, scrim, swipe.offset, swipe.height)?.let { drawRect(it) } }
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

/**
 * What the moving page uncovers [offset] down a frame [height] tall: boxlore's [background] under a
 * light [scrim] that fades as the page goes. Nothing at rest, and nothing once the page is off the
 * bottom, so the screen the route closes to shows through at once.
 */
internal fun campaignBackdrop(background: Color, scrim: Color, offset: Float, height: Float): Color? =
    if (offset <= 0f || height <= 0f || offset >= height) {
        null
    } else {
        scrim.copy(alpha = SCRIM_ALPHA * (1f - offset / height)).compositeOver(background)
    }

/** Whether the status and navigation bars want dark icons. */
internal data class CampaignBarIcons(val statusDark: Boolean, val navigationDark: Boolean)

/**
 * Each bar's icons for a page [offset] down a frame [height] tall: the backdrop's ([backdropDark]) once
 * the backdrop fills the status bar ([statusBar] tall) or the page's top has reached the navigation
 * bar ([navigationBar] tall), the page's ([pageDark]) until then and again once it springs back.
 */
internal fun campaignBarIcons(
    offset: Float,
    height: Float,
    statusBar: Float,
    navigationBar: Float,
    pageDark: Boolean,
    backdropDark: Boolean,
): CampaignBarIcons {
    val moved = offset > 0f
    return CampaignBarIcons(
        statusDark = if (moved && offset >= statusBar) backdropDark else pageDark,
        navigationDark = if (moved && height > 0f && offset >= height - navigationBar) backdropDark else pageDark,
    )
}

/** Dark grabber and system bar icons on a light page, light ones on a dark page. */
internal fun pageWantsDarkIcons(background: Color): Boolean = background.luminance() > 0.5f

/** The grabber: black or white at 40%, whichever reads on the page colour. */
internal fun grabberColorOn(background: Color): Color =
    (if (pageWantsDarkIcons(background)) Color.Black else Color.White).copy(alpha = GRABBER_ALPHA)

/** The frame's position: where the finger holds it, the spring back, and the exit that ends in the one close. */
internal class CampaignSwipe(private val scope: CoroutineScope, private val close: () -> Unit) {
    var offset by mutableFloatStateOf(0f)
        private set

    /** The frame's height; state, so the bar icons follow a resize while a finger holds the page. */
    var height by mutableFloatStateOf(0f)
    private var settling: Job? = null

    /** Set once the page is closing, by a swipe or by TalkBack; nothing moves or closes it again. */
    var isClosing = false
        private set

    /** How far the frame has gone, 0 at rest and 1 off the bottom. */
    val progress: Float get() = if (height > 0f) (offset / height).coerceIn(0f, 1f) else 0f

    /** A new drag takes the frame where it is now, stopping a spring-back (never the exit); returns that offset. */
    fun grab(): Float {
        if (!isClosing) settling?.cancel()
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
            exit()
        } else {
            springBack()
        }
    }

    fun springBack() {
        if (isClosing || offset <= 0f) return
        settling?.cancel()
        settling = scope.launch { animate(offset, 0f, animationSpec = ExpressiveMotion.SpatialLargeSpring) { value, _ -> offset = value } }
    }

    /** Closes at once (TalkBack's Close), unless the page is already closing. */
    fun closeNow(): Boolean {
        if (isClosing) return false
        isClosing = true
        settling?.cancel()
        close()
        return true
    }

    /**
     * Speeds the page off the bottom, quicker the further it already is, and closes the moment it has
     * gone. A spring would ease into the edge for over a second while the page is already out of sight.
     */
    private fun exit() {
        settling?.cancel()
        val duration = (CLOSE_EXIT_MAX_MS * (1f - progress)).roundToInt().coerceIn(CLOSE_EXIT_MIN_MS, CLOSE_EXIT_MAX_MS)
        settling = scope.launch {
            animate(offset, height, animationSpec = tween(duration, easing = FastOutLinearInEasing)) { value, _ -> offset = value }
            close()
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
 * Dark or light status and navigation bar icons ([icons]) while the page is shown; the theme's
 * status bar icons and the earlier navigation bar icons again once it closes, goes with its Activity
 * or hands the status bar to another pane. A screen opened on top ([isCovered]) sets its own as it
 * enters, and coming back sets the page's again once its entry is resumed, after that screen has
 * left and restored its own.
 */
@Composable
private fun CampaignPageSystemBars(icons: CampaignBarIcons, isCovered: () -> Boolean) {
    val owns = boxlorePaneOwnsStatusBar()
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    val restoreStatus by rememberUpdatedState(!LocalEffectiveDarkTheme.current)
    val ownsNow by rememberUpdatedState(owns)
    val covered by rememberUpdatedState(isCovered)
    // Read before this page sets them: what enableEdgeToEdge (or the screen below) chose. Saved with
    // the entry, so coming back from a screen opened on top doesn't read the page's own icons instead.
    val restoreNavigation = rememberSaveable(owns) { controller.isAppearanceLightNavigationBars }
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
        controller.isAppearanceLightStatusBars = icons.statusDark
        controller.isAppearanceLightNavigationBars = icons.navigationDark
    }
    SideEffect { if (!covered()) apply() }
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(resumed, icons) { if (resumed) apply() }
}

/** Released past this share of the height, the swipe closes the page. */
internal const val CLOSE_FRACTION = 0.25f

/** A downward fling at least this fast (per second) closes the page wherever it is released. */
private val CLOSE_FLING_VELOCITY = 1_000.dp

/** The exit off the bottom takes at most this long, from where the page was released, and never less than the minimum. */
internal const val CLOSE_EXIT_MAX_MS = 250
private const val CLOSE_EXIT_MIN_MS = 120
private const val SCRIM_ALPHA = 0.08f
private const val GRABBER_ALPHA = 0.4f
private val GRABBER_BAND = 16.dp
private val GRABBER_WIDTH = 32.dp
private val GRABBER_HEIGHT = 4.dp

internal const val CAMPAIGN_FRAME_TAG = "campaign_frame"
internal const val CAMPAIGN_GRABBER_TAG = "campaign_grabber"
