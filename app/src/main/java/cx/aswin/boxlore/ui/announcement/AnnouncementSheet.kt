package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialog
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
import cx.aswin.boxlore.core.designsystem.components.boxloreSheetIsCentered
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.ui.NativeDialogSystemBars

/**
 * Draws an announcement: a bottom sheet on phones (a bounded centred panel on wide tablets and
 * half-open foldables, through the shared sheet host), or the whole screen for `fullscreen` ones.
 * Both use the same parts: a coloured header with the type's shape or Echo, a label on its edge,
 * centred words, steps, and full-width buttons. Every presentation keeps a close icon in its top
 * end corner as well as the type's own close button. A message with a picture shows the picture
 * whole instead of the header art ([AnnouncementPicture]), with its label and close icon in a row
 * above it, so nothing covers the picture whatever the scroll. Both size the header art or picture
 * from the room their own panel has, not the window, so the title and the start of the body show
 * in short panels too, above buttons that stay in reach ([announcementFit]). The close icon and Got
 * it end the message ([dismiss]); Not now, swiping the sheet away and Back set it aside for later
 * ([setAside]); a tap outside never closes a message, so a stray tap doesn't lose it. [bodyScroll]
 * is the caller's, so the words keep their place when the window changes size. A picture that
 * fails to load gives way to the type's art for as long as the message shows, whatever the window
 * does.
 */
@Composable
@Suppress("LongParameterList") // The dialog's announcement, presentation, buttons, scroll and callbacks.
internal fun AnnouncementHost(
    announcement: Announcement,
    fullscreen: Boolean,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    setAside: () -> Unit,
    act: (String) -> Unit,
) {
    var imageFailed by remember(announcement) { mutableStateOf(false) }
    val parts = remember(announcement, imageFailed) { AnnouncementParts.of(announcement, imageFailed) { imageFailed = true } }
    if (fullscreen) {
        AnnouncementFullScreenHost(parts, actions, bodyScroll, AnnouncementClosing(dismiss, setAside), act)
    } else {
        AnnouncementSheetHost(parts, actions, bodyScroll, AnnouncementClosing(dismiss, setAside), act)
    }
}

/** The two ways past a message: [done] ends it (the close icon, Got it); [later] sets it aside (Not now, Back, a swipe). */
internal data class AnnouncementClosing(val done: () -> Unit, val later: () -> Unit)

/** What the sheet draws for one announcement, worked out once. */
internal data class AnnouncementParts(
    val announcement: Announcement,
    val kind: AnnouncementKind,
    val label: String?,
    val sections: List<AnnouncementBodySection>,
    val longBody: Boolean,
    /** The picture to show in the header: an https link that has not failed to load, else null. */
    val imageUrl: String?,
    val onImageError: () -> Unit,
) {
    companion object {
        /** A poll ([Announcement.poll]) always draws the poll type, labelled [pollLabel]. */
        fun of(announcement: Announcement, imageFailed: Boolean = false, pollLabel: String? = null, onImageError: () -> Unit = {}) = AnnouncementParts(
            announcement = announcement,
            kind = if (announcement.poll != null) AnnouncementKind.POLL else announcementKind(announcement.style, announcement.category),
            label = if (announcement.poll != null) pollLabel else announcementLabel(announcement.category),
            sections = announcementBodySections(announcement.body),
            longBody = announcementBodyIsLong(announcement.body),
            imageUrl = announcementImageUrl(announcement.imageUrl).takeUnless { imageFailed },
            onImageError = onImageError,
        )
    }
}

@Composable
private fun AnnouncementSheetHost(
    parts: AnnouncementParts,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    closing: AnnouncementClosing,
    act: (String) -> Unit,
) {
    AnnouncementSheetFrame(parts, bodyScroll, closing.done, setAside = closing.later, buttonRow = actions.isNotEmpty(), words = { AnnouncementWords(parts) }) { modifier, compact ->
        AnnouncementButtons(parts.kind, actions, closing, act, modifier, compact)
    }
}

