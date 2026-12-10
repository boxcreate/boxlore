package cx.aswin.boxlore.ui.announcement

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import cx.aswin.boxlore.core.designsystem.components.BoxloreDialog
import cx.aswin.boxlore.core.designsystem.components.BoxloreModalBottomSheet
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
 * above it, so nothing covers the picture whatever the scroll. A sheet sizes its header from the room
 * its own panel has, not the window, so the title and the start of the body show in short panels
 * too ([announcementSheetFit]). The close icon and Got it end the
 * message ([dismiss]); Not now, swiping the sheet away and Back set it aside for later ([setAside]);
 * a tap outside never closes a message, so a stray tap doesn't lose it. [bodyScroll] is the caller's, so the words keep their place when the window
 * changes size. A picture that fails to load gives way to the type's art for
 * as long as the message shows, whatever the window does.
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
    AnnouncementSheetFrame(parts, bodyScroll, closing.done, setAside = closing.later, words = { AnnouncementWords(parts) }) { modifier ->
        AnnouncementButtons(parts.kind, actions, closing, act, modifier)
    }
}

/**
 * The message sheet every in-app message shares: the header and [words] scroll above the [buttons],
 * which stay in reach while the words have room ([announcementSheetFit]), and a close icon stays in
 * the top end corner. The close icon goes through
 * [dismiss], swiping it away and Back through [setAside]; a tap outside leaves it open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnouncementSheetFrame(
    parts: AnnouncementParts,
    bodyScroll: ScrollState,
    dismiss: () -> Unit,
    setAside: () -> Unit = dismiss,
    words: @Composable () -> Unit,
    buttons: @Composable (Modifier) -> Unit,
) {
    val sheetColor = MaterialTheme.colorScheme.surfaceContainerLow
    val windowHeightDp = LocalBoxloreWindowLayout.current.heightDp
    val picture = parts.imageUrl != null
    val density = LocalDensity.current
    val wordsRoom = with(density) { ANNOUNCEMENT_WORDS_ROOM.toDp() }
    // The buttons' height as last laid out, so the room above them is this panel's own, not the window's.
    var buttonsHeight by remember { mutableStateOf(0.dp) }
    val buttonsModifier = Modifier.onSizeChanged { buttonsHeight = with(density) { it.height.toDp() } }.padding(top = 20.dp)
    BoxloreModalBottomSheet(
        onDismissRequest = setAside,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = ANNOUNCEMENT_SHEET_MAX_WIDTH,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = sheetColor,
        dragHandle = { AnnouncementDragHandle() },
        // Back and a swipe down still close it; a tap on the dimmed screen doesn't.
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().testTag(ANNOUNCEMENT_PANEL_TAG)) {
            val fit = if (picture) {
                AnnouncementSheetFit(header = null, buttonsPinned = true)
            } else {
                announcementSheetFit(parts.kind, room = maxHeight - SHEET_BOTTOM - buttonsHeight, wordsRoom)
            }
            val labelRow = fit.header == null
            Column(Modifier.fillMaxWidth().padding(start = SHEET_EDGE, end = SHEET_EDGE, bottom = SHEET_BOTTOM)) {
                if (labelRow) AnnouncementPictureBar(parts, dismiss, sheetColor)
                // The buttons stay in reach while the words have room; the header and words scroll above them.
                Column(Modifier.weight(1f, fill = false).verticalScroll(bodyScroll)) {
                    if (picture) AnnouncementPicture(parts, windowHeightDp.dp) else fit.header?.let { AnnouncementHeader(parts, it, ringColor = sheetColor) }
                    words()
                    if (!fit.buttonsPinned) buttons(buttonsModifier)
                }
                if (fit.buttonsPinned) buttons(buttonsModifier)
            }
            if (!labelRow) {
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
    BoxloreDialog(
        // Back sets it aside, as Not now does.
        onDismissRequest = closing.later,
        // On tablets it is a panel over the dimmed app; a tap there leaves it open.
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        maxWidth = 640.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
    ) {
        NativeDialogSystemBars(surface, dimmed = false)
        BoxWithConstraints(Modifier.fillMaxSize().background(surface).testTag(ANNOUNCEMENT_PANEL_TAG)) {
            // On phones the header runs up under the status bar; its art and everything else stay clear of the bars.
            val statusBar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val metrics = announcementFullScreenHeader(parts.kind, maxHeight, statusBar, inTabletPanel)
            val windowHeight = maxHeight
            val picture = parts.imageUrl != null
            val sides = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            // The words, steps and buttons share one 24dp edge.
            Column(Modifier.fillMaxSize()) {
                // A picture starts below the status bar, under its own row with the label and close icon.
                if (picture) {
                    AnnouncementPictureBar(parts, dismiss, surface, sides.padding(top = metrics.topInset + 8.dp, start = FULL_SCREEN_EDGE, end = ANNOUNCEMENT_CLOSE_INSET))
                }
                Column(Modifier.weight(1f).verticalScroll(bodyScroll)) {
                    if (picture) {
                        AnnouncementPicture(parts, windowHeight, sides.padding(horizontal = FULL_SCREEN_EDGE))
                    } else {
                        AnnouncementHeader(parts, metrics, ringColor = surface)
                    }
                    AnnouncementWords(parts, sides.padding(horizontal = FULL_SCREEN_EDGE))
                }
                AnnouncementButtons(
                    parts.kind,
                    actions,
                    closing,
                    act,
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(start = FULL_SCREEN_EDGE, end = FULL_SCREEN_EDGE, top = 16.dp, bottom = 28.dp),
                )
            }
            // Below the status bar on a phone, like the header's art.
            if (!picture) {
                AnnouncementCloseButton(
                    dismiss,
                    surface,
                    Modifier.align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(top = metrics.topInset + ANNOUNCEMENT_CLOSE_INSET, end = ANNOUNCEMENT_CLOSE_INSET),
                )
            }
        }
    }
}

private val FULL_SCREEN_EDGE = 24.dp

/** The sheet's side margin around the header, words and buttons. */
private val SHEET_EDGE = 16.dp

