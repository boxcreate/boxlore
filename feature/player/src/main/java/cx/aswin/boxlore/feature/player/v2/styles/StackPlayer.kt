package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.designsystem.theme.onPrimaryContainerGround
import cx.aswin.boxlore.feature.player.R
import cx.aswin.boxlore.feature.player.v2.logic.CardSpot
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.PlayerSwipe
import cx.aswin.boxlore.feature.player.v2.logic.STACK_HALF_PADDING
import cx.aswin.boxlore.feature.player.v2.logic.StackCard
import cx.aswin.boxlore.feature.player.v2.logic.StackFrame
import cx.aswin.boxlore.feature.player.v2.logic.stackHalfMetrics
import cx.aswin.boxlore.feature.player.v2.logic.stackPlan
import kotlin.math.abs
import kotlinx.coroutines.launch

/** What the Stack player draws on its card: the player in the card's own colours, and the row above it. */
internal class StackCardContent(val model: PlayerStyleModel, val actions: PlayerStyleActions, val scrub: PlayerScrub, val topBar: @Composable (PlayerStyleModel) -> Unit)

/**
 * Stack: the player is the top card of a pile, and the queue peeks out below it in each show's
 * colour. Opening the queue shrinks the player to the top so the pile can be scrolled and reordered.
 */
@Composable
internal fun StackPlayer(content: StackCardContent, queue: StackQueueModel, frame: StackFrame, modifier: Modifier = Modifier) {
    val model = content.model
    val heights = remember(frame.width, frame.fontScale) { StackQueueHeights(frame.row) }
    val queueHeight = heights.total(model, queue)
    val plan = remember(frame, model.upNext.size, queueHeight) { stackPlan(frame, model.upNext.size, queueHeight) }
    SideEffect { queue.onPlace(if (plan.scrolls) StackQueuePlace.Sheet else StackQueuePlace.Page) }
    if (plan.scrolls) {
        ScrollingStack(content, queue, plan.closed, plan.peeks, frame, modifier)
        return
    }
    val motion = rememberStackMotion(if (queue.open) plan.open else plan.closed, frame)
    Box(
        modifier.fillMaxSize().background(model.colors.surface)
            .stackGesture(queue)
            .scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
    ) {
        StackQueueList(model, queue, StackPile(plan.peeks, frame.row.dp, frame.bottomInset.dp), Modifier.padding(top = (motion.height.dp - STACK_CORNER).coerceAtLeast(0.dp)), heights)
        StackPlayerCard(content, motion, CARD_SHAPE, Modifier.zIndex(1f)) {
            StackHandle(content, queue)
        }
    }
}

private val CARD_SHAPE = RoundedCornerShape(bottomStart = STACK_CORNER, bottomEnd = STACK_CORNER)

internal fun mix(from: Float, to: Float, progress: Float): Float = from + (to - from) * progress

private fun mix(from: CardSpot, to: CardSpot, progress: Float) = CardSpot(mix(from.left, to.left, progress), mix(from.top, to.top, progress), mix(from.width, to.width, progress), mix(from.height, to.height, progress))

/** Moves the card on from wherever it is whenever it gets a new place; a new window lays it out at once. */
@Composable
private fun rememberStackMotion(card: StackCard, frame: StackFrame): StackMotion {
    val move = remember(frame) { StackMove(card) }
    val place by rememberUpdatedState(card)
    // Each move starts while the last one still runs, which hands on its speed and its clock. Cancelled
    // first, a card that gets a new place on every frame would stand still until the last of them.
    LaunchedEffect(move) { snapshotFlow { place }.collect { launch { move.to(it) } } }
    return move.now
}

private class StackMove(first: StackCard) {
    /** Every new place is one step further on, so a move never has to start its clock again. */
    private val steps = Animatable(1f)
    private var start by mutableFloatStateOf(0f)
    private var from by mutableStateOf(StackMotion(first))
    private var to by mutableStateOf(first)

    val now: StackMotion get() = from.towards(to, steps.value - start)

    suspend fun to(card: StackCard) {
        if (card == to) return
        val here = now
        val speed = steps.velocity * (to.height - from.height)
        val way = card.height - here.height
        from = here
        to = card
        start = steps.value
        steps.animateTo(start + 1f, spring(dampingRatio = 0.86f, stiffness = 260f), if (abs(way) < 1f) 0f else (speed / way).coerceIn(-MOST_SPEED, MOST_SPEED))
    }

    private companion object {
        const val MOST_SPEED = 12f
    }
}

