package cx.aswin.boxlore.feature.player.v2.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.boxloreHorizontalSafePadding
import cx.aswin.boxlore.core.designsystem.layout.boxloreIsShortPane
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneBottomInset
import cx.aswin.boxlore.core.designsystem.layout.boxlorePaneTopInset
import cx.aswin.boxlore.core.designsystem.layout.boxloreVisibleWindowSize
import cx.aswin.boxlore.core.designsystem.theme.onStrongGround
import cx.aswin.boxlore.feature.player.LocalTranscriptLook
import cx.aswin.boxlore.feature.player.TranscriptLook
import cx.aswin.boxlore.feature.player.v2.FullPlayerUiState
import cx.aswin.boxlore.feature.player.v2.logic.PLAYER_STYLE_MAX_WIDTH
import cx.aswin.boxlore.feature.player.v2.logic.PlayerLook
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSection
import cx.aswin.boxlore.feature.player.v2.logic.PlayerStyleSpace
import cx.aswin.boxlore.feature.player.v2.logic.PlayerSwipe
import cx.aswin.boxlore.feature.player.v2.logic.StackFrame
import cx.aswin.boxlore.feature.player.v2.logic.stackLoneCard
import cx.aswin.boxlore.feature.player.v2.logic.usesSidewaysPhoneColumns

/** One expressive player: its look, what it shows and what its taps do. */
internal data class PlayerStyleBindings(
    val look: PlayerLook,
    val model: PlayerStyleModel,
    val actions: PlayerStyleActions,
    val top: PlayerStyleTop = PlayerStyleTop(),
    val queue: StackQueueModel = StackQueueModel(),
    /** Settings shows the wheel as if a finger held it at this moment. */
    val heldAtMs: Long? = null,
) {
    /** The colours of the page itself: Headline paints it in the cover's strong colour. */
    val page: PlayerStyleModel = if (look == PlayerLook.HEADLINE) model.copy(colors = model.colors.onStrongGround(model.isDark)) else model
}

/** The page's side margin; Headline keeps its own, since its wave runs to the edge. */
private fun PlayerLook.edge(): Dp = when (this) {
    PlayerLook.SHAPES -> 16.dp
    PlayerLook.STAGE, PlayerLook.WHEEL -> 20.dp
    PlayerLook.HEADLINE, PlayerLook.STACK -> 0.dp
}

private const val HEADLINE_EDGE = 24

/** Draws [section] of a look in the [space] it has. */
@Composable
private fun PlayerStyleBody(style: PlayerStyleBindings, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val model = style.page
    when (style.look) {
        PlayerLook.SHAPES -> ShapeBoardPlayer(model, style.actions, scrub, space, section)
        PlayerLook.STAGE -> StagePlayer(model, style.actions, scrub, space, section)
        PlayerLook.WHEEL -> WheelPlayer(model, style.actions, scrub, space, section)
        PlayerLook.HEADLINE -> HeadlinePlayer(model, style.actions, scrub, space, section, HEADLINE_EDGE)
        PlayerLook.STACK -> StackPiece(style, scrub, space, section)
    }
}

/** The insets a phone player keeps clear of; Settings' previews have none. */
internal data class PlayerStyleInsets(val top: Dp, val bottom: Dp)

/**
 * An expressive player filling a phone, upright or on its side. The sheet around it runs past the
 * screen's foot while it moves, so everything is laid out in the part that is on screen.
 */
@Composable
internal fun PhonePlayerStyle(style: PlayerStyleBindings, sheet: NestedScrollConnection, modifier: Modifier = Modifier, below: @Composable () -> Unit = {}) {
    val visible = boxloreVisibleWindowSize()
    val insets = PlayerStyleInsets(boxlorePaneTopInset(), boxlorePaneBottomInset())
    val sideways = usesSidewaysPhoneColumns(visible.width.value, visible.height.value, LocalBoxloreWindowLayout.current.usesTabletLayout, boxloreIsShortPane())
    PlayerStyleFrame(style, insets, modifier.heightIn(max = if (visible.height > 0.dp) visible.height else Dp.Infinity).nestedScroll(sheet), sideways, below)
}