/**
 * The message sheet every in-app message shares: the header and [words] scroll above the [buttons],
 * which always stay in reach, and a close icon stays in the top end corner. The header art and
 * buttons fit the panel's own room ([announcementFit]): in a short panel [buttons] is asked for one
 * compact row, which only counts as shorter when [buttonRow] says it has one. The close icon goes
 * through [dismiss], swiping it away and Back through [setAside]; a tap outside leaves it open.
 * With [allWordsInView], all of [words] counts when the header is sized, not just their start.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // The sheet's parts, scroll, two ways to close, two fit hints and two slots.
internal fun AnnouncementSheetFrame(
    parts: AnnouncementParts,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    setAside: () -> Unit = dismiss,
    buttonRow: Boolean = false,
    allWordsInView: Boolean = false,
    words: @Composable () -> Unit,
    buttons: @Composable (modifier: Modifier, compact: Boolean) -> Unit,
) {
    val sheetColor = MaterialTheme.colorScheme.surfaceContainerLow
    val windowHeight = LocalBoxloreWindowLayout.current.heightDp.dp
    val picture = parts.imageUrl != null
    val centered = boxloreSheetIsCentered()
    val wordsRoom = if (allWordsInView) Dp.Infinity else announcementWordsRoom()
    val fittedButtons: @Composable (Boolean) -> Unit = { short -> buttons(Modifier.padding(top = if (short) 8.dp else 20.dp), short) }
    BoxloreModalBottomSheet(
        onDismissRequest = setAside,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = ANNOUNCEMENT_SHEET_MAX_WIDTH,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = sheetColor,
        dragHandle = { AnnouncementDragHandle() },
        // The sheet stays below the status bar ([belowTopInset]), so its content never needs padding for it.
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        // Back and a swipe down still close it; a tap on the dimmed screen doesn't.
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = false),
    ) {
        // The centred panel already sits inside the system bars.
        val belowBar = if (centered) Modifier else Modifier.belowTopInset(WindowInsets.safeDrawing)
        AnnouncementPanel(belowBar.fillMaxWidth(), SHEET_EDGE, buttonRow, words, fittedButtons) { maxHeight, heights ->
            // This panel's own room, not the window's: a half-open fold, the system bars and the buttons have taken theirs.
            val room = heights.room(maxHeight - SHEET_BOTTOM, wordsRoom)
            val base = announcementArtBase(parts.kind)
            val fit = announcementFit(room, art = base, minArt = base * ANNOUNCEMENT_HEADER_MIN_SCALE, picture)
            val short = fit.compactButtons
            Column(Modifier.fillMaxWidth().padding(start = SHEET_EDGE, end = SHEET_EDGE, bottom = if (short) SHORT_BOTTOM else SHEET_BOTTOM)) {
                if (fit.art == null) AnnouncementPictureBar(parts, dismiss, sheetColor)
                // The header and words scroll above the buttons, which always stay in reach.
                Column(Modifier.weight(1f, fill = false).verticalScroll(bodyScroll)) {
                    val pictureRoom = announcementPictureRoom(room, fit, windowHeight)
                    if (picture && !fit.pictureAfterWords) AnnouncementPicture(parts, pictureRoom)
                    fit.art?.let { AnnouncementHeader(parts, AnnouncementHeaderMetrics(it, scale = it / base), ringColor = sheetColor) }
                    words()
                    if (picture && fit.pictureAfterWords) AnnouncementPicture(parts, pictureRoom, Modifier.padding(top = 20.dp))
                }
                fittedButtons(short)
            }
            if (fit.art != null) {
                AnnouncementCloseButton(
                    dismiss,
                    sheetColor,
                    Modifier.align(Alignment.TopEnd).padding(top = ANNOUNCEMENT_CLOSE_INSET, end = SHEET_EDGE + ANNOUNCEMENT_CLOSE_INSET),
                )
            }
        }
    }
}

@Composable
private fun AnnouncementFullScreenHost(
    parts: AnnouncementParts,
    actions: List<AnnouncementAction>,
    bodyScroll: ScrollState,
    closing: AnnouncementClosing,
    act: (String) -> Unit,
) {
    val dismiss = closing.done
    val surface = MaterialTheme.colorScheme.surface
    // On tablets the dialog's panel already sits below the system bars.
    val inTabletPanel = LocalBoxloreWindowLayout.current.usesTabletLayout
    val wordsRoom = announcementWordsRoom()
    BoxloreDialog(
        // Back sets it aside, as Not now does.
        onDismissRequest = closing.later,
        // On tablets it is a panel over the dimmed app; a tap there leaves it open.
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        maxWidth = 640.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
    ) {
        NativeDialogSystemBars(surface, dimmed = false)
        // Read in here: the insets belong to the dialog's own window.
        val sides = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        // The words, steps and buttons share one 24dp edge.
        val words: @Composable () -> Unit = { AnnouncementWords(parts, sides.padding(horizontal = FULL_SCREEN_EDGE)) }
        val buttonInsets = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        val buttons: @Composable (Boolean) -> Unit = { short ->
            val padding = Modifier.padding(start = FULL_SCREEN_EDGE, end = FULL_SCREEN_EDGE, top = if (short) 8.dp else 16.dp, bottom = if (short) SHORT_BOTTOM else 28.dp)
            AnnouncementButtons(parts.kind, actions, closing, act, buttonInsets.then(padding), short)
        }
        AnnouncementPanel(Modifier.fillMaxSize().background(surface), edge = 0.dp, buttonRow = actions.isNotEmpty(), words, buttons) { panelHeight, heights ->
            // On phones the header runs up under the status bar; its art and everything else stay clear of the bars.
            val topInset = if (inTabletPanel) 0.dp else WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val room = heights.room(panelHeight - topInset, wordsRoom)
            val picture = parts.imageUrl != null
            val fit = announcementFit(room, announcementFullScreenArt(panelHeight), announcementArtBase(parts.kind) * ANNOUNCEMENT_HEADER_MIN_SCALE, picture, FULL_SCREEN_LABEL_GAP)
            Column(Modifier.fillMaxSize()) {
                // A picture, or words with no room for the art, start below the status bar under a row with the label and close icon.
                if (fit.art == null) {
                    AnnouncementPictureBar(parts, dismiss, surface, sides.padding(top = topInset + FULL_SCREEN_LABEL_GAP, start = FULL_SCREEN_EDGE, end = ANNOUNCEMENT_CLOSE_INSET))
                }
                Column(Modifier.weight(1f).verticalScroll(bodyScroll)) {
                    val pictureRoom = announcementPictureRoom(room, fit, panelHeight, FULL_SCREEN_LABEL_GAP)
                    if (picture && !fit.pictureAfterWords) AnnouncementPicture(parts, pictureRoom, sides.padding(horizontal = FULL_SCREEN_EDGE))
                    fit.art?.let { AnnouncementHeader(parts, announcementFullScreenHeader(parts.kind, it, topInset), ringColor = surface) }
                    words()
                    if (picture && fit.pictureAfterWords) AnnouncementPicture(parts, pictureRoom, sides.padding(start = FULL_SCREEN_EDGE, end = FULL_SCREEN_EDGE, top = 20.dp))
                }
                buttons(fit.compactButtons)
            }
            // Below the status bar on a phone, like the header's art.
            if (fit.art != null) {
                AnnouncementCloseButton(
                    dismiss,
                    surface,
                    Modifier.align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(top = topInset + ANNOUNCEMENT_CLOSE_INSET, end = ANNOUNCEMENT_CLOSE_INSET),
                )
            }
        }
    }
}

/**
 * Keeps a sheet's content no taller than what fits below the top [insets], wherever the sheet is.
 * Material's own padding for them follows the sheet's position instead, and the position follows the
 * content's height: a message whose layout depends on its room would then change both on every frame
 * and never settle, moving the sheet under a finger that is holding still.
 */