/** The card as it is drawn: at rest, or somewhere on its way to another arrangement. */
internal class StackMotion private constructor(
    val height: Float,
    val cover: CardSpot,
    val title: CardSpot,
    val transport: CardSpot,
    val bar: CardSpot?,
    val barAlpha: Float,
    val titleBeside: Boolean,
    val titleAlpha: Float,
) {
    constructor(still: StackCard) : this(still.height, still.cover, still.title, still.transport, still.progress, 1f, still.titleBeside, 1f)

    /** A part the two arrangements do not share leaves in the first half of the way and comes in the second. */
    fun towards(to: StackCard, progress: Float): StackMotion {
        val leaves = (1f - progress * 2f).coerceIn(0f, 1f)
        val comes = (progress * 2f - 1f).coerceIn(0f, 1f)
        val first = progress < 0.5f
        val newBar = to.progress
        return StackMotion(
            height = mix(height, to.height, progress),
            cover = mix(cover, to.cover, progress),
            title = mix(title, to.title, progress),
            transport = mix(transport, to.transport, progress),
            bar = when {
                bar != null && newBar != null -> mix(bar, newBar, progress)
                first -> bar
                else -> newBar
            },
            barAlpha = when {
                bar != null && newBar != null -> mix(barAlpha, 1f, progress).coerceIn(0f, 1f)
                first -> barAlpha * leaves
                else -> comes
            },
            titleBeside = if (first) titleBeside else to.titleBeside,
            titleAlpha = when {
                titleBeside == to.titleBeside -> mix(titleAlpha, 1f, progress).coerceIn(0f, 1f)
                first -> titleAlpha * leaves
                else -> comes
            },
        )
    }
}

private fun Modifier.at(spot: CardSpot): Modifier = offset(spot.left.dp, spot.top.dp).size(spot.width.coerceAtLeast(0f).dp, spot.height.coerceAtLeast(0f).dp)

@Composable
internal fun StackPlayerCard(content: StackCardContent, motion: StackMotion, shape: Shape, modifier: Modifier = Modifier, foot: @Composable () -> Unit = {}) {
    val model = remember(content.model) { content.model.copy(colors = content.model.colors.onPrimaryContainerGround()) }
    val actions = content.actions
    Box(modifier.fillMaxWidth().height(motion.height.dp).background(model.colors.surface, shape)) {
        MediaDirection {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.BottomCenter)) { foot() }
                PlayerCover(model, content.scrub, Modifier.at(motion.cover), coverShape(motion.cover.width.dp))
            }
        }
        StackTitle(model, actions, motion)
        MediaDirection {
            Box(Modifier.fillMaxSize()) {
                motion.bar?.let { WaveProgressWithTimes(model, content.scrub, actions, Modifier.at(it).graphicsLayer { alpha = motion.barAlpha }) }
                StackTransport(model, actions, Modifier.at(motion.transport))
            }
        }
        content.topBar(model)
    }
}

/** The title keeps the reader's own direction, on the cover's far side when it stands beside it. */
@Composable
private fun StackTitle(model: PlayerStyleModel, actions: PlayerStyleActions, motion: StackMotion) {
    val reading = LocalLayoutDirection.current
    MediaDirection {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.at(motion.title).graphicsLayer { alpha = motion.titleAlpha }) {
                CompositionLocalProvider(LocalLayoutDirection provides reading) {
                    EpisodeHeading(model, actions, Modifier.fillMaxSize(), HeadingLook(centered = !motion.titleBeside, maxSize = if (motion.titleBeside) 20.sp else 24.sp))
                }
            }
        }
    }
}

@Composable
private fun StackTransport(model: PlayerStyleModel, actions: PlayerStyleActions, modifier: Modifier) {
    val colors = model.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolCircle(speedTool(model, actions.onSpeed), model, Modifier.weight(0.92f).fillMaxHeight(0.72f))
        SeekButton(model, forward = false, CircleShape, actions.onBack, Modifier.weight(1.05f).fillMaxHeight(0.84f))
        PlayShapeButton(model, PlayLook(PlayerShapes.Cookie9, PlayerShapes.Cookie4, colors.primary, colors.onPrimary, iconShare = 0.4f), actions.onPlayPause, Modifier.fillMaxHeight().square())
        SeekButton(model, forward = true, CircleShape, actions.onForward, Modifier.weight(1.05f).fillMaxHeight(0.84f))
        RoundIconButton(Icons.Rounded.MoreHoriz, stringResource(R.string.player_more), colors.plainButton(), actions.onMore, Modifier.weight(0.92f).fillMaxHeight(0.72f))
    }
}

/** "Up next · 8 episodes". */
@Composable
internal fun upNextLabel(count: Int): String {
    val title = stringResource(R.string.player_queue_title)
    return if (count == 0) title else title + " · " + pluralStringResource(R.plurals.player_queue_episode_count, count, count)
}

/** A single round tool: filled while it is on. */
@Composable
private fun ToolCircle(tool: PlayerTool, model: PlayerStyleModel, modifier: Modifier) {
    Row(modifier) { ToolRow(listOf(tool), model.colors, Modifier.fillMaxHeight()) }
}