/** The player itself, in exactly the space [modifier] gives it. */
@Composable
internal fun PlayerStyleFrame(style: PlayerStyleBindings, insets: PlayerStyleInsets, modifier: Modifier = Modifier, sideways: Boolean = false, below: @Composable () -> Unit = {}) {
    val scrub = rememberPlayerScrub(style.model)
    if (style.heldAtMs != null) LaunchedEffect(scrub, style.heldAtMs) { scrub.preview(style.heldAtMs) }
    val colors = style.page.colors
    // Kept above the upright and sideways layouts, so turning the phone keeps the place in both lists.
    val queueList = rememberLazyListState()
    val transcriptList = key(style.model.episode.id) { rememberLazyListState() }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalTranscriptLook provides TranscriptLook(listState = transcriptList)) {
            Box(modifier.fillMaxSize().background(colors.surface).testTag("player_style_${style.look.name.lowercase()}")) {
                when {
                    sideways -> SidewaysPlayer(style, scrub, insets, queueList)
                    style.look == PlayerLook.STACK -> UprightStack(style, scrub, insets, queueList)
                    else -> UprightPlayer(style, scrub, insets, below)
                }
            }
        }
    }
}

@Composable
private fun UprightPlayer(style: PlayerStyleBindings, scrub: PlayerScrub, insets: PlayerStyleInsets, below: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom).boxloreHorizontalSafePadding()) {
        PlayerStyleTopBar(style.top, style.page.colors)
        BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(rememberQueueGesture(style.top.isExpanded, style.actions.onQueue))) {
            val pageHeight = maxHeight
            val space = pageSpace(style, maxWidth - style.look.edge() * 2, pageHeight - PAGE_FOOT)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("player_style_page"), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.heightIn(min = pageHeight).padding(bottom = PAGE_FOOT), contentAlignment = Alignment.Center) {
                    Box(Modifier.widthIn(max = space.width.dp)) { PlayerStyleBody(style, scrub, space, PlayerStyleSection.Full) }
                }
                Box(Modifier.widthIn(max = space.width.dp).padding(horizontal = if (style.look == PlayerLook.HEADLINE) HEADLINE_EDGE.dp else 0.dp)) { below() }
            }
        }
    }
}

private val PAGE_FOOT = 12.dp

/**
 * The space a page may fill. Its parts round to whole pixels, so a few are kept back: a page one pixel
 * too tall would scroll, and swallow the swipes that open the queue and minimize the player.
 */
@Composable
private fun pageSpace(style: PlayerStyleBindings, width: Dp, height: Dp): PlayerStyleSpace {
    val density = LocalDensity.current
    val kept = with(density) { ROUNDING_PIXELS.toDp() }
    return PlayerStyleSpace(width.value.coerceIn(0f, PLAYER_STYLE_MAX_WIDTH), (height - kept).value, density.fontScale, showsUpNext = !style.model.hasSupportPanel)
}

private const val ROUNDING_PIXELS = 6

@Composable
private fun UprightStack(style: PlayerStyleBindings, scrub: PlayerScrub, insets: PlayerStyleInsets, queueList: LazyListState) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize().boxloreHorizontalSafePadding()) {
        val frame = StackFrame(maxWidth.value, maxHeight.value, insets.top.value, insets.bottom.value, fontScale)
        val content = StackCardContent(style.model, style.actions, scrub) { model -> PlayerStyleTopBar(style.top, model.colors, Modifier.padding(top = insets.top)) }
        StackPlayer(content, style.queue, frame, queueList)
    }
}