private fun Modifier.belowTopInset(insets: WindowInsets): Modifier = layout { measurable, constraints ->
    val tallest = if (constraints.hasBoundedHeight) (constraints.maxHeight - insets.getTop(this)).coerceAtLeast(constraints.minHeight) else constraints.maxHeight
    val content = measurable.measure(constraints.copy(maxHeight = tallest))
    layout(content.width, content.height) { content.place(0, 0) }
}

/** The heights a message's words and buttons need in its panel, the buttons stacked and in one row. */
private data class AnnouncementHeights(val words: Dp, val stackedButtons: Dp, val rowButtons: Dp) {
    /** The room in a panel [height] tall, where the words need their own height up to [wordsRoom]. */
    fun room(height: Dp, wordsRoom: Dp) = AnnouncementRoom(height, stackedButtons, rowButtons, minOf(words, wordsRoom))
}

/** What [AnnouncementPanel] composes: the parts it measures, then the message itself. */
private enum class AnnouncementPanelSlot { Words, StackedButtons, RowButtons, Message }

/**
 * The panel a message is drawn in. [content] gets the panel's height and the heights the [words] and
 * [buttons] need, [edge] in from each side, before any of it is laid out, so a message has its final
 * height from its first frame: a height corrected a frame later would move a sheet that is already
 * sliding in. The heights come from copies that are measured but never placed, so they can't be seen,
 * heard or touched. With [buttonRow] false the buttons' row is drawn like their stack.
 */