/** The grip at the card's foot: a tap or an upward swipe opens the queue, and closes it again. */
@Composable
private fun StackHandle(content: StackCardContent, queue: StackQueueModel) {
    val label = stringResource(if (queue.open) R.string.player_close_queue else R.string.player_queue)
    val ink = content.model.colors.onPrimaryContainer
    val turn by animateFloatAsState(if (queue.open) 180f else 0f, spring(0.8f, 300f), label = "stackHandle")
    CappedText(1.3f) {
        Row(
            Modifier.heightIn(min = 48.dp).expressiveClickable(shape = CircleShape) { queue.onOpenChange(!queue.open) }.semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label, null)
            }.padding(start = 14.dp, end = 18.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.ExpandLess, null, Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = ink)
            Text(upNextLabel(content.model.upNext.size), color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = GoogleSansWeight.semiBold, maxLines = 1)
        }
    }
}

/** A short window: the player, then the first queue cards, on one scrolling page. The whole queue opens as a sheet. */
@Composable
private fun ScrollingStack(content: StackCardContent, queue: StackQueueModel, card: StackCard, peeks: Int, frame: StackFrame, modifier: Modifier) {
    val model = content.model
    val sheet = StackQueueModel(onOpenChange = { content.actions.onQueue() })
    Box(modifier.fillMaxSize().background(model.colors.surface).stackGesture(sheet)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("stack_page")) {
            StackPlayerCard(content, StackMotion(card), CARD_SHAPE, Modifier.zIndex(1f)) { StackHandle(content, sheet) }
            if (model.upNext.isEmpty()) EmptyStackRow(model, frame.row.dp, content.actions.onQueue)
            model.upNext.take(peeks).forEachIndexed { index, episode ->
                StackQueueRow(episode, StackRowLook(rememberQueueCardColors(episode, index, model), frame.row.dp, open = false, runsOn = index == minOf(peeks, model.upNext.size) - 1), queue.actions, Modifier.zIndex(-index.toFloat()))
            }
            Spacer(Modifier.height(frame.bottomInset.dp + 16.dp))
        }
        // The page scrolls beneath the status bar, which stays readable on the card's own colour.
        Spacer(Modifier.fillMaxWidth().height(frame.topInset.dp).background(model.colors.onPrimaryContainerGround().surface))
    }
}

/** Up opens the queue and down closes it, before a downward drag may close the player itself. */
@Composable
private fun Modifier.stackGesture(queue: StackQueueModel): Modifier {
    val current by rememberUpdatedState(queue)
    val density = LocalDensity.current
    val gesture = remember(density) { StackGesture(with(density) { 48.dp.toPx() }, with(density) { 125.dp.toPx() }) { current } }
    return nestedScroll(gesture).pointerInput(gesture) {
        awaitPointerEventScope { while (true) gesture.touched(awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) }
    }
}

/**
 * One swipe does one thing: after it has moved the queue, the rest of it is used up here until the
 * finger lifts. The list lets go of a finger that is still down when the queue closes, and the page
 * picks it up as if it were a new swipe, so the finger itself says when the swipe is over.
 */
private class StackGesture(threshold: Float, private val flick: Float, private val queue: () -> StackQueueModel) : NestedScrollConnection {
    private val up = PlayerSwipe(threshold)
    private val down = PlayerSwipe(threshold, upward = false)
    private var touching = false
    private var used = false

    fun touched(now: Boolean) {
        if (now && !touching) reset()
        touching = now
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val open = queue().open
        if (!used && (if (open) down else up).drag(consumed.y, available.y)) turn(open)
        return if (used) Offset(0f, available.y) else Offset(0f, if (open) available.y.coerceAtLeast(0f) else 0f)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val open = queue().open
        if (!used && !touching && (if (open) down else up).flick(available.y, flick)) turn(open)
        val held = used || (open && available.y > 0f && down.isActive)
        if (!touching) reset()
        return if (held) available else Velocity.Zero
    }

    private fun turn(open: Boolean) {
        used = true
        queue().onOpenChange(!open)
    }

    private fun reset() {
        up.reset()
        down.reset()
        used = false
    }
}

/** The card's top or bottom half, for the two sides of a fold. */
@Composable
internal fun StackHalf(content: StackCardContent, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val model = remember(content.model) { content.model.copy(colors = content.model.colors.onPrimaryContainerGround()) }
    val metrics = remember(space, section) { stackHalfMetrics(space, section) }
    Column(
        Modifier.fillMaxWidth().background(model.colors.surface, RoundedCornerShape(STACK_CORNER)).padding(STACK_HALF_PADDING.dp),
        Arrangement.spacedBy(metrics.gap.dp),
        Alignment.CenterHorizontally,
    ) {
        if (section == PlayerStyleSection.Heading) {
            PlayerCover(model, content.scrub, Modifier.size(metrics.first.dp), coverShape(metrics.first.dp))
            EpisodeHeading(model, content.actions, Modifier.fillMaxWidth().height(metrics.second.dp))
        } else {
            WaveProgressWithTimes(model, content.scrub, content.actions, Modifier.height(metrics.first.dp).padding(horizontal = 4.dp))
            StackTransport(model, content.actions, Modifier.fillMaxWidth().height(metrics.second.dp))
        }
    }
}