/** On its side the phone shows the cover and title on one half and the controls on the other. */
@Composable
private fun SidewaysPlayer(style: PlayerStyleBindings, scrub: PlayerScrub, insets: PlayerStyleInsets, queueList: LazyListState) {
    val stack = style.look == PlayerLook.STACK
    if (stack) SideEffect { style.queue.onPlace(StackQueuePlace.Beside) }
    val swipe = if (stack) Modifier else Modifier.nestedScroll(rememberQueueGesture(style.top.isExpanded, style.actions.onQueue))
    Column(Modifier.fillMaxSize().padding(top = insets.top, bottom = if (stack) 0.dp else insets.bottom).boxloreHorizontalSafePadding()) {
        PlayerStyleTopBar(style.top, style.page.colors)
        BoxWithConstraints(swipe.fillMaxSize().padding(horizontal = 16.dp)) {
            val column = ((maxWidth - SIDEWAYS_GAP) / 2).coerceAtMost(PLAYER_STYLE_MAX_WIDTH.dp)
            val height = maxHeight - (if (stack) insets.bottom else 0.dp) - 8.dp
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(SIDEWAYS_GAP, Alignment.CenterHorizontally)) {
                val space = pageSpace(style, column, height)
                SidewaysColumn(column, "player_style_start") { PlayerStyleBody(style, scrub, space, if (stack) PlayerStyleSection.Full else PlayerStyleSection.Heading) }
                if (stack) {
                    // The queue is simply always open beside the player.
                    val row = StackFrame(0f, 0f, 0f, 0f, LocalDensity.current.fontScale).row
                    StackQueueList(style.model, style.queue.copy(open = true), StackPile(peeks = 0, row.dp, insets.bottom, beside = true), Modifier.widthIn(max = column), queueList)
                } else {
                    SidewaysColumn(column, "player_style_end") { PlayerStyleBody(style, scrub, space, PlayerStyleSection.Transport) }
                }
            }
        }
    }
}

private val SIDEWAYS_GAP = 24.dp

@Composable
private fun SidewaysColumn(width: Dp, tag: String, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = width).fillMaxHeight()) {
        Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(bottom = 8.dp).testTag(tag), contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * One region of a tablet or foldable's player. [height] is the room planned for it; the page grows
 * past that only when its least sizes need more, and then scrolls ([scrolls]) or pushes what follows.
 */
@Composable
internal fun TabletPlayerStyle(style: PlayerStyleBindings, sheet: NestedScrollConnection, section: PlayerStyleSection, height: Dp, scrolls: Boolean) {
    val scrub = rememberPlayerScrub(style.model)
    MaterialTheme(colorScheme = style.page.colors) {
        BoxWithConstraints(Modifier.fillMaxWidth().nestedScroll(sheet), contentAlignment = Alignment.Center) {
            val edge = if (style.look == PlayerLook.HEADLINE) 0.dp else 20.dp
            val space = pageSpace(style, maxWidth - edge * 2, height - TABLET_MARGIN * 2)
            val frame = if (scrolls) Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height) else Modifier.fillMaxWidth()
            Box(frame.padding(vertical = TABLET_MARGIN), contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(max = space.width.dp)) { PlayerStyleBody(style, scrub, space, section) }
            }
        }
    }
}

private val TABLET_MARGIN = 8.dp

/** The Stack player's card on its own, or half of it beside a fold. */
@Composable
private fun StackPiece(style: PlayerStyleBindings, scrub: PlayerScrub, space: PlayerStyleSpace, section: PlayerStyleSection) {
    val content = StackCardContent(style.model, style.actions, scrub) {}
    if (section == PlayerStyleSection.Full) {
        val card = remember(space) { stackLoneCard(space.width, space.height, LONE_CARD_TOP, space.textScale) }
        StackPlayerCard(content, StackMotion(card), RoundedCornerShape(STACK_CORNER))
    } else {
        StackHalf(content, space, section)
    }
}

private const val LONE_CARD_TOP = 20f

/** An upward swipe on the page opens the queue, as it does on many players. */
@Composable
internal fun rememberQueueGesture(expanded: Boolean, onOpen: () -> Unit): NestedScrollConnection {
    val open by rememberUpdatedState(onOpen)
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    return remember(expanded, threshold) {
        val swipe = PlayerSwipe(threshold)
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (expanded && source == NestedScrollSource.UserInput && swipe.drag(consumed.y, available.y)) open()
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                swipe.reset()
                return Velocity.Zero
            }
        }
    }
}

/** Keeps what is open in the place [look] has for it, whichever window the player finds itself in. */
@Composable
internal fun FoldedSurfaceEffect(look: PlayerLook, ui: FullPlayerUiState) {
    LaunchedEffect(look, ui.showInlineTranscript, ui.showQueueSheet, ui.stackQueueOpen, ui.stackQueuePlace) { ui.settleSurfaces(look) }
}