@Composable
@Suppress("LongParameterList") // The panel's size, side edge, button hint and the three parts it lays out.
private fun AnnouncementPanel(
    modifier: Modifier,
    edge: Dp,
    buttonRow: Boolean,
    words: @Composable () -> Unit,
    buttons: @Composable (compact: Boolean) -> Unit,
    content: @Composable BoxScope.(height: Dp, heights: AnnouncementHeights) -> Unit,
) {
    SubcomposeLayout(modifier.testTag(ANNOUNCEMENT_PANEL_TAG)) { constraints ->
        val inside = Constraints(maxWidth = (constraints.maxWidth - 2 * edge.roundToPx()).coerceAtLeast(0))

        fun heightOf(slot: AnnouncementPanelSlot, part: @Composable () -> Unit): Dp =
            subcompose(slot) { Column(Modifier.clearAndSetSemantics {}) { part() } }.single().measure(inside).height.toDp()

        val stacked = heightOf(AnnouncementPanelSlot.StackedButtons) { buttons(false) }
        val heights = AnnouncementHeights(
            words = heightOf(AnnouncementPanelSlot.Words, words),
            stackedButtons = stacked,
            rowButtons = if (buttonRow) heightOf(AnnouncementPanelSlot.RowButtons) { buttons(true) } else stacked,
        )
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight.toDp() else Dp.Infinity
        val message = subcompose(AnnouncementPanelSlot.Message) { Box { content(height, heights) } }.single().measure(constraints)
        layout(message.width, message.height) { message.place(0, 0) }
    }
}

/** The most room the words need below the header art or the label row: two title lines and the start of the body. */
@Composable
private fun announcementWordsRoom(): Dp = with(LocalDensity.current) { ANNOUNCEMENT_WORDS_TEXT_ROOM.toDp() } + ANNOUNCEMENT_WORDS_GAPS

private val FULL_SCREEN_EDGE = 24.dp

/** Full screen's label row sits this far below the status bar, on top of its own height. */
private val FULL_SCREEN_LABEL_GAP = 8.dp

/** The sheet's side margin around the header, words and buttons. */
private val SHEET_EDGE = 16.dp

/** The sheet's width cap: the bounded panel on tablets, and the sheet on medium windows. */
internal val ANNOUNCEMENT_SHEET_MAX_WIDTH = 560.dp

/** The sheet's margin below its buttons. */
private val SHEET_BOTTOM = 28.dp

/** The margin below the buttons when they sit in one row in a short panel. */
private val SHORT_BOTTOM = 20.dp

/**
 * The part of the most room the words need that grows with large text: two title lines and the
 * body's first line, so a title that wraps still shows whole with the start of the body below it.
 * Shorter words need only their own height.
 */
private val ANNOUNCEMENT_WORDS_TEXT_ROOM = 100.sp

/** The rest of the words' room: the gaps above the title and the body. */
private val ANNOUNCEMENT_WORDS_GAPS = 22.dp

/** How far the label hangs below the header art, into the words' room ([AnnouncementHeader]). */
internal val ANNOUNCEMENT_LABEL_HANG = 20.dp

/** The smallest the header art is drawn, as a share of the sheet's; with less room it gives way to the label row. */
internal const val ANNOUNCEMENT_HEADER_MIN_SCALE = 0.7f

/** The label row's height ([AnnouncementPictureBar]): the close icon and the gap below it. */
private val LABEL_ROW_HEIGHT = 56.dp

/** How the header is sized and shaped in one presentation. */
internal data class AnnouncementHeaderMetrics(
    val height: Dp,
    val topInset: Dp = 0.dp,
    val scale: Float = 1f,
    val bottomCornersOnly: Boolean = false,
)