/** The sheet's width cap: the bounded panel on tablets, and the sheet on medium windows. */
internal val ANNOUNCEMENT_SHEET_MAX_WIDTH = 560.dp

/** The sheet's margin below its buttons. */
private val SHEET_BOTTOM = 28.dp

/** The room the title and the start of the body keep below the header art, in text size so it grows with large text. */
internal val ANNOUNCEMENT_WORDS_ROOM = 112.sp

/** The smallest the header art is drawn, as a share of its full size; with less room it gives way to the label row. */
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

/** How a sheet fits its panel: the header art, if any ([header]), and whether the buttons stay put below the words. */
internal data class AnnouncementSheetFit(val header: AnnouncementHeaderMetrics?, val buttonsPinned: Boolean)

/**
 * How the sheet fits [room], the height its panel or sheet has above the buttons: what is left
 * once the system bars, a half-open fold and the buttons have taken theirs, never the whole
 * window. The header art (taller for Echo) keeps its full size while the words keep [wordsRoom]
 * below it, shrinks to [ANNOUNCEMENT_HEADER_MIN_SCALE] when they would not, and with less room
 * gives way to the label row, as above a picture. When even then the words would not have their
 * room, the buttons follow the words in the scroll, so the title and the start of the body still
 * show first. A picture is sized on its own ([announcementPictureSize]).
 */
internal fun announcementSheetFit(kind: AnnouncementKind, room: Dp, wordsRoom: Dp): AnnouncementSheetFit {
    val base = if (kind == AnnouncementKind.QUESTION) 196.dp else 140.dp
    val scale = ((room - wordsRoom) / base).coerceAtMost(1f)
    return if (scale >= ANNOUNCEMENT_HEADER_MIN_SCALE) {
        AnnouncementSheetFit(AnnouncementHeaderMetrics(height = base * scale, scale = scale), buttonsPinned = true)
    } else {
        AnnouncementSheetFit(header = null, buttonsPinned = room - LABEL_ROW_HEIGHT >= wordsRoom)
    }
}

/**
 * The full-screen header: about two fifths of the window, plus the [statusBar] it runs under on a
 * phone. In a tablet's panel, which already sits below the bars, it adds nothing for them.
 */
internal fun announcementFullScreenHeader(kind: AnnouncementKind, windowHeight: Dp, statusBar: Dp, inTabletPanel: Boolean): AnnouncementHeaderMetrics {
    val topInset = if (inTabletPanel) 0.dp else statusBar
    val height = (windowHeight * 0.42f).coerceIn(220.dp, 460.dp)
    val scale = if (kind == AnnouncementKind.QUESTION) (height / 196.dp).coerceAtMost(1.5f) else (height / 140.dp).coerceAtMost(1.6f)
    return AnnouncementHeaderMetrics(height = height + topInset, topInset = topInset, scale = scale, bottomCornersOnly = true)
}