/**
 * The heights a message shares out in its panel: [height], what the panel has once its own margins
 * and the system bars are taken, the buttons stacked ([stackedButtons]) or in one row
 * ([rowButtons]), and the room the [words] need to show the title and the start of the body.
 */
internal data class AnnouncementRoom(val height: Dp, val stackedButtons: Dp, val rowButtons: Dp, val words: Dp)

/**
 * How a message fits its panel: the header art's height ([art]; null puts the label row there
 * instead), whether the buttons sit in one compact row, and whether a picture follows the words.
 */
internal data class AnnouncementFit(val art: Dp?, val compactButtons: Boolean, val pictureAfterWords: Boolean = false)

/**
 * How a message fits its [room]. The header art keeps up to [art] while the words keep their room
 * below it and its hanging label, shrinks down to [minArt] when they would not, and with less room
 * gives way to the label row. When the stacked buttons would leave the words less than their room
 * even below the label row, the buttons go in one compact row; they always stay in reach below the
 * words. A [picture] always sits under the label row with at least [ANNOUNCEMENT_PICTURE_MIN_HEIGHT]
 * of its own ([announcementPictureRoom]); in a panel too short for that and the words, it follows
 * the words, so the title still shows first. [labelRowGap] is any space the label row keeps above it.
 */
internal fun announcementFit(room: AnnouncementRoom, art: Dp, minArt: Dp, picture: Boolean = false, labelRowGap: Dp = 0.dp): AnnouncementFit {
    val aboveStack = room.height - room.stackedButtons
    val artRoom = minOf(art, aboveStack - room.words - ANNOUNCEMENT_LABEL_HANG)
    val labelRowNeeds = LABEL_ROW_HEIGHT + labelRowGap + room.words + if (picture) ANNOUNCEMENT_PICTURE_MIN_HEIGHT else 0.dp
    return when {
        !picture && artRoom >= minArt -> AnnouncementFit(artRoom, compactButtons = false)
        aboveStack >= labelRowNeeds -> AnnouncementFit(art = null, compactButtons = false)
        !picture || room.height - room.rowButtons >= labelRowNeeds -> AnnouncementFit(art = null, compactButtons = true)
        else -> AnnouncementFit(art = null, compactButtons = true, pictureAfterWords = true)
    }
}

/**
 * The most height a picture takes under the label row: what [room] leaves once the buttons [fit]
 * draws and, unless the picture follows them, the words have theirs; at most
 * [ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE] of [windowHeight] and never less than
 * [ANNOUNCEMENT_PICTURE_MIN_HEIGHT]. [labelRowGap] is any space the label row keeps above it.
 */
internal fun announcementPictureRoom(room: AnnouncementRoom, fit: AnnouncementFit, windowHeight: Dp, labelRowGap: Dp = 0.dp): Dp {
    val buttons = if (fit.compactButtons) room.rowButtons else room.stackedButtons
    val words = if (fit.pictureAfterWords) 0.dp else room.words
    val left = room.height - buttons - LABEL_ROW_HEIGHT - labelRowGap - words
    return minOf(windowHeight * ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE, left).coerceAtLeast(ANNOUNCEMENT_PICTURE_MIN_HEIGHT)
}

/** The sheet's header art height for [kind]: taller for Echo. */
internal fun announcementArtBase(kind: AnnouncementKind): Dp = if (kind == AnnouncementKind.QUESTION) 196.dp else 140.dp

/** The full-screen header art's height with room to spare: about two fifths of the [panelHeight]. */
internal fun announcementFullScreenArt(panelHeight: Dp): Dp = (panelHeight * 0.42f).coerceIn(220.dp, 460.dp)

/**
 * The full-screen header with its art [art] tall, plus the [topInset] it runs under on a phone's
 * status bar. In a tablet's panel, which already sits below the bars, [topInset] is zero.
 */
internal fun announcementFullScreenHeader(kind: AnnouncementKind, art: Dp, topInset: Dp): AnnouncementHeaderMetrics {
    val scale = if (kind == AnnouncementKind.QUESTION) (art / 196.dp).coerceAtMost(1.5f) else (art / 140.dp).coerceAtMost(1.6f)
    return AnnouncementHeaderMetrics(height = art + topInset, topInset = topInset, scale = scale, bottomCornersOnly = true)
}
